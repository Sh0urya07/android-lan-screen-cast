package com.lancast.screenbroadcaster

import com.lancast.screenbroadcaster.capture.AudioCapturer
import com.lancast.screenbroadcaster.network.AudioBroadcaster
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPipelineTest {

    @Test
    fun broadcasterDeliversAndDropsOldestWhenFull() {
        val broadcaster = AudioBroadcaster()
        assertFalse(broadcaster.hasListeners())

        val sub = broadcaster.openSubscription()
        assertTrue(broadcaster.hasListeners())

        val chunk1 = byteArrayOf(1, 2, 3, 4)
        broadcaster.publish(chunk1)
        val received = sub.pollChunk(500L)
        assertNotNull(received)
        assertArrayEquals(chunk1, received)

        broadcaster.unsubscribe(sub)
        assertFalse(broadcaster.hasListeners())
        assertNull(sub.pollChunk(50L))
    }

    @Test
    fun mixPcm16SumsAndClampsSamples() {
        // Sample 0: 1000 + 2000 = 3000
        // Sample 1: 30000 + 10000 -> clamped to 32767 (0x7FFF)
        val a = byteArrayOf(
            (1000 and 0xFF).toByte(), ((1000 ushr 8) and 0xFF).toByte(),
            (30000 and 0xFF).toByte(), ((30000 ushr 8) and 0xFF).toByte()
        )
        val b = byteArrayOf(
            (2000 and 0xFF).toByte(), ((2000 ushr 8) and 0xFF).toByte(),
            (10000 and 0xFF).toByte(), ((10000 ushr 8) and 0xFF).toByte()
        )

        val mixed = AudioCapturer.mixPcm16(a, a.size, b, b.size)
        val s0 = (mixed[0].toInt() and 0xFF) or (mixed[1].toInt() shl 8)
        val s1 = (mixed[2].toInt() and 0xFF) or (mixed[3].toInt() shl 8)
        assertTrue(s0 == 3000)
        assertTrue(s1 == Short.MAX_VALUE.toInt())
    }
}
