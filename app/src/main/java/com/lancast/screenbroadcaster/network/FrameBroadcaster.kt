package com.lancast.screenbroadcaster.network

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Thread-safe latest-frame broadcaster that wakes waiting HTTP client writers when a new JPEG arrives.
 */
class FrameBroadcaster {

    data class FrameSnapshot(
        val bytes: ByteArray,
        val sequence: Long,
        val width: Int,
        val height: Int,
        val mimeType: String = "image/jpeg"
    )

    private val lock = ReentrantLock()
    private val frameAvailable = lock.newCondition()

    private var latestFrame: FrameSnapshot? = null
    private var sequenceCounter: Long = 0L
    private var stopped: Boolean = false

    fun publish(jpegBytes: ByteArray, width: Int, height: Int, mimeType: String = "image/jpeg") {
        lock.withLock {
            if (stopped) return
            sequenceCounter += 1L
            latestFrame = FrameSnapshot(
                bytes = jpegBytes,
                sequence = sequenceCounter,
                width = width,
                height = height,
                mimeType = mimeType
            )
            frameAvailable.signalAll()
        }
    }

    fun getLatest(): FrameSnapshot? = lock.withLock { latestFrame }

    /**
     * Blocks until a frame newer than [lastSequence] is published, [timeoutMs] elapses, or [shutdown] is called.
     */
    fun awaitNextFrame(lastSequence: Long, timeoutMs: Long = 2000L): FrameSnapshot? {
        var remainingNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceAtLeast(1L))
        lock.withLock {
            while (!stopped && sequenceCounter <= lastSequence) {
                if (remainingNanos <= 0L) {
                    return null
                }
                remainingNanos = try {
                    frameAvailable.awaitNanos(remainingNanos)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
            return if (stopped) null else latestFrame
        }
    }

    fun reset() {
        lock.withLock {
            stopped = false
            latestFrame = null
            sequenceCounter = 0L
        }
    }

    fun shutdown() {
        lock.withLock {
            stopped = true
            frameAvailable.signalAll()
        }
    }
}
