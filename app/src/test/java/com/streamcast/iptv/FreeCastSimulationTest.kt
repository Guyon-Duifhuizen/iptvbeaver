package com.streamcast.iptv

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.streamcast.iptv.cast.LocalCastProxy
import com.streamcast.iptv.cast.StreamUrlHelper
import com.streamcast.iptv.data.AppDatabase
import com.streamcast.iptv.data.ChannelEntity
import com.streamcast.iptv.data.IptvRepository
import com.streamcast.iptv.data.PlaylistPreferences
import com.streamcast.iptv.parser.XtreamCredentials
import com.streamcast.iptv.parser.XtreamParser
import com.streamcast.iptv.player.PlayerManager
import com.streamcast.iptv.ui.MainTab
import com.streamcast.iptv.ui.MainViewModel
import com.streamcast.iptv.ui.ScrollPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FreeCastSimulationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: IptvRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = IptvRepository(db.iptvDao(), PlaylistPreferences(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun testStarGroupStaysInPlaceAndPersistsAcrossRefresh() = runBlocking {
        val sampleChannels = listOf(
            ChannelEntity(name = "4K Sport", groupName = "4K| UHD", logoUrl = "", streamUrl = "http://x/1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Joyn 1", groupName = "DE| JOYN", logoUrl = "", streamUrl = "http://x/2.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Prime 1", groupName = "DE| PRIME", logoUrl = "", streamUrl = "http://x/3.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Prime 2", groupName = "DE| PRIME", logoUrl = "", streamUrl = "http://x/4.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "RTL 1", groupName = "DE| RTL+", logoUrl = "", streamUrl = "http://x/5.ts", tvgId = "", contentType = "LIVE")
        )
        db.iptvDao().insertChannels(sampleChannels)

        val before = repo.observeGroups("ALL", onlyStarred = false, query = "").first()
        assertEquals(listOf("4K| UHD", "DE| JOYN", "DE| PRIME", "DE| RTL+"), before.map { it.name })
        assertFalse(before[2].isStarred)

        // Tap star on DE| PRIME (index 2)
        repo.toggleStarGroup("DE| PRIME")

        val afterStar = repo.observeGroups("ALL", onlyStarred = false, query = "").first()
        // CRITICAL: Must NOT jump or disappear from index 2!
        assertEquals(listOf("4K| UHD", "DE| JOYN", "DE| PRIME", "DE| RTL+"), afterStar.map { it.name })
        assertTrue("DE| PRIME star should be filled", afterStar[2].isStarred)
        assertFalse(afterStar[0].isStarred)

        // Must appear in Starred filter
        val starredOnly = repo.observeGroups("ALL", onlyStarred = true, query = "").first()
        assertEquals(1, starredOnly.size)
        assertEquals("DE| PRIME", starredOnly[0].name)
        assertTrue(starredOnly[0].isStarred)

        // Simulate full playlist refresh: clear channels and re-insert
        db.iptvDao().clearChannels()
        db.iptvDao().insertChannels(sampleChannels)

        val afterRefresh = repo.observeGroups("ALL", onlyStarred = false, query = "").first()
        assertTrue("Starred group must persist after playlist refresh", afterRefresh[2].isStarred)

        // Unstar and verify it stays in place with empty star
        repo.toggleStarGroup("DE| PRIME")
        val afterUnstar = repo.observeGroups("ALL", onlyStarred = false, query = "").first()
        assertEquals(listOf("4K| UHD", "DE| JOYN", "DE| PRIME", "DE| RTL+"), afterUnstar.map { it.name })
        assertFalse(afterUnstar[2].isStarred)
    }

    @Test
    fun testStarChannelStaysInPlaceAndPersistsAcrossRefresh() = runBlocking {
        val sampleChannels = listOf(
            ChannelEntity(name = "Ch 1", groupName = "DE| PRIME", logoUrl = "", streamUrl = "http://x/10.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Ch 2", groupName = "DE| PRIME", logoUrl = "", streamUrl = "http://x/11.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Ch 3", groupName = "DE| PRIME", logoUrl = "", streamUrl = "http://x/12.ts", tvgId = "", contentType = "LIVE")
        )
        db.iptvDao().insertChannels(sampleChannels)

        val before = repo.observeChannelsInGroup("DE| PRIME", "").first()
        assertEquals(listOf("Ch 1", "Ch 2", "Ch 3"), before.map { it.name })
        assertFalse(before[2].isStarred)

        // Star Ch 3 (index 2)
        repo.toggleStarChannel(before[2])

        val afterStar = repo.observeChannelsInGroup("DE| PRIME", "").first()
        // Must remain at index 2 with filled star
        assertEquals(listOf("Ch 1", "Ch 2", "Ch 3"), afterStar.map { it.name })
        assertTrue("Ch 3 star should be filled", afterStar[2].isStarred)

        // Verify Starred Channels tab
        val starredList = repo.observeStarredChannels("").first()
        assertEquals(1, starredList.size)
        assertEquals("Ch 3", starredList[0].name)

        // Simulate playlist refresh
        db.iptvDao().clearChannels()
        db.iptvDao().insertChannels(sampleChannels)

        val afterRefresh = repo.observeChannelsInGroup("DE| PRIME", "").first()
        assertTrue("Starred channel must persist after refresh", afterRefresh[2].isStarred)
    }

    @Test
    fun testXtreamCredentialsAndStreamingParser() = runBlocking {
        val creds = XtreamCredentials.fromUrl(
            "http://example-iptv.xyz/get.php?username=user123&password=pass456&type=m3u_plus&output=ts"
        )
        assertNotNull(creds)
        assertEquals("http://example-iptv.xyz", creds!!.baseUrl)
        assertEquals("http://example-iptv.xyz/player_api.php?username=user123&password=pass456&action=get_live_streams", creds.apiUrl("get_live_streams"))
        assertEquals("http://example-iptv.xyz/live/user123/pass456/483974.ts", creds.liveStreamUrl("483974"))
        assertEquals("http://example-iptv.xyz/movie/user123/pass456/999.mkv", creds.vodStreamUrl("999", "mkv"))

        val catJson = """[{"category_id":"662","category_name":"4K| UHD 3840P"}]"""
        val cats = XtreamParser.parseCategories(ByteArrayInputStream(catJson.toByteArray()))
        assertEquals("4K| UHD 3840P", cats["662"])

        val streamsJson = """[{"name":"4K Sport","stream_id":483974,"stream_icon":null,"category_id":"662","epg_channel_id":"sport.no"}]"""
        val parsed = mutableListOf<ChannelEntity>()
        val count = XtreamParser.parseStreams(
            inputStream = ByteArrayInputStream(streamsJson.toByteArray()),
            categories = cats,
            creds = creds,
            isVod = false,
            startingCount = 0
        ) { batch, _ -> parsed.addAll(batch) }

        assertEquals(1, count)
        assertEquals("4K| UHD 3840P", parsed[0].groupName)
        assertEquals("http://example-iptv.xyz/live/user123/pass456/483974.ts", parsed[0].streamUrl)
    }

    @Test
    fun testCastUrlHelperAndLocalCastProxyEndToEnd() {
        // 1) Verify TS -> HLS conversion for Chromecast
        val castTarget = StreamUrlHelper.prepareForCast(
            originalUrl = "http://example-iptv.xyz/live/u/p/1234.ts",
            contentType = "LIVE",
            preferHls = true
        )
        assertEquals("http://example-iptv.xyz/live/u/p/1234.m3u8", castTarget.url)
        assertEquals("application/x-mpegurl", castTarget.mimeType)
        assertTrue(castTarget.isLive)

        // 2) Start a mock IPTV upstream server that REQUIRES User-Agent: IPTVSmartersPro and sends NO CORS headers
        val upstreamServer = ServerSocket(0)
        val upstreamPort = upstreamServer.localPort
        val serverExec = Executors.newCachedThreadPool()
        val videoBytes = "MOCK_MPEG_TS_VIDEO_PAYLOAD_12345".toByteArray()

        serverExec.execute {
            while (!upstreamServer.isClosed) {
                try {
                    val sock = upstreamServer.accept()
                    serverExec.execute {
                        sock.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                            val reqLine = reader.readLine() ?: return@use
                            val path = reqLine.split(" ").getOrNull(1) ?: "/"
                            var ua = ""
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("User-Agent:", ignoreCase = true)) {
                                    ua = line.substringAfter(":").trim()
                                }
                            }
                            val out = s.getOutputStream()
                            if (ua != "IPTVSmartersPro") {
                                out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                                out.flush()
                                return@use
                            }
                            if (path.endsWith(".m3u8")) {
                                val body = "#EXTM3U\n#EXTINF:4.0,\nseg0.ts\n".toByteArray()
                                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/x-mpegurl\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                out.write(hdr.toByteArray())
                                out.write(body)
                                out.flush()
                            } else {
                                val hdr = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: ${videoBytes.size}\r\nConnection: close\r\n\r\n"
                                out.write(hdr.toByteArray())
                                out.write(videoBytes)
                                out.flush()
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
            val upstreamM3u8 = "http://127.0.0.1:$upstreamPort/live/test.m3u8"
            val proxiedUrl = proxy.buildProxyUrl(upstreamM3u8, isHls = true)
            assertNotNull("Proxy should produce a reachable local URL", proxiedUrl)

            val client = OkHttpClient()

            // A) Chromecast OPTIONS CORS preflight
            client.newCall(Request.Builder().url(proxiedUrl!!).method("OPTIONS", null).build()).execute().use { resp ->
                assertEquals(204, resp.code)
                assertEquals("*", resp.header("Access-Control-Allow-Origin"))
            }

            // B) Chromecast HEAD request
            client.newCall(Request.Builder().url(proxiedUrl).head().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("*", resp.header("Access-Control-Allow-Origin"))
                assertEquals("application/x-mpegurl", resp.header("Content-Type"))
            }

            // C) Chromecast GET .m3u8 -> should rewrite seg0.ts to proxy URL and inject CORS
            var rewrittenSegUrl = ""
            client.newCall(Request.Builder().url(proxiedUrl).get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("*", resp.header("Access-Control-Allow-Origin"))
                val body = resp.body!!.string()
                rewrittenSegUrl = body.lines().first { it.startsWith("http://") }
                assertTrue("Segment URL should be rewritten to proxy", rewrittenSegUrl.contains("seg.ts?u="))
            }

            // D) Chromecast GET rewritten segment -> should stream exact video bytes with CORS
            client.newCall(Request.Builder().url(rewrittenSegUrl).get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("*", resp.header("Access-Control-Allow-Origin"))
                assertEquals(String(videoBytes), resp.body!!.string())
            }
        } finally {
            proxy.stop()
            upstreamServer.close()
            serverExec.shutdownNow()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun testScrollPositionsAndGroupChannelOrderPreservedWhileBrowsing() = runBlocking {
        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.Dispatchers.Unconfined)
        try {
            val sampleChannels = listOf(
                ChannelEntity(name = "NL 1", groupName = "NL| LIVE", logoUrl = "", streamUrl = "http://x/nl1.ts", tvgId = "", contentType = "LIVE"),
                ChannelEntity(name = "NL 2", groupName = "NL| LIVE", logoUrl = "", streamUrl = "http://x/nl2.ts", tvgId = "", contentType = "LIVE"),
                ChannelEntity(name = "NL 3", groupName = "NL| LIVE", logoUrl = "", streamUrl = "http://x/nl3.ts", tvgId = "", contentType = "LIVE"),
                ChannelEntity(name = "DE 1", groupName = "DE| LIVE", logoUrl = "", streamUrl = "http://x/de1.ts", tvgId = "", contentType = "LIVE")
            )
            db.iptvDao().insertChannels(sampleChannels)

            val vm = MainViewModel(repo, PlayerManager(context))
            assertEquals(MainTab.PICKS, vm.selectedTab.value)
            vm.savePicksScrollPosition(7, 45)

            // Scroll Groups tab, open a group, play a channel, close group -> Groups scroll position stays intact
            vm.selectTab(MainTab.GROUPS)
            vm.saveGroupsScrollPosition(42, 180)
            vm.openGroup("NL| LIVE")

            val loadedState = vm.channelsInSelectedGroupState.first { it.groupName == "NL| LIVE" && it.channels.size == 3 }
            assertEquals(listOf("NL 1", "NL 2", "NL 3"), loadedState.channels.map { it.name })

            vm.saveGroupChannelScrollPosition("NL| LIVE", 2, 64)
            vm.playChannel(loadedState.channels[2])

            val afterPlay = vm.channelsInSelectedGroupState.first { it.groupName == "NL| LIVE" && it.channels.size == 3 }
            assertEquals(listOf("NL 1", "NL 2", "NL 3"), afterPlay.channels.map { it.name })
            assertEquals(ScrollPosition(2, 64), vm.getGroupChannelScrollPosition("NL| LIVE"))
            assertEquals(ScrollPosition(42, 180), vm.groupsScrollPosition)

            // Close group, browse another group, switch tabs -> both group list and per-group positions stay preserved
            vm.closeGroup()
            assertEquals(ScrollPosition(42, 180), vm.groupsScrollPosition)

            vm.openGroup("DE| LIVE")
            assertEquals(ScrollPosition(0, 0), vm.getGroupChannelScrollPosition("DE| LIVE"))
            vm.saveGroupChannelScrollPosition("DE| LIVE", 1, 20)

            vm.closeGroup()
            vm.selectTab(MainTab.STARRED)
            vm.saveStarredScrollPosition(5, 30)
            vm.selectTab(MainTab.GROUPS)

            assertEquals(ScrollPosition(7, 45), vm.picksScrollPosition)
            assertEquals(ScrollPosition(42, 180), vm.groupsScrollPosition)
            assertEquals(ScrollPosition(5, 30), vm.starredScrollPosition)
            assertEquals(ScrollPosition(2, 64), vm.getGroupChannelScrollPosition("NL| LIVE"))
            assertEquals(ScrollPosition(1, 20), vm.getGroupChannelScrollPosition("DE| LIVE"))

            // Negative values clamp safely to 0
            vm.saveSearchScrollPosition(-3, -10)
            assertEquals(ScrollPosition(0, 0), vm.searchScrollPosition)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun testFootballCuratorAndOneTapStarPacks() = runBlocking {
        // 1) Quality badge detection (true 3840p UHD vs fake 4K vs RAW vs low-res)
        assertEquals(
            com.streamcast.iptv.data.QualityBadge.UHD_3840P,
            com.streamcast.iptv.data.FootballCurator.detectChannelBadge("NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ")
        )
        assertEquals(
            com.streamcast.iptv.data.QualityBadge.UHD_3840P,
            com.streamcast.iptv.data.FootballCurator.detectChannelBadge("NL: ESPN UHD")
        )
        assertEquals(
            null,
            com.streamcast.iptv.data.FootballCurator.detectChannelBadge("SKYGO: SKY SPORT BUNDESLIGA 10 4K")
        )
        assertEquals(
            com.streamcast.iptv.data.QualityBadge.RAW,
            com.streamcast.iptv.data.FootballCurator.detectChannelBadge("DE: SKY SPORT BUNDESLIGA 1 HD (SAT)")
        )
        assertEquals(
            com.streamcast.iptv.data.QualityBadge.LOW_RES,
            com.streamcast.iptv.data.FootballCurator.detectChannelBadge("DE: SKY SPORT BUNDESLIGA 1 HD (720P)")
        )
        assertTrue(com.streamcast.iptv.data.FootballCurator.isStaleGroup("NL| VIAPLAY PPV ˢᵘᵖᵉʳ"))
        assertFalse(com.streamcast.iptv.data.FootballCurator.isStaleGroup("NL| VIAPLAY PPV"))

        // 2) Insert realistic channels across Premier League, Bundesliga, Eredivisie, and stale/divider entries
        val sample = listOf(
            ChannelEntity(name = "##### 4K ᵁᴴᴰ ³⁸⁴⁰ᴾ #####", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/div.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "4K: ESPN ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/espn4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "4K: NOW SPORTS PREMIER LEAGUE ᵁᴴᴰ ³⁸⁴⁰ᴾ ᴺᴹ", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/nowpl4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/skyme.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "DE| BUNDESLIGA HD/4K", logoUrl = "", streamUrl = "http://x/bluhd.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "DE: SKY SPORT BUNDESLIGA 1 HD (720P)", groupName = "DE| BUNDESLIGA HD/4K", logoUrl = "", streamUrl = "http://x/bl720.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ESPN UHD", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/nlespnuhd.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ESPN 1 ULTRA ᴿᴬᵂ", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/nlespn1raw.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Stale Match", groupName = "NL| VIAPLAY PPV ˢᵘᵖᵉʳ", logoUrl = "", streamUrl = "http://x/stale.ts", tvgId = "", contentType = "LIVE")
        )
        db.iptvDao().insertChannels(sample)

        val picks = repo.observeFootballPicks().first()
        // Stale group must be excluded; 4 recommended groups matched
        assertEquals(4, picks.groups.size)
        assertFalse(picks.groups.any { it.group.name.contains("ˢᵘᵖᵉʳ") })
        // Divider and 720p channel excluded from curated channels; 6 UHD/RAW picks kept
        assertEquals(6, picks.channels.size)
        assertFalse(picks.channels.any { it.channel.name.startsWith("###") })

        // Filter by Eredivisie and run one-tap Star Pack
        val eredivisie = com.streamcast.iptv.data.FootballCurator.filterByLeague(
            picks,
            com.streamcast.iptv.data.FootballLeague.EREDIVISIE
        )
        assertEquals(2, eredivisie.groups.size) // 4K| UHD + NL| SPORT HD/4K
        assertEquals(3, eredivisie.channels.size) // 4K ESPN UHD, NL ESPN UHD, NL ESPN 1 ULTRA RAW

        val (starredG, starredC) = repo.starFootballPack(picks, com.streamcast.iptv.data.FootballLeague.EREDIVISIE)
        assertEquals(2, starredG)
        assertEquals(3, starredC)

        val starredGroupsNow = repo.observeStarredGroupNames().first()
        assertTrue("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ" in starredGroupsNow)
        assertTrue("NL| SPORT HD/4K" in starredGroupsNow)
        assertFalse("DE| BUNDESLIGA HD/4K" in starredGroupsNow)

        val updatedPicks = repo.observeFootballPicks().first()
        assertTrue(updatedPicks.channels.first { it.channel.streamUrl == "http://x/espn4k.ts" }.channel.isStarred)
    }
}
