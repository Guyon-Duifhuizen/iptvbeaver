package com.streamcast.iptv.parser

import com.streamcast.iptv.data.ChannelEntity
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Memory-efficient streaming M3U / M3U_PLUS parser.
 * Reads line-by-line so playlists with 100,000+ channels never cause OutOfMemoryError.
 */
object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")

    suspend fun parseStream(
        inputStream: InputStream,
        batchSize: Int = 2000,
        onBatch: suspend (List<ChannelEntity>, totalParsed: Int) -> Unit
    ): Int {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 64 * 1024)
        val batch = ArrayList<ChannelEntity>(batchSize)
        var total = 0

        var pendingName = ""
        var pendingGroup = "Uncategorized"
        var pendingLogo = ""
        var pendingTvgId = ""
        var hasPendingExtInf = false

        reader.use { br ->
            while (true) {
                val rawLine = br.readLine() ?: break
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                if (line.startsWith("#EXTINF", ignoreCase = true)) {
                    pendingGroup = "Uncategorized"
                    pendingLogo = ""
                    pendingTvgId = ""

                    val commaIndex = findMetadataComma(line)
                    val metaPart = if (commaIndex >= 0) line.substring(0, commaIndex) else line
                    pendingName = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
                        line.substring(commaIndex + 1).trim()
                    } else {
                        ""
                    }

                    for (match in attrRegex.findAll(metaPart)) {
                        val key = match.groupValues[1].lowercase()
                        val value = match.groupValues[2].trim()
                        when (key) {
                            "group-title" -> if (value.isNotEmpty()) pendingGroup = value
                            "tvg-logo" -> pendingLogo = value
                            "tvg-id" -> pendingTvgId = value
                            "tvg-name" -> if (pendingName.isEmpty() && value.isNotEmpty()) pendingName = value
                        }
                    }
                    hasPendingExtInf = true
                } else if (line.startsWith("#EXTGRP:", ignoreCase = true)) {
                    val grp = line.substringAfter(":").trim()
                    if (grp.isNotEmpty()) pendingGroup = grp
                } else if (!line.startsWith("#")) {
                    val url = line
                    val name = pendingName.ifEmpty {
                        url.substringAfterLast('/').substringBefore('?').ifEmpty { "Channel ${total + 1}" }
                    }
                    val contentType = detectContentType(url, pendingGroup)
                    batch.add(
                        ChannelEntity(
                            name = name,
                            groupName = pendingGroup,
                            logoUrl = pendingLogo,
                            streamUrl = url,
                            tvgId = pendingTvgId,
                            contentType = contentType
                        )
                    )
                    total++
                    hasPendingExtInf = false
                    pendingName = ""

                    if (batch.size >= batchSize) {
                        onBatch(batch.toList(), total)
                        batch.clear()
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList(), total)
            batch.clear()
        }

        return total
    }

    /**
     * Finds the comma separating #EXTINF attributes from the channel display name,
     * ignoring commas inside double-quoted attribute values.
     */
    private fun findMetadataComma(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }

    private fun detectContentType(url: String, groupName: String): String {
        val lowerUrl = url.lowercase()
        if (lowerUrl.contains("/series/")) return "SERIES"
        if (lowerUrl.contains("/movie/") ||
            lowerUrl.endsWith(".mp4") ||
            lowerUrl.endsWith(".mkv") ||
            lowerUrl.endsWith(".avi")
        ) {
            return "MOVIE"
        }
        if (lowerUrl.contains("/live/")) return "LIVE"

        val lowerGroup = groupName.lowercase()
        if (lowerGroup.contains("series") || lowerGroup.contains("serien")) return "SERIES"
        if (lowerGroup.contains("vod") || lowerGroup.contains("movie") || lowerGroup.contains("filme")) {
            // Note: 24/7 movie channels are still live streams if they don't have /movie/ or .mp4/.mkv
            if (!lowerGroup.contains("24/7")) return "MOVIE"
        }
        return "LIVE"
    }
}
