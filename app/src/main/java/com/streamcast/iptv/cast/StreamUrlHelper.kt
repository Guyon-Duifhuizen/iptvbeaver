package com.streamcast.iptv.cast

object StreamUrlHelper {

    data class CastStreamTarget(
        val url: String,
        val mimeType: String,
        val isLive: Boolean
    )

    /**
     * Converts MPEG-TS (.ts) IPTV links to HLS (.m3u8) when preferHls is enabled,
     * since Chromecast's Default Media Receiver plays HLS much more reliably than raw MPEG-TS.
     */
    fun prepareForCast(
        originalUrl: String,
        contentType: String,
        preferHls: Boolean
    ): CastStreamTarget {
        val trimmed = originalUrl.trim()
        val lower = trimmed.lowercase()
        val isLive = contentType == "LIVE"

        if (lower.endsWith(".mp4") || lower.contains(".mp4?")) {
            return CastStreamTarget(trimmed, "video/mp4", isLive = false)
        }
        if (lower.endsWith(".mkv") || lower.contains(".mkv?")) {
            return CastStreamTarget(trimmed, "video/x-matroska", isLive = false)
        }
        if (lower.endsWith(".m3u8") || lower.contains(".m3u8?")) {
            return CastStreamTarget(trimmed, "application/x-mpegurl", isLive = isLive)
        }

        if (preferHls) {
            val hlsUrl = when {
                lower.endsWith(".ts") -> trimmed.dropLast(3) + ".m3u8"
                lower.contains(".ts?") -> trimmed.replace(".ts?", ".m3u8?", ignoreCase = true)
                lower.contains("output=ts") -> trimmed.replace("output=ts", "output=m3u8", ignoreCase = true)
                else -> trimmed
            }
            if (hlsUrl != trimmed) {
                return CastStreamTarget(hlsUrl, "application/x-mpegurl", isLive = isLive)
            }
        }

        val mime = when {
            lower.endsWith(".ts") || lower.contains(".ts?") -> "video/mp2t"
            else -> "application/x-mpegurl"
        }
        return CastStreamTarget(trimmed, mime, isLive = isLive)
    }

    /**
     * Toggles a stream URL between .ts and .m3u8 if the user wants to switch format manually.
     */
    fun toggleTsHls(url: String): String {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        return when {
            lower.endsWith(".ts") -> trimmed.dropLast(3) + ".m3u8"
            lower.endsWith(".m3u8") -> trimmed.dropLast(5) + ".ts"
            lower.contains(".ts?") -> trimmed.replace(".ts?", ".m3u8?", ignoreCase = true)
            lower.contains(".m3u8?") -> trimmed.replace(".m3u8?", ".ts?", ignoreCase = true)
            lower.contains("output=ts") -> trimmed.replace("output=ts", "output=m3u8", ignoreCase = true)
            lower.contains("output=m3u8") -> trimmed.replace("output=m3u8", "output=ts", ignoreCase = true)
            else -> trimmed
        }
    }
}
