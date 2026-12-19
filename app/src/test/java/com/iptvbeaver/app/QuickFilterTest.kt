package com.iptvbeaver.app

import com.iptvbeaver.app.data.FootballLeague
import com.iptvbeaver.app.data.QuickFilter
import com.iptvbeaver.app.data.RegionTag
import com.iptvbeaver.app.ui.formatLeagueFilterLabel
import com.iptvbeaver.app.ui.formatRegionFilterLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickFilterTest {

    @Test
    fun test4kGroupAndChannelMatchingWithUnicodeSuperscripts() {
        // Positive 4K / UHD groups
        assertTrue(QuickFilter.is4kGroup("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertTrue(QuickFilter.is4kGroup("UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertTrue(QuickFilter.is4kGroup("NL| SPORT HD/4K"))
        assertTrue(QuickFilter.is4kGroup("4K MOVIES UHD"))
        assertFalse(QuickFilter.is4kGroup("NL| SPORT HD"))
        assertFalse(QuickFilter.is4kGroup("ES| LA LIGA HD"))

        // Positive 4K / UHD channels
        assertTrue(QuickFilter.is4kChannel("4K: ELEVEN SPORTS ᴾᴸ ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertTrue(QuickFilter.is4kChannel("4K: V SPORT+ ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertTrue(QuickFilter.is4kChannel("NL: ESPN UHD", "NL| SPORT HD/4K"))
        assertTrue(QuickFilter.is4kChannel("VIP: TNT SPORTS ULTIMATE ⁴ᵏ", "UK| TNT SPORT RAW VIP"))

        // Reject dividers & low-res channels inside HD/4K groups
        assertFalse(QuickFilter.is4kChannel("##### 4K ᵁᴴᴰ ³⁸⁴⁰ᴾ #####", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertFalse(QuickFilter.is4kChannel("DE: SKY SPORT BUNDESLIGA 1 HD (720P)", "DE| BUNDESLIGA HD/4K"))
        assertFalse(QuickFilter.is4kChannel("NL: ESPN 1 HD", "NL| SPORT HD/4K"))
    }

    @Test
    fun testAllFourLeaguesMatchGroupsAndChannelsAccurately() {
        // Premier League
        assertTrue(QuickFilter.matchesGroupForLeague("UK| EPL PREMIER LEAGUE PPV", FootballLeague.PREMIER_LEAGUE))
        assertTrue(QuickFilter.matchesGroupForLeague("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.PREMIER_LEAGUE))
        assertTrue(QuickFilter.matchesChannelForLeague("NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.PREMIER_LEAGUE))
        assertTrue(QuickFilter.matchesChannelForLeague("4K: V SPORT+ ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.PREMIER_LEAGUE))
        assertFalse(QuickFilter.matchesChannelForLeague("UK: SKY SPORTS F1 UHD", "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.PREMIER_LEAGUE))

        // Bundesliga
        assertTrue(QuickFilter.matchesGroupForLeague("DE| BUNDESLIGA HD/4K", FootballLeague.BUNDESLIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ", "DE| BUNDESLIGA HD/4K", FootballLeague.BUNDESLIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("DE: DAZN 1 ᴿᴬᵂ", "DE| DAZN EXCLUSIVE ᴴᴰ/ᴿᴬᵂ", FootballLeague.BUNDESLIGA))
        assertFalse(QuickFilter.matchesChannelForLeague("DE: SKY SPORT TENNIS HD", "DE| SPORT HD/4K", FootballLeague.BUNDESLIGA))

        // Eredivisie
        assertTrue(QuickFilter.matchesGroupForLeague("NL| SPORT HD/4K", FootballLeague.EREDIVISIE))
        assertTrue(QuickFilter.matchesChannelForLeague("4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.EREDIVISIE))
        assertTrue(QuickFilter.matchesChannelForLeague("NL: ZIGGO SPORT VOETBAL", "NL| SPORT HD/4K", FootballLeague.EREDIVISIE))
        assertFalse(QuickFilter.matchesChannelForLeague("NL: ZIGGO SPORT RACING", "NL| SPORT HD/4K", FootballLeague.EREDIVISIE))

        // La Liga
        assertTrue(QuickFilter.matchesGroupForLeague("ES| LA LIGA HD", FootballLeague.LA_LIGA))
        assertTrue(QuickFilter.matchesGroupForLeague("ES| DEPORTES HD", FootballLeague.LA_LIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("ES: MOVISTAR LALIGA UHD", "ES| DEPORTES HD", FootballLeague.LA_LIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("ES: DAZN LALIGA HD", "ES| DAZN", FootballLeague.LA_LIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("4K: ELEVEN SPORTS ᴾᴸ ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", FootballLeague.LA_LIGA))
        assertTrue(QuickFilter.matchesChannelForLeague("NL: ZIGGO SPORT VOETBAL", "NL| SPORT HD/4K", FootballLeague.LA_LIGA))
        assertFalse(QuickFilter.matchesChannelForLeague("ES: MOVISTAR GOLF HD", "ES| DEPORTES HD", FootballLeague.LA_LIGA))

        // Combined 4K + La Liga filter rejects non-4K La Liga and keeps 4K La Liga
        assertTrue(
            QuickFilter.matchesChannel(
                channelName = "ES: MOVISTAR LALIGA ᵁᴴᴰ",
                groupName = "ES| DEPORTES HD",
                only4k = true,
                selectedLeagues = setOf(FootballLeague.LA_LIGA)
            )
        )
        assertFalse(
            QuickFilter.matchesChannel(
                channelName = "ES: MOVISTAR LALIGA HD",
                groupName = "ES| DEPORTES HD",
                only4k = true,
                selectedLeagues = setOf(FootballLeague.LA_LIGA)
            )
        )
    }

    @Test
    fun testDropdownFilterPillLabelFormatting() {
        assertEquals("League", formatLeagueFilterLabel(emptySet()))
        assertEquals("Eredivisie", formatLeagueFilterLabel(setOf(FootballLeague.EREDIVISIE)))
        assertEquals(
            "Leagues (2)",
            formatLeagueFilterLabel(setOf(FootballLeague.LA_LIGA, FootballLeague.PREMIER_LEAGUE))
        )

        assertEquals("Region", formatRegionFilterLabel(emptySet()))
        assertEquals("NL", formatRegionFilterLabel(setOf(RegionTag.NL)))
        // Canonical RegionTag.entries order regardless of set insertion order
        assertEquals("NL, UK", formatRegionFilterLabel(setOf(RegionTag.UK, RegionTag.NL)))
        assertEquals(
            "NL, UK +2",
            formatRegionFilterLabel(setOf(RegionTag.PT, RegionTag.DE, RegionTag.UK, RegionTag.NL))
        )
    }
}
