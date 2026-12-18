package com.streamcast.iptv

import com.streamcast.iptv.data.FuzzyMatcher
import com.streamcast.iptv.data.RegionFilter
import com.streamcast.iptv.data.RegionTag
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionAndFuzzySearchTest {

    @Test
    fun testRegionMatchingPrecisionWithoutFalsePositives() {
        // Positive matches across all 5 quick-filter countries
        assertTrue(RegionFilter.matchesGroup("NL| SPORT HD/4K", setOf(RegionTag.NL)))
        assertTrue(RegionFilter.matchesGroup("|NL| NETHERLANDS LIVE", setOf(RegionTag.NL)))
        assertTrue(RegionFilter.matchesGroup("NETHERLANDS MOVIES", setOf(RegionTag.NL)))
        assertTrue(RegionFilter.matchesGroup("UK| NOW TV SPORT", setOf(RegionTag.UK)))
        assertTrue(RegionFilter.matchesGroup("GB: BBC ONE HD", setOf(RegionTag.UK)))
        assertTrue(RegionFilter.matchesGroup("DE| BUNDESLIGA HD/4K", setOf(RegionTag.DE)))
        assertTrue(RegionFilter.matchesGroup("[DE] GERMANY SPORT", setOf(RegionTag.DE)))
        assertTrue(RegionFilter.matchesGroup("ES| LA LIGA HD", setOf(RegionTag.ES)))
        assertTrue(RegionFilter.matchesGroup("ESPAÑA CINE", setOf(RegionTag.ES)))
        assertTrue(RegionFilter.matchesGroup("PT| SPORT TV", setOf(RegionTag.PT)))
        assertTrue(RegionFilter.matchesGroup("PORTUGAL HD", setOf(RegionTag.PT)))

        // False-positive rejections
        assertFalse(RegionFilter.matchesGroup("US| MOVIES & SERIES", setOf(RegionTag.ES)))
        assertFalse(RegionFilter.matchesGroup("ESTONIA LIVE", setOf(RegionTag.ES)))
        assertFalse(RegionFilter.matchesGroup("ONLINE CINEMA", setOf(RegionTag.NL)))
        assertFalse(RegionFilter.matchesGroup("UKRAINE TV", setOf(RegionTag.UK)))
        assertFalse(RegionFilter.matchesGroup("DENMARK SPORT", setOf(RegionTag.DE)))
        assertFalse(RegionFilter.matchesGroup("SWEDEN ULTRA RAW", setOf(RegionTag.DE)))
        assertFalse(RegionFilter.matchesGroup("EGYPT LIVE", setOf(RegionTag.PT)))
        assertFalse(RegionFilter.matchesGroup("TR| SPOR", setOf(RegionTag.NL, RegionTag.UK, RegionTag.DE, RegionTag.ES, RegionTag.PT)))

        // Channel inside 4K hub matches by channel name prefix
        assertTrue(
            RegionFilter.matchesChannel(
                channelName = "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ",
                groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ",
                selectedRegions = setOf(RegionTag.DE)
            )
        )
        assertFalse(
            RegionFilter.matchesChannel(
                channelName = "NO: V SPORT ULTRA",
                groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ",
                selectedRegions = setOf(RegionTag.NL, RegionTag.DE)
            )
        )
    }

    @Test
    fun testFuzzyMatcherRankingTyposUnicodeAndMultiWord() {
        // Multi-word non-contiguous matching
        val skyBundes = FuzzyMatcher.score("sky bundes", "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ")
        assertNotNull(skyBundes)

        // Unicode superscript & accent folding
        assertNotNull(FuzzyMatcher.score("espn uhd", "4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertNotNull(FuzzyMatcher.score("espana", "ES| ESPAÑA DEPORTES"))

        // Punctuation-agnostic matching
        assertNotNull(FuzzyMatcher.score("nl sport", "NL| SPORT HD/4K"))

        // Typo tolerance (deletion, transposition, substitution, extra-char prefix)
        assertNotNull(FuzzyMatcher.score("bundsliga", "DE: SKY SPORT BUNDESLIGA"))
        assertNotNull(FuzzyMatcher.score("bundess", "DE: SKY SPORT BUNDESLIGA"))
        assertNotNull(FuzzyMatcher.score("esnp", "NL: ESPN 1 HD"))
        assertNotNull(FuzzyMatcher.score("zigoo", "NL: ZIGGO SPORT"))

        // 4-char typo fallback SQL anchor retrieves ESPN in SQLite ("esnp" -> includes "ES")
        assertTrue(FuzzyMatcher.buildFallbackSqlAnchors("esnp").contains("ES"))

        // Punctuation-only query normalizes to empty so Search never dumps all groups
        assertTrue(FuzzyMatcher.normalizeForSearch("-- ||").isEmpty())

        // Compact subsequence
        assertNotNull(FuzzyMatcher.score("skysp", "UK: SKY SPORT MAIN EVENT"))

        // Unrelated text does not match
        assertNull(FuzzyMatcher.score("bundesliga", "AR| BEIN MOVIES ACTION"))

        // Exact match ranks above fuzzy typo match
        val exact = FuzzyMatcher.score("bundesliga", "DE: SKY SPORT BUNDESLIGA")!!
        val typo = FuzzyMatcher.score("bundsliga", "DE: SKY SPORT BUNDESLIGA")!!
        assertTrue("Exact match ($exact) should outrank typo match ($typo)", exact > typo)
    }
}
