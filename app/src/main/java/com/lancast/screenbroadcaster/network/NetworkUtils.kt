package com.lancast.screenbroadcaster.network

import android.content.Context
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Discovers active Wi-Fi / Hotspot LAN IPv4 addresses and manages Wi-Fi performance locks.
 */
object NetworkUtils {

    data class InterfaceAddress(
        val interfaceName: String,
        val ipAddress: String
    )

    /**
     * Returns all active non-loopback IPv4 addresses ordered with Wi-Fi / Hotspot interfaces first.
     */
    fun getLanIpv4Addresses(): List<String> {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = interfaces
                .asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { iface ->
                    iface.inetAddresses.toList().asSequence()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                        .map { addr -> InterfaceAddress(iface.name.lowercase(), addr.hostAddress ?: "") }
                }
                .filter { it.ipAddress.isNotEmpty() }
                .toList()

            sortLanAddresses(candidates).map { it.ipAddress }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun sortLanAddresses(candidates: List<InterfaceAddress>): List<InterfaceAddress> {
        return candidates.sortedWith(
            compareBy<InterfaceAddress> { interfacePriority(it.interfaceName) }
                .thenBy { if (isPrivateLanIp(it.ipAddress)) 0 else 1 }
                .thenBy { it.interfaceName }
        )
    }

    internal fun interfacePriority(name: String): Int {
        val lower = name.lowercase()
        return when {
            lower.startsWith("wlan") -> 0
            lower.startsWith("ap") || lower.startsWith("swlan") -> 1
            lower.startsWith("eth") -> 2
            lower.startsWith("rmnet") || lower.startsWith("ccmni") -> 4
            else -> 3
        }
    }

    internal fun isPrivateLanIp(ip: String): Boolean {
        val parts = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val (a, b) = parts[0] to parts[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    @Suppress("DEPRECATION")
    fun acquireWifiLock(context: Context): WifiManager.WifiLock? {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return null
            val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiManager.createWifiLock(mode, "LanScreenCast:StreamLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }
    }
}
