package com.lancast.screenbroadcaster.model

/**
 * Live observable state exposed by [com.lancast.screenbroadcaster.service.ScreenCastService].
 */
data class BroadcastState(
    val isStreaming: Boolean = false,
    val port: Int = BroadcastConfig.DEFAULT_PORT,
    val lanAddresses: List<String> = emptyList(),
    val viewerCount: Int = 0,
    val captureWidth: Int = 0,
    val captureHeight: Int = 0,
    val actualFps: Int = 0,
    val pinEnabled: Boolean = false,
    val audioEnabled: Boolean = false,
    val audioMode: AudioMode = AudioMode.OFF,
    val errorMessage: String? = null
) {
    val primaryUrl: String?
        get() = lanAddresses.firstOrNull()?.let { "http://$it:$port" }

    val allUrls: List<String>
        get() = lanAddresses.map { "http://$it:$port" }
}
