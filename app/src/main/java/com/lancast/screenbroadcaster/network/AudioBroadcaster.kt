package com.lancast.screenbroadcaster.network

import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fan-out queue broadcaster for live 16-bit PCM audio chunks sent over WebSocket.
 */
class AudioBroadcaster {

    class AudioSubscription internal constructor(
        private val queue: LinkedBlockingQueue<ByteArray>,
        private val parentStopped: AtomicBoolean
    ) {
        /**
         * Waits up to [timeoutMs] for the next PCM chunk, returning null on timeout or shutdown.
         */
        fun pollChunk(timeoutMs: Long = 1000L): ByteArray? {
            if (parentStopped.get()) return null
            return try {
                queue.poll(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                null
            }
        }
    }

    private val stopped = AtomicBoolean(false)
    private val subscriptions = CopyOnWriteArraySet<LinkedBlockingQueue<ByteArray>>()
    private val subscriptionQueues = java.util.concurrent.ConcurrentHashMap<AudioSubscription, LinkedBlockingQueue<ByteArray>>()

    fun hasListeners(): Boolean = subscriptions.isNotEmpty()

    fun openSubscription(): AudioSubscription {
        val queue = LinkedBlockingQueue<ByteArray>(MAX_QUEUED_CHUNKS)
        val sub = AudioSubscription(queue, stopped)
        subscriptionQueues[sub] = queue
        subscriptions.add(queue)
        return sub
    }

    fun unsubscribe(subscription: AudioSubscription) {
        subscriptionQueues.remove(subscription)?.let { queue ->
            subscriptions.remove(queue)
            queue.clear()
        }
    }

    fun publish(pcmBytes: ByteArray) {
        if (stopped.get() || pcmBytes.isEmpty()) return
        for (queue in subscriptions) {
            if (!queue.offer(pcmBytes)) {
                queue.poll()
                queue.offer(pcmBytes)
            }
        }
    }

    fun reset() {
        stopped.set(false)
        subscriptions.forEach { it.clear() }
    }

    fun shutdown() {
        stopped.set(true)
        subscriptions.forEach { it.clear() }
        subscriptions.clear()
        subscriptionQueues.clear()
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        private const val MAX_QUEUED_CHUNKS = 24
    }
}
