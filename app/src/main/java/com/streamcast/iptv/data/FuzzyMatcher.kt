package com.streamcast.iptv.data

import java.text.Normalizer

/**
 * Fast, typo-tolerant fuzzy finder for IPTV groups and channels.
 *
 * Supports:
 * - Multi-word queries in any order (e.g. "sky bundes" -> "DE: SKY SPORT BUNDESLIGA UHD")
 * - Unicode superscript/small-cap & accent folding (e.g. "espn uhd" -> "4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ", "espana" -> "ESPAÑA")
 * - Punctuation-agnostic matching (e.g. "nl sport" -> "NL| SPORT HD/4K")
 * - Typo tolerance via Damerau-Levenshtein edit distance (e.g. "bundsliga" -> "BUNDESLIGA")
 * - Compact ordered subsequence matching (fzf-style, e.g. "skysp" -> "SKY SPORT")
 */
object FuzzyMatcher {

    /**
     * Normalizes text for fuzzy search: folds IPTV Unicode superscripts/small-caps,
     * strips diacritics/accents, uppercases ASCII, and replaces separators with spaces.
     */
    fun normalizeForSearch(raw: String): String {
        if (raw.isEmpty()) return ""
        val folded = FootballCurator.normalize(raw)
        val decomposed = Normalizer.normalize(folded, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        var lastWasSpace = true
        for (ch in decomposed) {
            val type = Character.getType(ch)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()
            ) {
                continue
            }
            if (ch.isLetterOrDigit()) {
                sb.append(ch.uppercaseChar())
                lastWasSpace = false
            } else {
                if (!lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            }
        }
        val len = sb.length
        if (len > 0 && sb[len - 1] == ' ') {
            sb.setLength(len - 1)
        }
        return sb.toString()
    }

    /**
     * Produces short SQLite `LIKE` search anchors for pre-filtering large channel tables
     * before applying exact Kotlin fuzzy scoring.
     */
    fun buildSqlAnchors(query: String): List<String> {
        val norm = normalizeForSearch(query)
        if (norm.isEmpty()) return emptyList()
        val tokens = norm.split(' ').filter { it.isNotEmpty() }
        val anchors = LinkedHashSet<String>()

        for (token in tokens) {
            if (token.length <= 3) {
                anchors.add(token)
            } else {
                // Take a 3-char prefix anchor so minor typos later in the word still match SQLite
                anchors.add(token.substring(0, 3))
            }
            if (anchors.size >= 4) break
        }
        return anchors.toList()
    }

    /**
     * Produces broader fallback anchors (round-robin across tokens, plus 2-3 char slices)
     * so typos in the first letters (e.g. "esnp" -> "ESPN"), subsequences, or Unicode-styled
     * second words (e.g. "espn uhd" vs "ESPN ᵁᴴᴰ") still retrieve candidates from SQLite.
     */
    fun buildFallbackSqlAnchors(query: String): List<String> {
        val norm = normalizeForSearch(query)
        if (norm.isEmpty()) return emptyList()
        val tokens = norm.split(' ').filter { it.isNotEmpty() }
        val anchors = LinkedHashSet<String>()

        // Pass 1: one primary prefix anchor per token so multi-word queries never drop later tokens
        for (token in tokens) {
            val anchor = when {
                token.length <= 3 -> token
                token.length == 4 -> token.substring(0, 2)
                else -> token.substring(0, 3)
            }
            anchors.add(anchor)
            if (anchors.size >= 4) return anchors.toList()
        }

        // Pass 2: suffix/middle slices so leading-letter typos still match in SQLite
        for (token in tokens) {
            if (token.length >= 4) {
                val tailLen = if (token.length == 4) 2 else 3
                anchors.add(token.substring(token.length - tailLen))
                if (anchors.size >= 4) return anchors.toList()
            }
            if (token.length >= 6) {
                val mid = token.length / 2 - 1
                anchors.add(token.substring(mid, mid + 3))
                if (anchors.size >= 4) return anchors.toList()
            }
        }
        return anchors.take(4)
    }

    /**
     * Returns a positive relevance score if [candidate] fuzzy-matches [query], or `null` if it does not.
     * Higher scores indicate better matches.
     */
    fun score(query: String, candidate: String): Int? {
        val normQuery = normalizeForSearch(query)
        if (normQuery.isEmpty()) return 1
        val normCandidate = normalizeForSearch(candidate)
        if (normCandidate.isEmpty()) return null

        val queryTokens = normQuery.split(' ').filter { it.isNotEmpty() }
        if (queryTokens.isEmpty()) return 1
        val candidateWords = normCandidate.split(' ').filter { it.isNotEmpty() }

        var totalScore = 0

        // Big bonus for exact contiguous match of the full normalized query
        val fullIdx = normCandidate.indexOf(normQuery)
        if (fullIdx >= 0) {
            totalScore += if (fullIdx == 0) 200 else 140
        }

        // Compact joined forms (helps "bbc1" match "BBC 1" and "sky sport" match "SKYSPORT")
        val compactCandidate = normCandidate.replace(" ", "")

        for (token in queryTokens) {
            val tokenScore = scoreToken(token, normCandidate, compactCandidate, candidateWords)
                ?: return null
            totalScore += tokenScore
        }

        // Slight preference for shorter, cleaner titles when relevance ties
        totalScore -= (normCandidate.length / 10).coerceAtMost(20)
        return totalScore.coerceAtLeast(1)
    }

    /**
     * Scores a channel against both its name (weighted higher) and combined name + groupName
     * so queries like "nl espn" or "de bundesliga" work seamlessly.
     */
    fun scoreChannel(query: String, channelName: String, groupName: String): Int? {
        val nameScore = score(query, channelName)
        if (nameScore != null) {
            return nameScore + 40
        }
        return score(query, "$channelName $groupName")
    }

    private fun scoreToken(
        token: String,
        normCandidate: String,
        compactCandidate: String,
        candidateWords: List<String>
    ): Int? {
        // 1. Exact whole-word match
        if (candidateWords.any { it == token }) return 100

        // 2. Word prefix match (e.g. "BUND" -> "BUNDESLIGA")
        if (candidateWords.any { it.startsWith(token) }) return 80

        // 3. Direct substring match inside normalized text or space-stripped text
        if (normCandidate.contains(token)) return 65
        if (token.length >= 3 && compactCandidate.contains(token)) return 55

        // 4. Typo tolerance (Damerau-Levenshtein) against individual candidate words
        if (token.length >= 4) {
            val maxEdits = if (token.length >= 7) 2 else 1
            var bestDist = Int.MAX_VALUE
            for (word in candidateWords) {
                if (kotlin.math.abs(word.length - token.length) <= maxEdits) {
                    val d = damerauLevenshtein(token, word, maxEdits)
                    if (d < bestDist) bestDist = d
                } else if (word.length > token.length) {
                    // Check prefixes of length (token.length - 1 .. token.length + 1)
                    // so extra/missing letters in a prefix (e.g. "bundess" vs "bundesliga") match cleanly.
                    val minLen = (token.length - 1).coerceAtLeast(3)
                    val maxLen = (token.length + 1).coerceAtMost(word.length)
                    for (prefixLen in minLen..maxLen) {
                        val d = damerauLevenshtein(token, word.substring(0, prefixLen), maxEdits)
                        if (d < bestDist) bestDist = d
                        if (bestDist == 1) break
                    }
                }
                if (bestDist == 1) break
            }
            if (bestDist <= maxEdits) {
                return 45 - bestDist * 10
            }
        }

        // 5. Compact ordered subsequence match (fzf-style, e.g. "sksp" -> "SKYSPORT")
        if (token.length >= 3) {
            val subScore = subsequenceScore(token, compactCandidate)
            if (subScore != null) return subScore
        }

        return null
    }

    /**
     * Checks if all characters of [needle] appear in order in [haystack] within a compact span
     * so abbreviated queries match while random scattered letters are rejected.
     */
    private fun subsequenceScore(needle: String, haystack: String): Int? {
        if (needle.length > haystack.length) return null
        val maxSpan = needle.length * 2 + 2
        var bestSpan = Int.MAX_VALUE

        var startIdx = haystack.indexOf(needle[0])
        while (startIdx >= 0) {
            var hi = startIdx + 1
            var ni = 1
            while (ni < needle.length && hi < haystack.length) {
                if (haystack[hi] == needle[ni]) {
                    ni++
                }
                hi++
                if (hi - startIdx > maxSpan) break
            }
            if (ni == needle.length) {
                val span = hi - startIdx
                if (span < bestSpan) bestSpan = span
            }
            startIdx = haystack.indexOf(needle[0], startIdx + 1)
        }

        return if (bestSpan <= maxSpan) {
            (30 - (bestSpan - needle.length)).coerceAtLeast(10)
        } else {
            null
        }
    }

    /**
     * Bounded Damerau-Levenshtein distance (handles insertions, deletions, substitutions,
     * and adjacent character transpositions like "esnp" -> "espn").
     */
    private fun damerauLevenshtein(a: String, b: String, maxDistance: Int): Int {
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > maxDistance) return maxDistance + 1
        if (m == 0) return n
        if (n == 0) return m

        val d = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) d[i][0] = i
        for (j in 0..n) d[0][j] = j

        for (i in 1..m) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(
                    d[i - 1][j] + 1,
                    d[i][j - 1] + 1,
                    d[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > maxDistance) return maxDistance + 1
        }
        return d[m][n]
    }
}
