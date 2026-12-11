package com.lancast.screenbroadcaster.network

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight embedded HTTP + MJPEG + WebSocket PCM audio server for LAN screen broadcasting.
 */
class LanHttpServer(
    private val port: Int,
    private val broadcaster: FrameBroadcaster,
    private val audioBroadcaster: AudioBroadcaster = AudioBroadcaster(),
    private val pinCode: String = "",
    private val statusProvider: () -> StreamStatusSnapshot,
    private val onViewerCountChanged: (Int) -> Unit = {},
    private val controlHandler: ((ControlCommand) -> Boolean)? = null
) {

    sealed class ControlCommand {
        data class Tap(val x: Float, val y: Float) : ControlCommand()
        data class Swipe(
            val x1: Float,
            val y1: Float,
            val x2: Float,
            val y2: Float,
            val durationMs: Long = 220L
        ) : ControlCommand()
        data class Nav(val action: String) : ControlCommand()
        data class Text(val text: String, val replace: Boolean = false) : ControlCommand()
    }

    data class StreamStatusSnapshot(
        val streaming: Boolean,
        val width: Int,
        val height: Int,
        val fps: Int,
        val audioEnabled: Boolean = false,
        val remoteControlEnabled: Boolean = false
    )

    internal data class HttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
        val body: String
    )

    private val running = AtomicBoolean(false)
    private val activeViewers = AtomicInteger(0)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var clientPool: ExecutorService? = null

    private val htmlBytes: ByteArray by lazy {
        ViewerHtml.buildPage().toByteArray(StandardCharsets.UTF_8)
    }

    val boundPort: Int
        get() = serverSocket?.localPort ?: port

    val viewerCount: Int
        get() = activeViewers.get()

    @Throws(IOException::class)
    fun start() {
        if (!running.compareAndSet(false, true)) return
        val socket = ServerSocket(port, 32, InetAddress.getByName("0.0.0.0")).apply {
            reuseAddress = true
        }
        serverSocket = socket
        val pool = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "LanHttpClient").apply { isDaemon = true }
        }
        clientPool = pool

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    client.tcpNoDelay = true
                    pool.execute { handleClient(client) }
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    if (!running.get()) break
                }
            }
        }, "LanHttpAccept").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        clientPool?.shutdownNow()
        clientPool = null
        acceptThread?.interrupt()
        acceptThread = null
        activeViewers.set(0)
        onViewerCountChanged(0)
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            val request = readHttpRequest(input) ?: return

            when {
                request.method == "GET" && (request.path == "/" || request.path == "/index.html") -> {
                    writeResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "text/html; charset=utf-8",
                        body = htmlBytes
                    )
                }

                request.method == "GET" && request.path == "/api/status" -> {
                    val status = statusProvider()
                    val authed = isAuthorized(request)
                    val json = """
                        {"streaming":${status.streaming},"viewers":${activeViewers.get()},"width":${status.width},"height":${status.height},"fps":${status.fps},"audioEnabled":${status.audioEnabled},"remoteControlEnabled":${status.remoteControlEnabled},"sampleRate":${AudioBroadcaster.SAMPLE_RATE},"authRequired":${pinCode.isNotEmpty()},"authenticated":$authed}
                    """.trimIndent()
                    writeResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "application/json; charset=utf-8",
                        body = json.toByteArray(StandardCharsets.UTF_8)
                    )
                }

                request.method == "POST" && request.path == "/api/control" -> {
                    if (!isAuthorized(request)) {
                        writeResponse(output, "401 Unauthorized", "application/json; charset=utf-8", """{"ok":false}""".toByteArray())
                        return
                    }
                    val cmd = parseControlCommand(request.body)
                    if (cmd == null) {
                        writeResponse(output, "400 Bad Request", "application/json; charset=utf-8", """{"ok":false,"error":"Invalid command"}""".toByteArray())
                        return
                    }
                    val handled = controlHandler?.invoke(cmd) == true
                    if (handled) {
                        writeResponse(output, "200 OK", "application/json; charset=utf-8", """{"ok":true}""".toByteArray())
                    } else {
                        writeResponse(output, "503 Service Unavailable", "application/json; charset=utf-8", """{"ok":false,"error":"Remote control not enabled on Android"}""".toByteArray())
                    }
                }

                request.method == "POST" && request.path == "/api/auth" -> {
                    val submittedPin = extractPinFromBody(request.body)
                    if (pinCode.isEmpty() || submittedPin == pinCode) {
                        val cookieHeader = if (pinCode.isNotEmpty()) {
                            "Set-Cookie: lancast_pin=$pinCode; Path=/; SameSite=Lax\r\n"
                        } else {
                            ""
                        }
                        writeResponse(
                            output = output,
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = """{"ok":true}""".toByteArray(StandardCharsets.UTF_8),
                            extraHeaders = cookieHeader
                        )
                    } else {
                        writeResponse(
                            output = output,
                            status = "401 Unauthorized",
                            contentType = "application/json; charset=utf-8",
                            body = """{"ok":false}""".toByteArray(StandardCharsets.UTF_8)
                        )
                    }
                }

                request.method == "GET" && request.path == "/snapshot.jpg" -> {
                    if (!isAuthorized(request)) {
                        writeResponse(output, "401 Unauthorized", "text/plain", "PIN required".toByteArray())
                        return
                    }
                    val latest = broadcaster.getLatest()
                    if (latest == null) {
                        writeResponse(output, "503 Service Unavailable", "text/plain", "No frame available yet".toByteArray())
                    } else {
                        writeResponse(output, "200 OK", latest.mimeType, latest.bytes)
                    }
                }

                request.method == "GET" && request.path == "/stream.mjpg" -> {
                    if (!isAuthorized(request)) {
                        writeResponse(output, "401 Unauthorized", "text/plain", "PIN required".toByteArray())
                        return
                    }
                    socket.soTimeout = 0
                    streamMjpeg(output)
                }

                request.method == "GET" && request.path == "/ws/audio" -> {
                    if (!isAuthorized(request)) {
                        writeResponse(output, "401 Unauthorized", "text/plain", "PIN required".toByteArray())
                        return
                    }
                    val wsKey = request.headers["sec-websocket-key"]
                    if (wsKey.isNullOrBlank()) {
                        writeResponse(output, "400 Bad Request", "text/plain", "Missing Sec-WebSocket-Key".toByteArray())
                        return
                    }
                    socket.soTimeout = 0
                    streamAudioWebSocket(socket, input, output, wsKey)
                }

                else -> {
                    writeResponse(output, "404 Not Found", "text/plain", "Not Found".toByteArray())
                }
            }
        } catch (_: IOException) {
            // Client closed connection or socket timed out.
        } finally {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun streamMjpeg(output: BufferedOutputStream) {
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate, pre-check=0, post-check=0, max-age=0\r\n")
            append("Pragma: no-cache\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        val count = activeViewers.incrementAndGet()
        onViewerCountChanged(count)
        try {
            var lastSeq = 0L
            broadcaster.getLatest()?.let { initial ->
                writeFramePart(output, initial.bytes, initial.mimeType)
                lastSeq = initial.sequence
            }

            while (running.get()) {
                val next = broadcaster.awaitNextFrame(lastSeq, timeoutMs = 2000L) ?: continue
                if (next.sequence <= lastSeq) continue
                writeFramePart(output, next.bytes, next.mimeType)
                lastSeq = next.sequence
            }
        } finally {
            val remaining = activeViewers.decrementAndGet().coerceAtLeast(0)
            onViewerCountChanged(remaining)
        }
    }

    private fun streamAudioWebSocket(
        socket: Socket,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        wsKey: String
    ) {
        val wsOpen = AtomicBoolean(true)
        val subscription = audioBroadcaster.openSubscription()
        try {
            val accept = computeWebSocketAccept(wsKey)
            val handshake = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: $accept\r\n")
                append("\r\n")
            }
            output.write(handshake.toByteArray(StandardCharsets.US_ASCII))
            output.flush()

            clientPool?.execute {
                try {
                    while (running.get() && wsOpen.get()) {
                        val b0 = input.read()
                        if (b0 == -1) break
                        val opcode = b0 and 0x0F
                        if (opcode == 0x8) break // Client close frame
                        val b1 = input.read()
                        if (b1 == -1) break
                        val masked = (b1 and 0x80) != 0
                        var len = (b1 and 0x7F).toLong()
                        if (len == 126L) {
                            val hi = input.read()
                            val lo = input.read()
                            if (hi == -1 || lo == -1) break
                            len = ((hi shl 8) or lo).toLong()
                        } else if (len == 127L) {
                            var ext = 0L
                            for (i in 0 until 8) {
                                val next = input.read()
                                if (next == -1) {
                                    ext = -1L
                                    break
                                }
                                ext = (ext shl 8) or next.toLong()
                            }
                            if (ext < 0) break
                            len = ext
                        }
                        val toSkip = len + if (masked) 4L else 0L
                        var skipped = 0L
                        while (skipped < toSkip) {
                            val n = input.skip(toSkip - skipped)
                            if (n <= 0) {
                                if (input.read() == -1) break
                                skipped += 1
                            } else {
                                skipped += n
                            }
                        }
                    }
                } catch (_: IOException) {
                } finally {
                    wsOpen.set(false)
                    try {
                        socket.close()
                    } catch (_: IOException) {
                    }
                }
            }

            while (running.get() && wsOpen.get()) {
                val chunk = subscription.pollChunk(timeoutMs = 1500L)
                if (chunk != null) {
                    writeWebSocketFrame(output, opcode = 0x2, payload = chunk)
                } else if (running.get() && wsOpen.get()) {
                    writeWebSocketFrame(output, opcode = 0x9, payload = ByteArray(0))
                }
            }
        } finally {
            wsOpen.set(false)
            audioBroadcaster.unsubscribe(subscription)
        }
    }

    private fun writeFramePart(
        output: BufferedOutputStream,
        frameBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ) {
        val partHeader = buildString {
            append("--$BOUNDARY\r\n")
            append("Content-Type: $mimeType\r\n")
            append("Content-Length: ${frameBytes.size}\r\n")
            append("\r\n")
        }
        output.write(partHeader.toByteArray(StandardCharsets.US_ASCII))
        output.write(frameBytes)
        output.write(CRLF)
        output.flush()
    }

    private fun writeResponse(
        output: BufferedOutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: String = ""
    ) {
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
            append("Connection: close\r\n")
            if (extraHeaders.isNotEmpty()) append(extraHeaders)
            append("\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    internal fun isAuthorized(request: HttpRequest): Boolean {
        if (pinCode.isEmpty()) return true
        val queryPin = request.queryParams["pin"]
        if (queryPin == pinCode) return true
        val cookieHeader = request.headers["cookie"] ?: return false
        val cookies = cookieHeader.split(";")
        for (pair in cookies) {
            val parts = pair.trim().split("=", limit = 2)
            if (parts.size == 2 && parts[0].trim() == "lancast_pin" && parts[1].trim() == pinCode) {
                return true
            }
        }
        return false
    }

    companion object {
        private const val BOUNDARY = "frame"
        private const val WS_MAGIC_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private val CRLF = "\r\n".toByteArray(StandardCharsets.US_ASCII)

        internal fun computeWebSocketAccept(key: String): String {
            val sha1 = MessageDigest.getInstance("SHA-1")
            val digest = sha1.digest((key.trim() + WS_MAGIC_GUID).toByteArray(StandardCharsets.US_ASCII))
            return Base64.getEncoder().encodeToString(digest)
        }

        internal fun writeWebSocketFrame(
            output: BufferedOutputStream,
            opcode: Int,
            payload: ByteArray
        ) {
            output.write(0x80 or (opcode and 0x0F))
            val len = payload.size
            when {
                len <= 125 -> output.write(len)
                len <= 65535 -> {
                    output.write(126)
                    output.write((len ushr 8) and 0xFF)
                    output.write(len and 0xFF)
                }
                else -> {
                    output.write(127)
                    val longLen = len.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        output.write(((longLen ushr shift) and 0xFF).toInt())
                    }
                }
            }
            if (payload.isNotEmpty()) {
                output.write(payload)
            }
            output.flush()
        }

        internal fun readHttpRequest(input: InputStream): HttpRequest? {
            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0
            var prev2 = 0
            var prev1 = 0
            while (headerBytes.size() < 16_384) {
                val b = input.read()
                if (b == -1) return null
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                    break
                }
                if (prev1 == '\n'.code && b == '\n'.code) {
                    break
                }
                prev3 = prev2
                prev2 = prev1
                prev1 = b
            }

            val rawHeader = headerBytes.toString(StandardCharsets.UTF_8.name())
            val lines = rawHeader.split(Regex("\r?\n")).filter { it.isNotEmpty() }
            if (lines.isEmpty()) return null

            val requestLineParts = lines.first().split(" ")
            if (requestLineParts.size < 2) return null
            val method = requestLineParts[0].uppercase()
            val rawTarget = requestLineParts[1]
            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryParams = if (qIdx >= 0) parseQuery(rawTarget.substring(qIdx + 1)) else emptyMap()

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val colon = lines[i].indexOf(':')
                if (colon > 0) {
                    val key = lines[i].substring(0, colon).trim().lowercase()
                    val value = lines[i].substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8192) ?: 0
            val body = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                String(buf, 0, readTotal, StandardCharsets.UTF_8)
            } else {
                ""
            }

            return HttpRequest(method, path, queryParams, headers, body)
        }

        internal fun parseQuery(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            return query.split("&")
                .mapNotNull { part ->
                    if (part.isEmpty()) return@mapNotNull null
                    val eq = part.indexOf('=')
                    if (eq >= 0) {
                        val k = URLDecoder.decode(part.substring(0, eq), "UTF-8")
                        val v = URLDecoder.decode(part.substring(eq + 1), "UTF-8")
                        k to v
                    } else {
                        URLDecoder.decode(part, "UTF-8") to ""
                    }
                }
                .toMap()
        }

        internal fun extractPinFromBody(body: String): String {
            val trimmed = body.trim()
            val jsonMatch = Regex("\"pin\"\\s*:\\s*\"([^\"]*)\"").find(trimmed)
            if (jsonMatch != null) return jsonMatch.groupValues[1]
            val formParams = parseQuery(trimmed)
            return formParams["pin"] ?: ""
        }

        internal fun parseControlCommand(body: String): ControlCommand? {
            val trimmed = body.trim()
            if (trimmed.isEmpty()) return null
            val type = extractJsonString(trimmed, "type")?.lowercase() ?: return null
            return when (type) {
                "tap" -> {
                    val x = extractJsonFloat(trimmed, "x") ?: return null
                    val y = extractJsonFloat(trimmed, "y") ?: return null
                    ControlCommand.Tap(x, y)
                }
                "swipe" -> {
                    val x1 = extractJsonFloat(trimmed, "x1") ?: return null
                    val y1 = extractJsonFloat(trimmed, "y1") ?: return null
                    val x2 = extractJsonFloat(trimmed, "x2") ?: return null
                    val y2 = extractJsonFloat(trimmed, "y2") ?: return null
                    val dur = extractJsonFloat(trimmed, "duration")?.toLong() ?: 220L
                    ControlCommand.Swipe(x1, y1, x2, y2, dur)
                }
                "nav" -> {
                    val action = extractJsonString(trimmed, "action") ?: return null
                    ControlCommand.Nav(action)
                }
                "text" -> {
                    val text = extractJsonString(trimmed, "text") ?: return null
                    val replace = Regex("\"replace\"\\s*:\\s*true").containsMatchIn(trimmed)
                    ControlCommand.Text(text, replace)
                }
                else -> null
            }
        }

        private fun extractJsonString(json: String, key: String): String? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            val raw = regex.find(json)?.groupValues?.get(1) ?: return null
            return raw
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\t", "\t")
        }

        private fun extractJsonFloat(json: String, key: String): Float? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
            return regex.find(json)?.groupValues?.get(1)?.toFloatOrNull()
        }
    }
}
