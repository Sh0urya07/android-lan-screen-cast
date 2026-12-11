package com.lancast.screenbroadcaster

import com.lancast.screenbroadcaster.network.NetworkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkUtilsTest {

    @Test
    fun prioritizesWifiAndHotspotInterfacesOverCellular() {
        val sorted = NetworkUtils.sortLanAddresses(
            listOf(
                NetworkUtils.InterfaceAddress("rmnet_data0", "10.120.4.5"),
                NetworkUtils.InterfaceAddress("eth0", "192.168.1.50"),
                NetworkUtils.InterfaceAddress("ap0", "192.168.43.1"),
                NetworkUtils.InterfaceAddress("wlan0", "192.168.1.22")
            )
        )

        assertEquals(
            listOf("wlan0", "ap0", "eth0", "rmnet_data0"),
            sorted.map { it.interfaceName }
        )
    }

    @Test
    fun detectsPrivateLanIpv4Ranges() {
        assertTrue(NetworkUtils.isPrivateLanIp("192.168.1.10"))
        assertTrue(NetworkUtils.isPrivateLanIp("10.0.0.5"))
        assertTrue(NetworkUtils.isPrivateLanIp("172.16.4.2"))
        assertTrue(NetworkUtils.isPrivateLanIp("172.31.255.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("172.32.0.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("8.8.8.8"))
    }
}
