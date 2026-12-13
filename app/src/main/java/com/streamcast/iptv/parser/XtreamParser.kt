package com.streamcast.iptv.parser

import android.util.JsonReader
import android.util.JsonToken
import com.streamcast.iptv.data.ChannelEntity
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.InputStream
import java.io.InputStreamReader

data class XtreamCredentials(
    val baseUrl: String,
    val username: String,
    val password: String,
    val output: String
) {
    fun apiUrl(action: String? = null): String {
        val base = "$baseUrl/player_api.php?username=$username&password=$password"
        return if (action.isNullOrBlank()) base else "$base&action=$action"
    }

    fun liveStreamUrl(streamId: String): String {
        return "$baseUrl/live/$username/$password/$streamId.$output"
    }

    fun vodStreamUrl(streamId: String, extension: String): String {
        val ext = extension.ifBlank { "mp4" }.trimStart('.')
        return "$baseUrl/movie/$username/$password/$streamId.$ext"
    }

    companion object {
        /**
         * Extracts Xtream Codes credentials from a standard get.php or player_api.php URL.
         */
        fun fromUrl(rawUrl: String): XtreamCredentials? {
            val httpUrl = rawUrl.trim().toHttpUrlOrNull() ?: return null
            val path = httpUrl.encodedPath.lowercase()
            if (!path.endsWith("/get.php") && !path.endsWith("/player_api.php")) {
                return null
            }
            val user = httpUrl.queryParameter("username")?.trim() ?: return null
            val pass = httpUrl.queryParameter("password")?.trim() ?: return null
            if (user.isEmpty() || pass.isEmpty()) return null

            val defaultPort = (httpUrl.scheme == "http" && httpUrl.port == 80) ||
                (httpUrl.scheme == "https" && httpUrl.port == 443)
            val portSuffix = if (defaultPort) "" else ":${httpUrl.port}"
            val baseUrl = "${httpUrl.scheme}://${httpUrl.host}$portSuffix"

            val rawOutput = httpUrl.queryParameter("output")?.lowercase()?.trim()
            val output = when (rawOutput) {
                "m3u8", "hls" -> "m3u8"
                else -> "ts"
            }

            return XtreamCredentials(
                baseUrl = baseUrl,
                username = user,
                password = pass,
                output = output
            )
        }
    }
}

/**
 * Memory-efficient streaming JSON parser for Xtream Codes API responses.
 * Uses Android's streaming JsonReader so 50MB+ responses never cause OutOfMemoryError.
 */
object XtreamParser {

    fun parseCategories(inputStream: InputStream): Map<String, String> {
        val map = HashMap<String, String>(512)
        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return map
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var id = ""
                var name = ""
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "category_id" -> id = reader.nextStringOrEmpty()
                        "category_name" -> name = reader.nextStringOrEmpty()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    map[id] = name
                }
            }
            reader.endArray()
        }
        return map
    }

    suspend fun parseStreams(
        inputStream: InputStream,
        categories: Map<String, String>,
        creds: XtreamCredentials,
        isVod: Boolean,
        startingCount: Int,
        batchSize: Int = 2000,
        onBatch: suspend (List<ChannelEntity>, totalParsed: Int) -> Unit
    ): Int {
        val batch = ArrayList<ChannelEntity>(batchSize)
        var total = startingCount

        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return total
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var name = ""
                var streamId = ""
                var logo = ""
                var categoryId = ""
                var tvgId = ""
                var containerExt = "mp4"

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "name" -> name = reader.nextStringOrEmpty()
                        "stream_id" -> streamId = reader.nextStringOrEmpty()
                        "stream_icon" -> logo = reader.nextStringOrEmpty()
                        "category_id" -> categoryId = reader.nextStringOrEmpty()
                        "epg_channel_id" -> tvgId = reader.nextStringOrEmpty()
                        "container_extension" -> containerExt = reader.nextStringOrEmpty()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()

                if (streamId.isEmpty()) continue
                val groupName = categories[categoryId]
                    ?: if (isVod) "Movies" else "Live TV"
                val streamUrl = if (isVod) {
                    creds.vodStreamUrl(streamId, containerExt)
                } else {
                    creds.liveStreamUrl(streamId)
                }

                batch.add(
                    ChannelEntity(
                        name = name.ifBlank { "Channel $streamId" },
                        groupName = groupName,
                        logoUrl = logo,
                        streamUrl = streamUrl,
                        tvgId = tvgId,
                        contentType = if (isVod) "MOVIE" else "LIVE"
                    )
                )
                total++

                if (batch.size >= batchSize) {
                    onBatch(batch.toList(), total)
                    batch.clear()
                }
            }
            reader.endArray()
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList(), total)
            batch.clear()
        }
        return total
    }

    private fun JsonReader.nextStringOrEmpty(): String {
        return when (peek()) {
            JsonToken.NULL -> {
                nextNull()
                ""
            }
            JsonToken.STRING -> nextString().trim()
            JsonToken.NUMBER -> nextString().trim()
            JsonToken.BOOLEAN -> nextBoolean().toString()
            else -> {
                skipValue()
                ""
            }
        }
    }
}
