package com.lancast.screenbroadcaster

import com.lancast.screenbroadcaster.network.FrameBroadcaster
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FrameBroadcasterTest {

    @Test
    fun publishAndGetLatestReturnsPublishedFrame() {
        val broadcaster = FrameBroadcaster()
        val payload = byteArrayOf(1, 2, 3, 4)

        assertNull(broadcaster.getLatest())
        broadcaster.publish(payload, 720, 1280)

        val latest = broadcaster.getLatest()
        assertNotNull(latest)
        assertEquals(1L, latest!!.sequence)
        assertEquals(720, latest.width)
        assertEquals(1280, latest.height)
        assertArrayEquals(payload, latest.bytes)
    }

    @Test
    fun awaitNextFrameWakesUpOnNewPublish() {
        val broadcaster = FrameBroadcaster()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<FrameBroadcaster.FrameSnapshot?> {
                broadcaster.awaitNextFrame(0L, timeoutMs = 2000L)
            }
            Thread.sleep(40L)
            val frame = byteArrayOf(9, 8, 7)
            broadcaster.publish(frame, 1080, 1920)

            val received = future.get(2, TimeUnit.SECONDS)
            assertNotNull(received)
            assertEquals(1L, received!!.sequence)
            assertArrayEquals(frame, received.bytes)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun shutdownUnblocksWaitingReadersWithNull() {
        val broadcaster = FrameBroadcaster()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<FrameBroadcaster.FrameSnapshot?> {
                broadcaster.awaitNextFrame(0L, timeoutMs = 5000L)
            }
            Thread.sleep(40L)
            broadcaster.shutdown()

            val received = future.get(2, TimeUnit.SECONDS)
            assertNull(received)
        } finally {
            executor.shutdownNow()
        }
    }
}
