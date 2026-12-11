package com.lancast.screenbroadcaster

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lancast.screenbroadcaster.model.BroadcastConfig
import com.lancast.screenbroadcaster.service.RemoteControlService
import com.lancast.screenbroadcaster.service.ScreenCastService
import com.lancast.screenbroadcaster.ui.MainScreen
import com.lancast.screenbroadcaster.ui.theme.LanScreenCastTheme

class MainActivity : ComponentActivity() {

    private var configState by mutableStateOf(BroadcastConfig())
    private var portTextState by mutableStateOf(BroadcastConfig.DEFAULT_PORT.toString())

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (configState.audioMode.isEnabled && results[Manifest.permission.RECORD_AUDIO] == false) {
            Toast.makeText(
                this,
                "Audio permission denied — broadcasting video without sound.",
                Toast.LENGTH_SHORT
            ).show()
        }
        launchScreenCapturePrompt()
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCastService.startService(
                context = this,
                resultCode = result.resultCode,
                resultData = data,
                config = configState
            )
        } else {
            Toast.makeText(this, "Screen capture permission is required to broadcast.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenCastService.refreshNetworkSnapshot()

        setContent {
            LanScreenCastTheme {
                val broadcastState by ScreenCastService.state.collectAsStateWithLifecycle()
                val remoteEnabled by RemoteControlService.connected.collectAsStateWithLifecycle()
                MainScreen(
                    state = broadcastState,
                    config = configState,
                    portText = portTextState,
                    remoteControlEnabled = remoteEnabled,
                    onPortTextChange = { portTextState = it },
                    onConfigChange = { configState = it },
                    onStartClick = ::requestPermissionsAndStart,
                    onStopClick = { ScreenCastService.stopService(this) },
                    onCopyUrl = ::copyUrlToClipboard,
                    onShareUrl = ::shareUrl,
                    onRefreshNetwork = { ScreenCastService.refreshNetworkSnapshot() },
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onOpenAppInfo = ::openAppInfo
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ScreenCastService.refreshNetworkSnapshot()
    }

    private fun requestPermissionsAndStart() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (configState.audioMode.isEnabled &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }

        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            launchScreenCapturePrompt()
        }
    }

    private fun launchScreenCapturePrompt() {
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun copyUrlToClipboard(url: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Broadcast URL", url))
        Toast.makeText(this, "Copied $url", Toast.LENGTH_SHORT).show()
    }

    private fun shareUrl(url: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "LAN Screen Cast")
            putExtra(Intent.EXTRA_TEXT, "Watch my Android screen on Wi-Fi: $url")
        }
        startActivity(Intent.createChooser(shareIntent, "Share Broadcast Webpage"))
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openAppInfo() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        startActivity(intent)
    }
}
