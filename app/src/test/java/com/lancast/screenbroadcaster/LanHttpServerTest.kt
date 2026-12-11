package com.lancast.screenbroadcaster

import com.lancast.screenbroadcaster.network.AudioBroadcaster
import com.lancast.screenbroadcaster.network.FrameBroadcaster
import com.lancast.screenbroadcaster.network.LanHttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets

class LanHttpServerTest {

    @Test
    fun servesViewerHtmlStatusAndSnapshots() {
        val broadcaster = FrameBroadcaster()
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            pinCode = "",
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(streaming = true, width = 720, height = 1600, fps = 20)
            }
        )
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.boundPort}"

            val htmlConn = (URL("$baseUrl/").openConnection() as HttpURLConnection)
            assertEquals(200, htmlConn.responseCode)
            val html = htmlConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("<title>LAN Screen Cast</title>"))
            assertTrue(html.contains("/stream.mjpg"))

            val statusConn = (URL("$baseUrl/api/status").openConnection() as HttpURLConnection)
            assertEquals(200, statusConn.responseCode)
            val statusJson = statusConn.inputStream.bufferedReader().readText()
            assertTrue(statusJson.contains("\"streaming\":true"))
            assertTrue(statusJson.contains("\"width\":720"))

            val emptySnap = (URL("$baseUrl/snapshot.jpg").openConnection() as HttpURLConnection)
            assertEquals(503, emptySnap.responseCode)

            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x42, 0xFF.toByte(), 0xD9.toByte())
            broadcaster.publish(fakeJpeg, 720, 1600)

            val snapConn = (URL("$baseUrl/snapshot.jpg").openConnection() as HttpURLConnection)
            assertEquals(200, snapConn.responseCode)
            val receivedBytes = snapConn.inputStream.readBytes()
            assertArrayEquals(fakeJpeg, receivedBytes)
        } finally {
            broadcaster.shutdown()
            server.stop()
        }
    }

    @Test
    fun enforcesPinAuthenticationWhenConfigured() {
        val broadcaster = FrameBroadcaster()
        broadcaster.publish(byteArrayOf(1, 2, 3), 640, 480)
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            pinCode = "4321",
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(streaming = true, width = 640, height = 480, fps = 15)
            }
        )
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.boundPort}"

            val unauthSnap = (URL("$baseUrl/snapshot.jpg").openConnection() as HttpURLConnection)
            assertEquals(401, unauthSnap.responseCode)

            val badAuth = (URL("$baseUrl/api/auth").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write("""{"pin":"0000"}""".toByteArray(StandardCharsets.UTF_8)) }
            }
            assertEquals(401, badAuth.responseCode)

            val goodAuth = (URL("$baseUrl/api/auth").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write("""{"pin":"4321"}""".toByteArray(StandardCharsets.UTF_8)) }
            }
            assertEquals(200, goodAuth.responseCode)
            val setCookie = goodAuth.getHeaderField("Set-Cookie")
            assertTrue(setCookie.contains("lancast_pin=4321"))

            val authedSnap = (URL("$baseUrl/snapshot.jpg?pin=4321").openConnection() as HttpURLConnection)
            assertEquals(200, authedSnap.responseCode)
        } finally {
            broadcaster.shutdown()
            server.stop()
        }
    }

    @Test
    fun streamsMultipartMjpegFrames() {
        val broadcaster = FrameBroadcaster()
        broadcaster.publish(byteArrayOf(10, 20, 30), 480, 800)
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(streaming = true, width = 480, height = 800, fps = 20)
            }
        )
        server.start()
        try {
            val conn = (URL("http://127.0.0.1:${server.boundPort}/stream.mjpg").openConnection() as HttpURLConnection)
            conn.readTimeout = 2000
            assertEquals(200, conn.responseCode)
            assertTrue(conn.contentType.startsWith("multipart/x-mixed-replace; boundary=frame"))

            val input = BufferedInputStream(conn.inputStream)
            val buf = ByteArray(256)
            val n = input.read(buf)
            assertTrue(n > 0)
            val chunk = String(buf, 0, n, StandardCharsets.US_ASCII)
            assertTrue(chunk.contains("--frame"))
            assertTrue(chunk.contains("Content-Type: image/jpeg"))
            conn.disconnect()
        } finally {
            broadcaster.shutdown()
            server.stop()
        }
    }

    @Test
    fun upgradesAndStreamsBinaryAudioOverWebSocket() {
        val broadcaster = FrameBroadcaster()
        val audioBroadcaster = AudioBroadcaster()
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            audioBroadcaster = audioBroadcaster,
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(
                    streaming = true,
                    width = 480,
                    height = 800,
                    fps = 20,
                    audioEnabled = true
                )
            }
        )
        server.start()
        try {
            val wsKey = "dGhlIHNhbXBsZSBub25jZQ=="
            assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", LanHttpServer.computeWebSocketAccept(wsKey))

            Socket("127.0.0.1", server.boundPort).use { socket ->
                socket.soTimeout = 2000
                val out = socket.getOutputStream()
                val req = "GET /ws/audio HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: $wsKey\r\nSec-WebSocket-Version: 13\r\n\r\n"
                out.write(req.toByteArray(StandardCharsets.US_ASCII))
                out.flush()

                val input = BufferedInputStream(socket.getInputStream())
                val headerBuilder = StringBuilder()
                while (!headerBuilder.endsWith("\r\n\r\n")) {
                    val ch = input.read()
                    if (ch == -1) break
                    headerBuilder.append(ch.toChar())
                }
                val headerText = headerBuilder.toString()
                assertTrue(headerText.contains("101 Switching Protocols"))
                assertTrue(headerText.contains("Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))

                val pcm = byteArrayOf(0x11, 0x22, 0x33, 0x44)
                audioBroadcaster.publish(pcm)

                val b0 = input.read()
                val b1 = input.read()
                assertEquals(0x82, b0)
                assertEquals(pcm.size, b1)
                val received = ByteArray(pcm.size)
                var read = 0
                while (read < pcm.size) {
                    val r = input.read(received, read, pcm.size - read)
                    if (r <= 0) break
                    read += r
                }
                assertArrayEquals(pcm, received)
            }
        } finally {
            audioBroadcaster.shutdown()
            broadcaster.shutdown()
            server.stop()
        }
    }

    @Test
    fun parsesAndDispatchesRemoteControlCommands() {
        val broadcaster = FrameBroadcaster()
        val receivedCommands = mutableListOf<LanHttpServer.ControlCommand>()
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            pinCode = "1234",
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(
                    streaming = true,
                    width = 1080,
                    height = 2400,
                    fps = 20,
                    remoteControlEnabled = true
                )
            },
            controlHandler = { cmd ->
                receivedCommands.add(cmd)
                true
            }
        )
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.boundPort}"

            val unauth = (URL("$baseUrl/api/control").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write("""{"type":"tap","x":0.5,"y":0.5}""".toByteArray()) }
            }
            assertEquals(401, unauth.responseCode)

            val tapConn = (URL("$baseUrl/api/control?pin=1234").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write("""{"type":"tap","x":0.25,"y":0.75}""".toByteArray()) }
            }
            assertEquals(200, tapConn.responseCode)

            val swipeConn = (URL("$baseUrl/api/control?pin=1234").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use {
                    it.write("""{"type":"swipe","x1":0.5,"y1":0.8,"x2":0.5,"y2":0.2,"duration":180}""".toByteArray())
                }
            }
            assertEquals(200, swipeConn.responseCode)

            val navConn = (URL("$baseUrl/api/control?pin=1234").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write("""{"type":"nav","action":"back"}""".toByteArray()) }
            }
            assertEquals(200, navConn.responseCode)

            val textConn = (URL("$baseUrl/api/control?pin=1234").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                outputStream.use { it.write("""{"type":"text","text":"hello","replace":true}""".toByteArray()) }
            }
            assertEquals(200, textConn.responseCode)

            assertEquals(4, receivedCommands.size)
            assertEquals(LanHttpServer.ControlCommand.Tap(0.25f, 0.75f), receivedCommands[0])
            assertEquals(LanHttpServer.ControlCommand.Swipe(0.5f, 0.8f, 0.5f, 0.2f, 180L), receivedCommands[1])
            assertEquals(LanHttpServer.ControlCommand.Nav("back"), receivedCommands[2])
            assertEquals(LanHttpServer.ControlCommand.Text("hello", true), receivedCommands[3])
        } finally {
            broadcaster.shutdown()
            server.stop()
        }
    }

    @Test
    fun servesPngFramesWithMatchingContentType() {
        val broadcaster = FrameBroadcaster()
        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        broadcaster.publish(fakePng, 1080, 1920, mimeType = "image/png")
        val server = LanHttpServer(
            port = 0,
            broadcaster = broadcaster,
            statusProvider = {
                LanHttpServer.StreamStatusSnapshot(streaming = true, width = 1080, height = 1920, fps = 15)
            }
        )
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.boundPort}"
            val snap = (URL("$baseUrl/snapshot.jpg").openConnection() as HttpURLConnection)
            assertEquals(200, snap.responseCode)
            assertEquals("image/png", snap.contentType)
            assertArrayEquals(fakePng, snap.inputStream.readBytes())
        } finally {
            broadcaster.shutdown()
            server.stop()
        }
    }
}
