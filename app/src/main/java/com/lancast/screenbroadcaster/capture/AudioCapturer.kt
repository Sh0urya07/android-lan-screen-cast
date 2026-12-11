package com.lancast.screenbroadcaster.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import androidx.core.content.ContextCompat
import com.lancast.screenbroadcaster.model.AudioMode
import com.lancast.screenbroadcaster.network.AudioBroadcaster
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures internal device playback audio (Android 10+), microphone audio, or a mix of both
 * as 44.1 kHz 16-bit mono PCM chunks and publishes them to [AudioBroadcaster].
 */
class AudioCapturer(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val mode: AudioMode,
    private val broadcaster: AudioBroadcaster,
    private val onWarning: (String) -> Unit = {}
) {

    private val running = AtomicBoolean(false)
    private var captureThread: Thread? = null
    private var internalRecord: AudioRecord? = null
    private var micRecord: AudioRecord? = null

    fun start(): Boolean {
        if (!mode.isEnabled) return false
        if (!running.compareAndSet(false, true)) return true

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            running.set(false)
            onWarning("Audio permission not granted; broadcasting video only.")
            return false
        }

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(AudioBroadcaster.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBuffer = AudioRecord.getMinBufferSize(
            AudioBroadcaster.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES)
        val bufferSize = (minBuffer * 2).coerceAtLeast(CHUNK_BYTES * 2)

        if (mode.usesInternalPlayback) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                internalRecord = createPlaybackRecord(format, bufferSize)
                if (internalRecord == null) {
                    onWarning("Could not initialize internal audio capture on this device.")
                }
            } else {
                onWarning("Internal device audio requires Android 10 or newer.")
            }
        }

        if (mode.usesMicrophone) {
            micRecord = createMicRecord(format, bufferSize)
            if (micRecord == null) {
                onWarning("Could not initialize microphone audio capture.")
            }
        }

        if (internalRecord == null && micRecord == null) {
            running.set(false)
            return false
        }

        captureThread = Thread({
            runCaptureLoop(internalRecord, micRecord)
        }, "LanAudioCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        return true
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        releaseRecord(internalRecord)
        internalRecord = null
        releaseRecord(micRecord)
        micRecord = null
        try {
            captureThread?.join(500L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        captureThread = null
    }

    @SuppressLint("MissingPermission")
    private fun createPlaybackRecord(format: AudioFormat, bufferSize: Int): AudioRecord? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val record = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                record
            } else {
                record.release()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createMicRecord(format: AudioFormat, bufferSize: Int): AudioRecord? {
        return try {
            val record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .build()
            if (record.state == AudioRecord.STATE_INITIALIZED) {
                record
            } else {
                record.release()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun runCaptureLoop(internal: AudioRecord?, mic: AudioRecord?) {
        try {
            internal?.startRecording()
            mic?.startRecording()

            val internalBuf = ByteArray(CHUNK_BYTES)
            val micBuf = ByteArray(CHUNK_BYTES)

            while (running.get()) {
                val nInternal = if (internal != null) {
                    readFullChunk(internal, internalBuf)
                } else {
                    0
                }
                val nMic = if (mic != null) {
                    readFullChunk(mic, micBuf)
                } else {
                    0
                }

                if (nInternal < 0 && nMic < 0) break
                if (!broadcaster.hasListeners()) continue

                val out = when {
                    nInternal > 0 && nMic > 0 -> mixPcm16(internalBuf, nInternal, micBuf, nMic)
                    nInternal > 0 -> internalBuf.copyOf(nInternal)
                    nMic > 0 -> micBuf.copyOf(nMic)
                    else -> null
                }
                if (out != null && out.isNotEmpty()) {
                    broadcaster.publish(out)
                }
            }
        } catch (_: Exception) {
            // AudioRecord stopped or released during teardown.
        }
    }

    private fun readFullChunk(record: AudioRecord, buffer: ByteArray): Int {
        var offset = 0
        while (running.get() && offset < buffer.size) {
            val read = record.read(buffer, offset, buffer.size - offset, AudioRecord.READ_BLOCKING)
            if (read <= 0) {
                return if (offset > 0) offset else read
            }
            offset += read
        }
        return offset
    }

    private fun releaseRecord(record: AudioRecord?) {
        if (record == null) return
        try {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        } catch (_: Exception) {
        }
        try {
            record.release()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val CHUNK_BYTES = 4096

        /**
         * Mixes two little-endian 16-bit signed PCM buffers with saturation clamping.
         */
        internal fun mixPcm16(a: ByteArray, aLen: Int, b: ByteArray, bLen: Int): ByteArray {
            val len = minOf(aLen, bLen) and -2
            val out = ByteArray(len)
            var i = 0
            while (i < len) {
                val sampleA = (a[i].toInt() and 0xFF) or (a[i + 1].toInt() shl 8)
                val sampleB = (b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)
                val sum = (sampleA + sampleB).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[i] = (sum and 0xFF).toByte()
                out[i + 1] = ((sum ushr 8) and 0xFF).toByte()
                i += 2
            }
            return out
        }
    }
}
