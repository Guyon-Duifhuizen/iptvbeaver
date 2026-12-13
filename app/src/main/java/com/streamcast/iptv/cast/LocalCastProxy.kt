package com.streamcast.iptv.cast

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight local HTTP proxy running on the phone's Wi-Fi IP while casting.
 * Solves two common Chromecast + IPTV failures:
 *  1) Injects Access-Control-Allow-Origin: * headers (Chromecast requires CORS for HLS)
 *  2) Sends the configured User-Agent so IPTV servers don't reject Chromecast's default UA
 *  3) Rewrites relative & absolute URLs inside .m3u8 playlists to keep segments flowing through the proxy
 */
class LocalCastProxy(
    private var userAgent: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private var localPort: Int = 0

    fun updateUserAgent(ua: String) {
        userAgent = ua
    }

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            val socket = ServerSocket(0) // Bind to any available port
            serverSocket = socket
            localPort = socket.localPort
            running.set(true)
            executor.execute { acceptLoop(socket) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        localPort = 0
    }

    /**
     * Returns a local Wi-Fi URL that Chromecast can reach, or null if no Wi-Fi IPv4 address is found.
     */
    fun buildProxyUrl(targetUrl: String, isHls: Boolean): String? {
        if (!running.get() && !start()) return null
        val ip = getLocalWifiIpv4() ?: return null
        val encoded = URLEncoder.encode(targetUrl, "UTF-8")
        val ext = if (isHls) "stream.m3u8" else "stream.ts"
        return "http://$ip:$localPort/$ext?u=$encoded"
    }

    private fun acceptLoop(server: ServerSocket) {
        while (running.get() && !server.isClosed) {
            try {
                val clientSocket = server.accept()
                executor.execute { handleClient(clientSocket) }
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 30_000
                s.tcpNoDelay = true
                s.sendBufferSize = 256 * 1024
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return

                val method = parts[0].uppercase()
                val rawPath = parts[1]

                var rangeHeader: String? = null
                while (true) {
                    val headerLine = reader.readLine() ?: break
                    if (headerLine.isEmpty()) break
                    if (headerLine.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = headerLine.substringAfter(":").trim()
                    }
                }

                val out = s.getOutputStream()

                if (method == "OPTIONS") {
                    writeCorsPreflight(out)
                    return
                }

                val query = rawPath.substringAfter("?", "")
                val encodedUrl = query.split("&")
                    .firstOrNull { it.startsWith("u=") }
                    ?.substringAfter("u=")
                    ?: run {
                        writeSimpleError(out, 400, "Missing target URL")
                        return
                    }

                val targetUrl = URLDecoder.decode(encodedUrl, "UTF-8")
                proxyRequest(targetUrl, rangeHeader, isHead = (method == "HEAD"), out = out)
            } catch (_: Exception) {
                // Client disconnected or network interrupted
            }
        }
    }

    private fun proxyRequest(targetUrl: String, rangeHeader: String?, isHead: Boolean, out: OutputStream) {
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")

        if (!rangeHeader.isNullOrBlank()) {
            reqBuilder.header("Range", rangeHeader)
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val contentType = resp.header("Content-Type") ?: guessContentType(finalUrl)
            val body = resp.body

            if (!resp.isSuccessful || body == null) {
                writeSimpleError(out, resp.code, resp.message.ifEmpty { "Upstream error" })
                return
            }

            val isPlaylist = contentType.contains("mpegurl", ignoreCase = true) ||
                finalUrl.lowercase().substringBefore("?").endsWith(".m3u8")

            if (isPlaylist) {
                val text = body.string()
                val rewritten = rewriteM3u8(text, finalUrl)
                val bytes = rewritten.toByteArray(Charsets.UTF_8)
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/x-mpegurl\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
                    append("Access-Control-Allow-Headers: *\r\n")
                    append("Cache-Control: no-cache\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.UTF_8))
                if (!isHead) {
                    out.write(bytes)
                }
                out.flush()
            } else {
                val statusLine = if (resp.code == 206) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val contentLength = resp.header("Content-Length")
                val contentRange = resp.header("Content-Range")
                val headers = buildString {
                    append("$statusLine\r\n")
                    append("Content-Type: $contentType\r\n")
                    if (contentLength != null) append("Content-Length: $contentLength\r\n")
                    if (contentRange != null) append("Content-Range: $contentRange\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
                    append("Access-Control-Allow-Headers: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.UTF_8))
                out.flush()

                if (!isHead) {
                    val buffer = ByteArray(128 * 1024)
                    val stream = body.byteStream()
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
        }
    }

    private fun rewriteM3u8(playlist: String, baseUrl: String): String {
        val baseHttpUrl = baseUrl.toHttpUrlOrNull() ?: return playlist
        val ip = getLocalWifiIpv4() ?: return playlist
        val prefix = "http://$ip:$localPort"

        return playlist.lineSequence().joinToString("\n") { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) {
                rawLine
            } else if (line.startsWith("#")) {
                // Rewrite URI="..." inside tags like #EXT-X-KEY or #EXT-X-MEDIA
                if (line.contains("URI=\"")) {
                    Regex("""URI="([^"]+)"""").replace(line) { match ->
                        val uri = match.groupValues[1]
                        val resolved = baseHttpUrl.resolve(uri)?.toString() ?: uri
                        val encoded = URLEncoder.encode(resolved, "UTF-8")
                        val ext = if (resolved.lowercase().contains(".m3u8")) "sub.m3u8" else "seg.bin"
                        """URI="$prefix/$ext?u=$encoded""""
                    }
                } else {
                    rawLine
                }
            } else {
                val resolved = baseHttpUrl.resolve(line)?.toString() ?: line
                val encoded = URLEncoder.encode(resolved, "UTF-8")
                val ext = if (resolved.lowercase().substringBefore("?").endsWith(".m3u8")) {
                    "sub.m3u8"
                } else {
                    "seg.ts"
                }
                "$prefix/$ext?u=$encoded"
            }
        }
    }

    private fun writeCorsPreflight(out: OutputStream) {
        val resp = "HTTP/1.1 204 No Content\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: *\r\n" +
            "Connection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun writeSimpleError(out: OutputStream, code: Int, message: String) {
        val resp = "HTTP/1.1 $code $message\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun guessContentType(url: String): String {
        val lower = url.lowercase().substringBefore("?")
        return when {
            lower.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            lower.endsWith(".ts") -> "video/mp2t"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".mkv") -> "video/x-matroska"
            else -> "application/octet-stream"
        }
    }

    private fun getLocalWifiIpv4(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ni.name.startsWith("wlan", ignoreCase = true) ||
                            ni.name.startsWith("eth", ignoreCase = true)
                        ) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }
}
