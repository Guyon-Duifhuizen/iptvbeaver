package com.streamcast.iptv

import com.streamcast.iptv.cast.LocalCastProxy
import com.streamcast.iptv.cast.StreamUrlHelper
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.Executors

class CastAndSyncVerificationTest {

    private fun buildTsPesPacket(pid: Int, streamId: Int, pts90k: Long, cc: Int): ByteArray {
        val pkt = ByteArray(188) { 0xFF.toByte() }
        pkt[0] = 0x47
        pkt[1] = (0x40 or ((pid shr 8) and 0x1F)).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        pkt[3] = (0x10 or (cc and 0x0F)).toByte()
        pkt[4] = 0x00
        pkt[5] = 0x00
        pkt[6] = 0x01
        pkt[7] = streamId.toByte()
        pkt[8] = 0x00
        pkt[9] = 0x00
        pkt[10] = 0x80.toByte()
        pkt[11] = 0x80.toByte()
        pkt[12] = 0x05
        pkt[13] = (0x20 or (((pts90k ushr 30) and 0x07).toInt() shl 1) or 0x01).toByte()
        pkt[14] = ((pts90k ushr 22) and 0xFF).toByte()
        pkt[15] = ((((pts90k ushr 15) and 0x7F).toInt() shl 1) or 0x01).toByte()
        pkt[16] = ((pts90k ushr 7) and 0xFF).toByte()
        pkt[17] = ((((pts90k) and 0x7F).toInt() shl 1) or 0x01).toByte()
        return pkt
    }

    private fun extractPts(pkt: ByteArray, offset: Int): Pair<Int, Long>? {
        if (pkt[offset] != 0x47.toByte()) return null
        val pid = ((pkt[offset + 1].toInt() and 0x1F) shl 8) or (pkt[offset + 2].toInt() and 0xFF)
        if ((pkt[offset + 1].toInt() and 0x40) == 0) return null
        if (pkt[offset + 4] != 0x00.toByte() || pkt[offset + 5] != 0x00.toByte() || pkt[offset + 6] != 0x01.toByte()) {
            return null
        }
        val b0 = pkt[offset + 13].toLong() and 0xFF
        val b1 = pkt[offset + 14].toLong() and 0xFF
        val b2 = pkt[offset + 15].toLong() and 0xFF
        val b3 = pkt[offset + 16].toLong() and 0xFF
        val b4 = pkt[offset + 17].toLong() and 0xFF
        val pts = (((b0 ushr 1) and 0x07) shl 30) or
            (b1 shl 22) or
            (((b2 ushr 1) and 0x7F) shl 15) or
            (b3 shl 7) or
            ((b4 ushr 1) and 0x7F)
        return pid to pts
    }

    @Test
    fun testStreamUrlHelperToggleAndManualCastOverride() {
        val baseTs = "http://example-iptv.invalid/live/user/pass/479814.ts"
        // Default Cast auto-converts .ts -> .m3u8 when preferHls = true
        val autoHls = StreamUrlHelper.prepareForCast(baseTs, "LIVE", preferHls = true)
        assertEquals("http://example-iptv.invalid/live/user/pass/479814.m3u8", autoHls.url)
        assertEquals("application/x-mpegurl", autoHls.mimeType)

        // Toggling from the active Cast HLS URL switches cleanly back to .ts
        val toggledToTs = StreamUrlHelper.toggleTsHls(autoHls.url)
        assertEquals(baseTs, toggledToTs)

        // When user explicitly overrides to .ts (preferHls = false), it must stay video/mp2t
        val manualTs = StreamUrlHelper.prepareForCast(toggledToTs, "LIVE", preferHls = false)
        assertEquals(baseTs, manualTs.url)
        assertEquals("video/mp2t", manualTs.mimeType)

        // Query-string TS/HLS URLs also toggle cleanly
        assertEquals(
            "http://example-iptv.invalid/stream.m3u8?token=abc",
            StreamUrlHelper.toggleTsHls("http://example-iptv.invalid/stream.ts?token=abc")
        )
        assertEquals(
            "http://example-iptv.invalid/stream.ts?token=abc",
            StreamUrlHelper.toggleTsHls("http://example-iptv.invalid/stream.m3u8?token=abc")
        )
    }

    @Test
    fun testLocalCastProxyKeepAliveAndZeroAvPtsSkew() {
        val videoPid = 0x100
        val audioPid = 0x101
        val tsOut = ByteArrayOutputStream()
        for (i in 0 until 50) {
            val pts = 90_000L + i * 1_800L
            tsOut.write(buildTsPesPacket(videoPid, 0xE0, pts, i))
            tsOut.write(buildTsPesPacket(audioPid, 0xC0, pts, i))
        }
        val segmentBytes = tsOut.toByteArray()

        val upstream = ServerSocket(0)
        val port = upstream.localPort
        val exec = Executors.newCachedThreadPool()

        exec.execute {
            while (!upstream.isClosed) {
                try {
                    val sock = upstream.accept()
                    exec.execute {
                        sock.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                            val reqLine = reader.readLine() ?: return@use
                            val path = reqLine.split(" ").getOrNull(1) ?: "/"
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val out = s.getOutputStream()
                            when {
                                path.endsWith(".m3u8") -> {
                                    val body = "#EXTM3U\n#EXTINF:2.0,\nseg0.ts\n".toByteArray()
                                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/x-mpegurl\r\n" +
                                        "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                    out.write(hdr.toByteArray())
                                    out.write(body)
                                    out.flush()
                                }
                                path.contains("unbounded_live.ts") -> {
                                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nConnection: close\r\n\r\n"
                                    out.write(hdr.toByteArray())
                                    out.write(segmentBytes)
                                    out.flush()
                                }
                                else -> {
                                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\n" +
                                        "Content-Length: ${segmentBytes.size}\r\nConnection: close\r\n\r\n"
                                    out.write(hdr.toByteArray())
                                    out.write(segmentBytes)
                                    out.flush()
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }

        val proxy = LocalCastProxy("IPTVSmartersPro")
        try {
            assertTrue(proxy.start())
            val client = OkHttpClient()
            val m3u8Url = proxy.buildProxyUrl("http://127.0.0.1:$port/live/ch.m3u8", isHls = true)
            assertNotNull(m3u8Url)

            // 1) OPTIONS preflight supports keep-alive
            client.newCall(Request.Builder().url(m3u8Url!!).method("OPTIONS", null).build()).execute().use { resp ->
                assertEquals(204, resp.code)
                assertEquals("keep-alive", resp.header("Connection"))
            }

            // 2) M3U8 playlist supports keep-alive and rewrites segment URL
            var segUrl = ""
            client.newCall(Request.Builder().url(m3u8Url).get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("keep-alive", resp.header("Connection"))
                segUrl = resp.body!!.string().lines().first { it.startsWith("http://") }
            }

            // 3) Bounded HLS .ts segment supports keep-alive and preserves 0.0ms A/V PTS skew
            val received: ByteArray
            client.newCall(Request.Builder().url(segUrl).get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("keep-alive", resp.header("Connection"))
                received = resp.body!!.bytes()
            }
            assertTrue(segmentBytes.contentEquals(received))

            val vPts = mutableListOf<Long>()
            val aPts = mutableListOf<Long>()
            var pos = 0
            while (pos + 188 <= received.size) {
                extractPts(received, pos)?.let { (pid, pts) ->
                    if (pid == videoPid) vPts.add(pts)
                    if (pid == audioPid) aPts.add(pts)
                }
                pos += 188
            }
            assertEquals(50, vPts.size)
            assertEquals(50, aPts.size)
            val maxSkewMs = vPts.zip(aPts).maxOf { (v, a) -> kotlin.math.abs(a - v) / 90.0 }
            assertEquals(0.0, maxSkewMs, 0.0001)

            // 4) Unbounded live .ts stream (no Content-Length) must cleanly use Connection: close
            val liveTsUrl = proxy.buildProxyUrl("http://127.0.0.1:$port/live/unbounded_live.ts", isHls = false)!!
            client.newCall(Request.Builder().url(liveTsUrl).get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("close", resp.header("Connection"))
                assertTrue(segmentBytes.contentEquals(resp.body!!.bytes()))
            }
        } finally {
            proxy.stop()
            upstream.close()
            exec.shutdownNow()
        }
    }
}
