package com.lancast.screenbroadcaster.model

enum class AudioMode(val label: String) {
    OFF("Off"),
    INTERNAL("Device Audio"),
    MIC("Microphone"),
    BOTH("Device + Mic");

    val isEnabled: Boolean
        get() = this != OFF

    val usesInternalPlayback: Boolean
        get() = this == INTERNAL || this == BOTH

    val usesMicrophone: Boolean
        get() = this == MIC || this == BOTH
}

enum class StreamImageFormat(val mimeType: String, val label: String) {
    JPEG("image/jpeg", "JPEG"),
    PNG("image/png", "Lossless PNG")
}

/**
 * User-configurable broadcast settings passed to the foreground casting service.
 */
data class BroadcastConfig(
    val port: Int = DEFAULT_PORT,
    val scalePercent: Int = 100,
    val jpegQuality: Int = 92,
    val targetFps: Int = 30,
    val pinCode: String = "",
    val audioMode: AudioMode = AudioMode.INTERNAL,
    val imageFormat: StreamImageFormat = StreamImageFormat.JPEG
) {
    val sanitizedPort: Int
        get() = port.coerceIn(1024, 65535)

    val sanitizedScale: Float
        get() = scalePercent.coerceIn(25, 100) / 100f

    val sanitizedQuality: Int
        get() = jpegQuality.coerceIn(30, 100)

    val sanitizedFps: Int
        get() = targetFps.coerceIn(5, 30)

    val sanitizedPin: String
        get() = pinCode.trim()

    companion object {
        const val DEFAULT_PORT = 8080
    }
}
