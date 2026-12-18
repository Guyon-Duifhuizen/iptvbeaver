package com.streamcast.iptv

import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.FootballCurator
import com.streamcast.iptv.data.FootballLeague
import com.streamcast.iptv.data.GroupSummary
import com.streamcast.iptv.data.QualityBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FootballCuratorTest {

    @Test
    fun testUnicodeNormalizationAndBadges() {
        assertEquals("4K| UHD 3840P", FootballCurator.normalize("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertEquals("UK| SPORT RAW VIP DOLBY AUDIO", FootballCurator.normalize("UK| SPORT ᴿᴬᵂ ⱽᴵᴾ ᴰᴼᴸᴮʸ ᴬᵁᴰᴵᴼ"))
        assertEquals("NL| VIAPLAY PPV SUPER", FootballCurator.normalize("NL| VIAPLAY PPV ˢᵘᵖᵉʳ"))
        assertEquals("CH: BLUE SPORT 1 DE UHD", FootballCurator.normalize("CH: BLUE SPORT 1 ᴅᴇ ᴜʜᴅ"))

        assertEquals(QualityBadge.UHD_3840P, FootballCurator.detectChannelBadge("NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ"))
        assertEquals(QualityBadge.UHD_3840P, FootballCurator.detectChannelBadge("NL: ESPN UHD"))
        assertEquals(QualityBadge.UHD_3840P, FootballCurator.detectChannelBadge("VIP: TNT SPORTS ULTIMATE ⁴ᵏ & ³⁸⁴⁰ᴾ"))
        assertNull(FootballCurator.detectChannelBadge("SKYGO: SKY SPORT BUNDESLIGA 10 4K"))
        assertEquals(QualityBadge.RAW, FootballCurator.detectChannelBadge("DE: SKY SPORT BUNDESLIGA 1 HD (SAT)"))
        assertEquals(QualityBadge.RAW, FootballCurator.detectChannelBadge("NL: ESPN 1 ULTRA ᴿᴬᵂ"))
        assertEquals(QualityBadge.HEVC, FootballCurator.detectChannelBadge("DE: Sky Sport Bundesliga HEVC"))
        assertEquals(QualityBadge.LOW_RES, FootballCurator.detectChannelBadge("DE: SKY SPORT BUNDESLIGA 1 HD (720P)"))
        assertEquals(QualityBadge.LOW_RES, FootballCurator.detectChannelBadge("DE: SKY SPORT BUNDESLIGA 1 (MOBIL)"))

        assertTrue(FootballCurator.isStaleGroup("NL| VIAPLAY PPV ˢᵘᵖᵉʳ"))
        assertTrue(FootballCurator.isStaleGroup("DK| VIAPLAY PPV ⱽᴵᴾ"))
        assertFalse(FootballCurator.isStaleGroup("NL| VIAPLAY PPV"))
        assertFalse(FootballCurator.isStaleGroup("NL| VIAPLAY PPV ⱽᴵᴾ"))
    }

    @Test
    fun testGroupAndChannelCurationAcrossAllThreeLeagues() {
        val groups = listOf(
            GroupSummary("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", 45, false),
            GroupSummary("4K| RELAX ᵁᴴᴰ ³⁸⁴⁰ᴾ ☼", 27, false),
            GroupSummary("UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", 6, false),
            GroupSummary("UK| HUB PREMIER PPV", 13, false),
            GroupSummary("DE| BUNDESLIGA HD/4K", 35, false),
            GroupSummary("DE| SPORT HD/4K", 94, false),
            GroupSummary("DE| DAZN EXCLUSIVE ᴴᴰ/ᴿᴬᵂ", 34, false),
            GroupSummary("DE| GENERAL HD/4K", 129, false),
            GroupSummary("NL| SPORT HD/4K", 33, false),
            GroupSummary("NL| TELE2 SPORT ᴿᴬᵂ ᴳᴼᴸᴰ", 14, false),
            GroupSummary("NL| VIAPLAY PPV", 53, false),
            GroupSummary("NL| VIAPLAY PPV ˢᵘᵖᵉʳ", 100, false),
            GroupSummary("NO| NORWAY ᵁᴸᵀᴿᴬ ᴿᴬᵂ ᴰᴼᴸᴮʸ ᴬᵁᴰᴵᴼ", 31, false)
        )

        val curatedGroups = FootballCurator.curateGroups(groups)
        val curatedNames = curatedGroups.map { it.group.name }
        assertEquals("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", curatedNames.first())
        assertTrue("UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ" in curatedNames)
        assertTrue("UK| HUB PREMIER PPV" in curatedNames)
        assertTrue("DE| BUNDESLIGA HD/4K" in curatedNames)
        assertTrue("NL| SPORT HD/4K" in curatedNames)
        assertTrue("NL| VIAPLAY PPV" in curatedNames)
        assertFalse("4K| RELAX ᵁᴴᴰ ³⁸⁴⁰ᴾ ☼" in curatedNames)
        assertFalse("NL| VIAPLAY PPV ˢᵘᵖᵉʳ" in curatedNames)
        assertFalse("DE| GENERAL HD/4K" in curatedNames)

        // DE| GENERAL HD/4K should still be included as a channel source for Sat.1 UHD / RTL UHD
        val sources = FootballCurator.channelSourceGroupNames(groups, curatedGroups)
        assertTrue("DE| GENERAL HD/4K" in sources)

        fun ch(name: String, group: String, id: Long) = ChannelItem(
            id = id, name = name, groupName = group, logoUrl = "",
            streamUrl = "http://x/$id.ts", tvgId = "", contentType = "LIVE", isStarred = false
        )

        val channels = listOf(
            ch("##### 4K ᵁᴴᴰ ³⁸⁴⁰ᴾ #####", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", 1),
            ch("NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", 2),
            ch("4K: NOW SPORTS PREMIER LEAGUE ᵁᴴᴰ ³⁸⁴⁰ᴾ ᴺᴹ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", 3),
            ch("HUB PREMIER 2 ᵁᴴᴰ ³⁸⁴⁰ᴾ", "UK| HUB PREMIER PPV", 4),
            ch("DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ", "DE| BUNDESLIGA HD/4K", 5),
            ch("DE: SKY SPORT BUNDESLIGA 1 HD (720P)", "DE| BUNDESLIGA HD/4K", 6),
            ch("DE: SKY SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", "DE| SPORT HD/4K", 7),
            ch("DE: DAZN 1 ᴿᴬᵂ", "DE| DAZN EXCLUSIVE ᴴᴰ/ᴿᴬᵂ", 8),
            ch("DE: PROSIEBENSAT.1 UHD", "DE| GENERAL HD/4K", 9),
            ch("4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ", "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", 10),
            ch("NL: ESPN UHD", "NL| SPORT HD/4K", 11),
            ch("NL: ESPN 1 ULTRA ᴿᴬᵂ", "NL| SPORT HD/4K", 12),
            ch("NO: V SPORT ᵁᴸᵀᴿᴬ ᵁᴴᴰ *MULTI-AUDIO*", "NO| NORWAY ᵁᴸᵀᴿᴬ ᴿᴬᵂ ᴰᴼᴸᴮʸ ᴬᵁᴰᴵᴼ", 13)
        )

        val curatedChannels = FootballCurator.curateChannels(channels)
        // Divider (#1) and 720p (#6) must be filtered out -> 11 channels remain
        assertEquals(11, curatedChannels.size)
        assertEquals("NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", curatedChannels.first().channel.name)

        // Check league filtering
        val snap = com.streamcast.iptv.data.FootballPicksSnapshot(curatedChannels, curatedGroups)
        val pl = FootballCurator.filterByLeague(snap, FootballLeague.PREMIER_LEAGUE)
        val bl = FootballCurator.filterByLeague(snap, FootballLeague.BUNDESLIGA)
        val ed = FootballCurator.filterByLeague(snap, FootballLeague.EREDIVISIE)

        assertTrue(pl.channels.any { it.channel.name.contains("NOW SPORTS PREMIER LEAGUE") })
        assertTrue(pl.channels.any { it.channel.name.contains("V SPORT") })
        assertTrue(bl.channels.any { it.channel.name.contains("SKY SPORT BUNDESLIGA") })
        assertTrue(bl.channels.any { it.channel.name.contains("DAZN 1") })
        assertTrue(bl.channels.any { it.channel.name.contains("PROSIEBENSAT.1") })
        assertTrue(bl.channels.any { it.channel.name.contains("V SPORT") })
        assertEquals(3, ed.channels.size)
        assertTrue(ed.channels.any { it.channel.name == "4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ" })
        assertTrue(ed.channels.any { it.channel.name == "NL: ESPN UHD" })
        assertTrue(ed.channels.any { it.channel.name == "NL: ESPN 1 ULTRA ᴿᴬᵂ" })
    }
}
