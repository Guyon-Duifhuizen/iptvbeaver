package com.iptvbeaver.app.data

/**
 * Country/region quick filters for European IPTV playlists so users can easily
 * focus on NL, UK, DE, ES, and PT groups/channels and hide unrelated regions.
 */
enum class RegionTag(
    val code: String,
    val label: String,
    val displayName: String,
    val prefixes: List<String>,
    val keywords: List<String>
) {
    NL(
        code = "NL",
        label = "NL",
        displayName = "Netherlands",
        prefixes = listOf("NL"),
        keywords = listOf("NETHERLANDS", "NEDERLAND", "HOLLAND", "DUTCH")
    ),
    UK(
        code = "UK",
        label = "UK",
        displayName = "United Kingdom",
        prefixes = listOf("UK", "GB"),
        keywords = listOf("UNITED KINGDOM", "BRITISH")
    ),
    DE(
        code = "DE",
        label = "DE",
        displayName = "Germany",
        prefixes = listOf("DE"),
        keywords = listOf("GERMANY", "GERMAN", "DEUTSCH")
    ),
    ES(
        code = "ES",
        label = "ES",
        displayName = "Spain",
        prefixes = listOf("ES"),
        keywords = listOf("SPAIN", "SPANISH", "ESPANA", "ESPAÑA")
    ),
    PT(
        code = "PT",
        label = "PT",
        displayName = "Portugal",
        prefixes = listOf("PT"),
        keywords = listOf("PORTUGAL", "PORTUGUESE", "PORTUGUES", "PORTUGUÊS")
    );

    companion object {
        fun fromCode(code: String): RegionTag? =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }

        fun parseCodes(codes: Set<String>): Set<RegionTag> =
            codes.mapNotNull { fromCode(it) }.toSet()
    }
}

object RegionFilter {

    private val delimiters = setOf('|', ':', ' ', '-', '_', '/', ']', ')', '.', '•')

    /**
     * Checks if a group or channel label belongs to [region] without false positives
     * (e.g. ES will not match "SERIES"/"ESTONIA", DE will not match "VIDEO"/"DENMARK",
     * UK will not match "UKRAINE", PT will not match "EGYPT", NL will not match "ONLINE").
     */
    fun matchesText(text: String, region: RegionTag): Boolean {
        val raw = text.trim()
        if (raw.isEmpty()) return false
        val upper = raw.uppercase()

        // Strip leading decorative wrappers like "|NL|", "[DE]", "(UK)", "★ NL|"
        var start = 0
        while (start < upper.length && !upper[start].isLetterOrDigit()) {
            start++
        }
        val stripped = if (start < upper.length) upper.substring(start) else upper

        // 1) Prefix code match: e.g. "NL| SPORT", "DE: SKY", "UK - BBC", "[ES] MOVISTAR", "|PT| SPORT"
        for (prefix in region.prefixes) {
            if (stripped.startsWith(prefix)) {
                val nextIdx = prefix.length
                if (nextIdx == stripped.length || stripped[nextIdx] in delimiters) {
                    return true
                }
            }
            // Also support wrapped/embedded country tags like "EU| NL SPORT", "|NL|", "[NL]", "(NL)"
            if (upper.contains("|$prefix|") ||
                upper.contains("[$prefix]") ||
                upper.contains("($prefix)") ||
                upper.contains("| $prefix|") ||
                upper.contains("| $prefix ") ||
                upper.contains("| $prefix:") ||
                upper.contains("|$prefix:") ||
                upper.contains("|$prefix ")
            ) {
                return true
            }
        }

        // 2) Full country name word-boundary match (e.g. "NETHERLANDS HD", "GERMANY SPORTS")
        for (keyword in region.keywords) {
            if (containsWholeWord(upper, keyword)) {
                return true
            }
        }

        return false
    }

    fun matchesGroup(groupName: String, selectedRegions: Set<RegionTag>): Boolean {
        if (selectedRegions.isEmpty()) return true
        return selectedRegions.any { matchesText(groupName, it) }
    }

    fun matchesChannel(channelName: String, groupName: String, selectedRegions: Set<RegionTag>): Boolean {
        if (selectedRegions.isEmpty()) return true
        return selectedRegions.any { region ->
            matchesText(groupName, region) || matchesText(channelName, region)
        }
    }

    private fun containsWholeWord(haystack: String, needle: String): Boolean {
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val afterIdx = idx + needle.length
            val afterOk = afterIdx == haystack.length || !haystack[afterIdx].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            idx = haystack.indexOf(needle, idx + 1)
        }
        return false
    }
}
