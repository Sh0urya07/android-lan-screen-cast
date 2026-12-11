package com.lancast.screenbroadcaster.service

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lancast.screenbroadcaster.MainActivity
import com.lancast.screenbroadcaster.R
import com.lancast.screenbroadcaster.capture.AudioCapturer
import com.lancast.screenbroadcaster.capture.ScreenCapturer
import com.lancast.screenbroadcaster.model.AudioMode
import com.lancast.screenbroadcaster.model.BroadcastConfig
import com.lancast.screenbroadcaster.model.BroadcastState
import com.lancast.screenbroadcaster.model.StreamImageFormat
import com.lancast.screenbroadcaster.network.AudioBroadcaster
import com.lancast.screenbroadcaster.network.FrameBroadcaster
import com.lancast.screenbroadcaster.network.LanHttpServer
import com.lancast.screenbroadcaster.network.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/**
 * Foreground service hosting the [MediaProjection] screen capturer and LAN [LanHttpServer].
 */
class ScreenCastService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var screenCapturer: ScreenCapturer? = null
    private var audioCapturer: AudioCapturer? = null
    private var httpServer: LanHttpServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var connectivityManager: ConnectivityManager? = null

    private val broadcaster = FrameBroadcaster()
    private val audioBroadcaster = AudioBroadcaster()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopBroadcast(clearError = true)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshLanAddresses()
        override fun onLost(network: Network) = refreshLanAddresses()
        override fun onLinkPropertiesChanged(
            network: Network,
            linkProperties: android.net.LinkProperties
        ) = refreshLanAddresses()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        registerNetworkWatcher()
        refreshLanAddresses()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBroadcast(clearError = true)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = extractResultData(intent)
                val audioMode = intent.getStringExtra(EXTRA_AUDIO_MODE)
                    ?.let { name -> AudioMode.entries.firstOrNull { it.name == name } }
                    ?: AudioMode.OFF
                val imageFormat = intent.getStringExtra(EXTRA_IMAGE_FORMAT)
                    ?.let { name -> StreamImageFormat.entries.firstOrNull { it.name == name } }
                    ?: StreamImageFormat.JPEG
                val config = BroadcastConfig(
                    port = intent.getIntExtra(EXTRA_PORT, BroadcastConfig.DEFAULT_PORT),
                    scalePercent = intent.getIntExtra(EXTRA_SCALE, 100),
                    jpegQuality = intent.getIntExtra(EXTRA_QUALITY, 92),
                    targetFps = intent.getIntExtra(EXTRA_FPS, 30),
                    pinCode = intent.getStringExtra(EXTRA_PIN).orEmpty(),
                    audioMode = audioMode,
                    imageFormat = imageFormat
                )
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    _state.update { it.copy(isStreaming = false, errorMessage = "Screen capture permission was denied.") }
                    stopSelf()
                    return START_NOT_STICKY
                }
                startBroadcast(resultCode, resultData, config)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        unregisterNetworkWatcher()
        stopBroadcast(clearError = false)
        super.onDestroy()
    }

    private fun startBroadcast(resultCode: Int, resultData: Intent, config: BroadcastConfig) {
        stopInternalResources()
        broadcaster.reset()
        audioBroadcaster.reset()

        val initialIps = NetworkUtils.getLanIpv4Addresses()
        val notification = buildNotification(
            urlText = initialIps.firstOrNull()?.let { "http://$it:${config.sanitizedPort}" }
                ?: "Waiting for Wi-Fi IP..."
        )

        val hasRecordAudio = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                config.audioMode.usesMicrophone &&
                hasRecordAudio
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            type
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (e: Exception) {
            _state.update {
                it.copy(isStreaming = false, errorMessage = "Unable to start MediaProjection: ${e.message}")
            }
            stopForegroundCompat()
            stopSelf()
            return
        }

        if (projection == null) {
            _state.update { it.copy(isStreaming = false, errorMessage = "MediaProjection returned null.") }
            stopForegroundCompat()
            stopSelf()
            return
        }

        mediaProjection = projection
        projection.registerCallback(projectionCallback, null)

        val server = LanHttpServer(
            port = config.sanitizedPort,
            broadcaster = broadcaster,
            audioBroadcaster = audioBroadcaster,
            pinCode = config.sanitizedPin,
            statusProvider = {
                val current = _state.value
                LanHttpServer.StreamStatusSnapshot(
                    streaming = current.isStreaming,
                    width = current.captureWidth,
                    height = current.captureHeight,
                    fps = current.actualFps,
                    audioEnabled = current.audioEnabled,
                    remoteControlEnabled = RemoteControlService.connected.value
                )
            },
            onViewerCountChanged = { count ->
                _state.update { it.copy(viewerCount = count) }
            },
            controlHandler = { command ->
                val remote = RemoteControlService.instance ?: return@LanHttpServer false
                when (command) {
                    is LanHttpServer.ControlCommand.Tap -> remote.performTap(command.x, command.y)
                    is LanHttpServer.ControlCommand.Swipe -> remote.performSwipe(
                        command.x1,
                        command.y1,
                        command.x2,
                        command.y2,
                        command.durationMs
                    )
                    is LanHttpServer.ControlCommand.Nav -> remote.performNavAction(command.action)
                    is LanHttpServer.ControlCommand.Text -> remote.inputText(command.text, command.replace)
                }
            }
        )

        try {
            server.start()
        } catch (e: IOException) {
            _state.update {
                it.copy(
                    isStreaming = false,
                    errorMessage = "Port ${config.sanitizedPort} could not be opened: ${e.message}"
                )
            }
            stopInternalResources()
            stopForegroundCompat()
            stopSelf()
            return
        }
        httpServer = server
        wifiLock = NetworkUtils.acquireWifiLock(this)

        var audioWarning: String? = null
        val audioStarted = if (config.audioMode.isEnabled) {
            val ac = AudioCapturer(
                context = this,
                mediaProjection = projection,
                mode = config.audioMode,
                broadcaster = audioBroadcaster,
                onWarning = { msg -> audioWarning = msg }
            )
            val started = ac.start()
            if (started) {
                audioCapturer = ac
            }
            started
        } else {
            false
        }

        _state.update {
            it.copy(
                isStreaming = true,
                port = server.boundPort,
                lanAddresses = initialIps,
                viewerCount = 0,
                actualFps = 0,
                pinEnabled = config.sanitizedPin.isNotEmpty(),
                audioEnabled = audioStarted,
                audioMode = if (audioStarted) config.audioMode else AudioMode.OFF,
                errorMessage = audioWarning
            )
        }

        val capturer = ScreenCapturer(
            context = this,
            mediaProjection = projection,
            config = config,
            broadcaster = broadcaster,
            hasActiveViewers = { (httpServer?.viewerCount ?: 0) > 0 },
            onDimensionsChanged = { w, h ->
                _state.update { it.copy(captureWidth = w, captureHeight = h) }
            },
            onFpsUpdated = { fps ->
                _state.update { it.copy(actualFps = fps) }
            }
        )
        screenCapturer = capturer
        capturer.start()

        updateNotificationUrl()
    }

    private fun stopBroadcast(clearError: Boolean) {
        stopInternalResources()
        _state.update { current ->
            current.copy(
                isStreaming = false,
                viewerCount = 0,
                actualFps = 0,
                audioEnabled = false,
                audioMode = AudioMode.OFF,
                errorMessage = if (clearError) null else current.errorMessage
            )
        }
        stopForegroundCompat()
        stopSelf()
    }

    private fun stopInternalResources() {
        audioCapturer?.stop()
        audioCapturer = null

        screenCapturer?.stop()
        screenCapturer = null

        broadcaster.shutdown()
        audioBroadcaster.shutdown()

        httpServer?.stop()
        httpServer = null

        mediaProjection?.let { projection ->
            try {
                projection.unregisterCallback(projectionCallback)
                projection.stop()
            } catch (_: Exception) {
            }
        }
        mediaProjection = null

        wifiLock?.let {
            if (it.isHeld) it.release()
        }
        wifiLock = null
    }

    private fun refreshLanAddresses() {
        val addresses = NetworkUtils.getLanIpv4Addresses()
        _state.update { it.copy(lanAddresses = addresses) }
        if (_state.value.isStreaming) {
            updateNotificationUrl()
        }
    }

    private fun updateNotificationUrl() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val urlText = _state.value.primaryUrl ?: "No Wi-Fi LAN IP detected"
        manager.notify(NOTIFICATION_ID, buildNotification(urlText))
    }

    private fun buildNotification(urlText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCastService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cast_launcher)
            .setContentTitle("Broadcasting Screen on Wi-Fi")
            .setContentText("Open $urlText in any browser")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        try {
            cm.registerNetworkCallback(request, networkCallback)
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkWatcher() {
        val cm = connectivityManager ?: return
        try {
            cm.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        connectivityManager = null
    }

    @Suppress("DEPRECATION")
    private fun extractResultData(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
    }

    companion object {
        private const val CHANNEL_ID = "lan_screen_cast_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.lancast.screenbroadcaster.action.START"
        const val ACTION_STOP = "com.lancast.screenbroadcaster.action.STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_SCALE = "extra_scale"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_FPS = "extra_fps"
        const val EXTRA_PIN = "extra_pin"
        const val EXTRA_AUDIO_MODE = "extra_audio_mode"
        const val EXTRA_IMAGE_FORMAT = "extra_image_format"

        private val _state = MutableStateFlow(BroadcastState())
        val state: StateFlow<BroadcastState> = _state.asStateFlow()

        fun startService(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            config: BroadcastConfig
        ) {
            val intent = Intent(context, ScreenCastService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_PORT, config.sanitizedPort)
                putExtra(EXTRA_SCALE, config.scalePercent)
                putExtra(EXTRA_QUALITY, config.sanitizedQuality)
                putExtra(EXTRA_FPS, config.sanitizedFps)
                putExtra(EXTRA_PIN, config.sanitizedPin)
                putExtra(EXTRA_AUDIO_MODE, config.audioMode.name)
                putExtra(EXTRA_IMAGE_FORMAT, config.imageFormat.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, ScreenCastService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun refreshNetworkSnapshot() {
            val addresses = NetworkUtils.getLanIpv4Addresses()
            _state.update { it.copy(lanAddresses = addresses) }
        }
    }
}
