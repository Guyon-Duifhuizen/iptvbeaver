package com.iptvbeaver.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.iptvbeaver.app.cast.LocalCastProxy
import com.iptvbeaver.app.cast.StreamUrlHelper
import com.iptvbeaver.app.data.AppDatabase
import com.iptvbeaver.app.data.ChannelEntity
import com.iptvbeaver.app.data.IptvRepository
import com.iptvbeaver.app.data.PlaylistPreferences
import com.iptvbeaver.app.parser.XtreamCredentials
import com.iptvbeaver.app.parser.XtreamParser
import com.iptvbeaver.app.player.PlayerManager
import com.iptvbeaver.app.ui.MainTab
import com.iptvbeaver.app.ui.MainViewModel
import com.iptvbeaver.app.ui.ScrollPosition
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
class IptvBeaverSimulationTest {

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
            assertEquals(MainTab.GROUPS, vm.selectedTab.value)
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
            vm.selectTab(MainTab.CHANNELS)
            vm.saveChannelsScrollPosition(7, 45)
            vm.selectTab(MainTab.STARRED)
            vm.saveStarredScrollPosition(5, 30)
            vm.selectTab(MainTab.GROUPS)

            assertEquals(ScrollPosition(7, 45), vm.channelsScrollPosition)
            assertEquals(ScrollPosition(42, 180), vm.groupsScrollPosition)
            assertEquals(ScrollPosition(5, 30), vm.starredScrollPosition)
            assertEquals(ScrollPosition(2, 64), vm.getGroupChannelScrollPosition("NL| LIVE"))
            assertEquals(ScrollPosition(1, 20), vm.getGroupChannelScrollPosition("DE| LIVE"))

            // Negative values clamp safely to 0
            vm.saveChannelsScrollPosition(-3, -10)
            assertEquals(ScrollPosition(0, 0), vm.channelsScrollPosition)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun testAllChannelsBrowseFilterPaginationAndSearch() = runBlocking {
        val sample = listOf(
            ChannelEntity(name = "NL: NPO 1 HD", groupName = "NL| LIVE", logoUrl = "", streamUrl = "http://x/npo1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ESPN 1 UHD", groupName = "NL| SPORT", logoUrl = "", streamUrl = "http://x/espn1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "UK: BBC ONE", groupName = "UK| LIVE", logoUrl = "", streamUrl = "http://x/bbc1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "Inception (2010)", groupName = "NL| MOVIES", logoUrl = "", streamUrl = "http://x/mov1.mp4", tvgId = "", contentType = "MOVIE"),
            ChannelEntity(name = "DE: SKY BUNDESLIGA", groupName = "DE| SPORT", logoUrl = "", streamUrl = "http://x/debl.ts", tvgId = "", contentType = "LIVE")
        )
        db.iptvDao().insertChannels(sample)

        // 1) Empty query returns all channels in natural order
        val all = repo.observeAllChannels(contentType = "ALL", query = "", regions = emptySet(), limit = 50).first()
        assertEquals(5, all.size)

        // 2) Pagination limit caps browse rows cleanly
        val firstTwo = repo.observeAllChannels(contentType = "ALL", query = "", regions = emptySet(), limit = 2).first()
        assertEquals(listOf("NL: NPO 1 HD", "NL: ESPN 1 UHD"), firstTwo.map { it.name })

        // 3) Content type filter works on All Channels browse
        val moviesOnly = repo.observeAllChannels(contentType = "MOVIE", query = "", regions = emptySet(), limit = 50).first()
        assertEquals(listOf("Inception (2010)"), moviesOnly.map { it.name })

        // 4) Region filter works on All Channels browse
        val nlOnly = repo.observeAllChannels(
            contentType = "ALL",
            query = "",
            regions = setOf(com.iptvbeaver.app.data.RegionTag.NL),
            limit = 50
        ).first()
        assertEquals(3, nlOnly.size)
        assertTrue(nlOnly.all { it.groupName.startsWith("NL|") })

        // 5) Fuzzy search works through observeAllChannels
        val fuzzy = repo.observeAllChannels(
            contentType = "ALL",
            query = "bundsliga",
            regions = emptySet(),
            limit = 50
        ).first()
        assertEquals(listOf("DE: SKY BUNDESLIGA"), fuzzy.map { it.name })
    }

    @Test
    fun testFootballPicksStandaloneCurationAndIndividualStarring() = runBlocking {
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

        // Filter by Eredivisie
        val eredivisie = com.iptvbeaver.app.data.FootballCurator.filterByLeague(
            picks,
            com.iptvbeaver.app.data.FootballLeague.EREDIVISIE
        )
        assertEquals(2, eredivisie.groups.size) // 4K| UHD + NL| SPORT HD/4K
        assertEquals(3, eredivisie.channels.size) // 4K ESPN UHD, NL ESPN UHD, NL ESPN 1 ULTRA RAW

        // Starring remains strictly opt-in per individual item
        assertTrue(repo.observeStarredGroupNames().first().isEmpty())
        val espnPick = eredivisie.channels.first { it.channel.streamUrl == "http://x/espn4k.ts" }.channel
        repo.toggleStarChannel(espnPick)

        val updatedPicks = repo.observeFootballPicks().first()
        assertTrue(updatedPicks.channels.first { it.channel.streamUrl == "http://x/espn4k.ts" }.channel.isStarred)
        assertFalse(updatedPicks.channels.first { it.channel.streamUrl == "http://x/nlespnuhd.ts" }.channel.isStarred)
    }

    @Test
    fun testRegionQuickFiltersAndFuzzyGroupsAndChannelsSearch() = runBlocking {
        val sample = listOf(
            ChannelEntity(name = "NL: ESPN 1 ULTRA ᴿᴬᵂ", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/nl1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ZIGGO SPORT VOETBAL", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/nl2.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "UK: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "UK| NOW TV SPORT", logoUrl = "", streamUrl = "http://x/uk1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "DE| BUNDESLIGA HD/4K", logoUrl = "", streamUrl = "http://x/de1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "ES: MOVISTAR LALIGA HD", groupName = "ES| DEPORTES HD", logoUrl = "", streamUrl = "http://x/es1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "PT: SPORT TV 1 HD", groupName = "PT| DESPORTO HD", logoUrl = "", streamUrl = "http://x/pt1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "AR: BEIN SPORTS 1", groupName = "AR| SPORTS", logoUrl = "", streamUrl = "http://x/ar1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "TR: BEIN SPORTS 1", groupName = "TR| SPOR", logoUrl = "", streamUrl = "http://x/tr1.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "US: ESPN MOVIES SERIES", groupName = "US| MOVIES & SERIES", logoUrl = "", streamUrl = "http://x/us1.ts", tvgId = "", contentType = "MOVIE")
        )
        db.iptvDao().insertChannels(sample)

        // 1) Region filter: NL + DE excludes AR, TR, US, UK, ES, PT
        val nlDeGroups = repo.observeGroups(
            contentType = "ALL",
            onlyStarred = false,
            query = "",
            regions = setOf(com.iptvbeaver.app.data.RegionTag.NL, com.iptvbeaver.app.data.RegionTag.DE)
        ).first()
        assertEquals(listOf("DE| BUNDESLIGA HD/4K", "NL| SPORT HD/4K"), nlDeGroups.map { it.name })

        // 2) ES filter must NOT match "US| MOVIES & SERIES"
        val esGroups = repo.observeGroups(
            contentType = "ALL",
            onlyStarred = false,
            query = "",
            regions = setOf(com.iptvbeaver.app.data.RegionTag.ES)
        ).first()
        assertEquals(listOf("ES| DEPORTES HD"), esGroups.map { it.name })

        // 3) Fuzzy group search: "nl sprt" -> "NL| SPORT HD/4K"
        val fuzzyGroup = repo.observeGroups(
            contentType = "ALL",
            onlyStarred = false,
            query = "nl sport",
            regions = emptySet()
        ).first()
        assertEquals(listOf("NL| SPORT HD/4K"), fuzzyGroup.map { it.name })

        // 4) Fuzzy global channel search with multi-word & typo & Unicode superscript:
        //    "sky bundsliga" -> "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ"
        val fuzzyBundesliga = repo.searchChannelsGlobal("ALL", "sky bundsliga", emptySet()).first()
        assertTrue(fuzzyBundesliga.any { it.streamUrl == "http://x/de1.ts" })

        // 5) Fuzzy global search with Unicode folding ("espn raw") + NL filter excludes US ESPN
        val nlEspn = repo.searchChannelsGlobal(
            "ALL",
            "espn raw",
            setOf(com.iptvbeaver.app.data.RegionTag.NL)
        ).first()
        assertEquals(listOf("http://x/nl1.ts"), nlEspn.map { it.streamUrl })

        // 6) Fuzzy in-group channel search ("zigo voetbl" -> "NL: ZIGGO SPORT VOETBAL")
        val inGroupFuzzy = repo.observeChannelsInGroup("NL| SPORT HD/4K", "zigo voetbl").first()
        assertEquals(listOf("http://x/nl2.ts"), inGroupFuzzy.map { it.streamUrl })
    }

    @Test
    fun testFourKAndLeagueQuickFiltersEndToEnd() = runBlocking {
        val sample = listOf(
            ChannelEntity(name = "##### 4K ᵁᴴᴰ ³⁸⁴⁰ᴾ #####", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/div.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "4K: ELEVEN SPORTS ᴾᴸ ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/el4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "4K: V SPORT+ ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/vs4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NOW: SKY SPORTS MAIN EVENT ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/sky4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "DE: SKY SPORT BUNDESLIGA ᵁᴴᴰ ³⁸⁴⁰ᴾ", groupName = "DE| BUNDESLIGA HD/4K", logoUrl = "", streamUrl = "http://x/bl4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "DE: SKY SPORT BUNDESLIGA 1 HD (720P)", groupName = "DE| BUNDESLIGA HD/4K", logoUrl = "", streamUrl = "http://x/bl720.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ESPN UHD", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/espn4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "NL: ESPN 1 HD", groupName = "NL| SPORT HD/4K", logoUrl = "", streamUrl = "http://x/espnhd.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "ES: MOVISTAR LALIGA HD", groupName = "ES| LA LIGA HD", logoUrl = "", streamUrl = "http://x/llhd.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "ES: MOVISTAR LALIGA ᵁᴴᴰ", groupName = "ES| LA LIGA HD", logoUrl = "", streamUrl = "http://x/ll4k.ts", tvgId = "", contentType = "LIVE"),
            ChannelEntity(name = "UK: SKY SPORTS F1 UHD", groupName = "UK| NOW TV SPORT ᵁᴴᴰ ³⁸⁴⁰ᴾ", logoUrl = "", streamUrl = "http://x/f14k.ts", tvgId = "", contentType = "LIVE")
        )
        db.iptvDao().insertChannels(sample)

        // 1) 4K filter on Channels returns all true 4K/UHD streams and excludes dividers, 720p, and plain HD
        val only4k = repo.observeAllChannels(contentType = "ALL", query = "", only4k = true, limit = 50).first()
        val only4kUrls = only4k.map { it.streamUrl }.toSet()
        assertTrue("http://x/el4k.ts" in only4kUrls)
        assertTrue("http://x/vs4k.ts" in only4kUrls)
        assertTrue("http://x/sky4k.ts" in only4kUrls)
        assertTrue("http://x/bl4k.ts" in only4kUrls)
        assertTrue("http://x/espn4k.ts" in only4kUrls)
        assertTrue("http://x/ll4k.ts" in only4kUrls)
        assertFalse("http://x/div.ts" in only4kUrls)
        assertFalse("http://x/bl720.ts" in only4kUrls)
        assertFalse("http://x/espnhd.ts" in only4kUrls)
        assertFalse("http://x/llhd.ts" in only4kUrls)

        // 2) La Liga filter matches Spanish La Liga + Eleven Sports 4K; combined with 4K excludes plain HD
        val laLigaAll = repo.observeAllChannels(
            contentType = "ALL",
            query = "",
            leagues = setOf(com.iptvbeaver.app.data.FootballLeague.LA_LIGA),
            limit = 50
        ).first()
        assertTrue(laLigaAll.any { it.streamUrl == "http://x/llhd.ts" })
        assertTrue(laLigaAll.any { it.streamUrl == "http://x/ll4k.ts" })
        assertTrue(laLigaAll.any { it.streamUrl == "http://x/el4k.ts" })

        val laLiga4k = repo.observeAllChannels(
            contentType = "ALL",
            query = "",
            only4k = true,
            leagues = setOf(com.iptvbeaver.app.data.FootballLeague.LA_LIGA),
            limit = 50
        ).first()
        assertTrue(laLiga4k.any { it.streamUrl == "http://x/ll4k.ts" })
        assertTrue(laLiga4k.any { it.streamUrl == "http://x/el4k.ts" })
        assertFalse(laLiga4k.any { it.streamUrl == "http://x/llhd.ts" })

        // 3) Premier League filter excludes F1 channel
        val plChannels = repo.observeAllChannels(
            contentType = "ALL",
            query = "",
            leagues = setOf(com.iptvbeaver.app.data.FootballLeague.PREMIER_LEAGUE),
            limit = 50
        ).first()
        assertTrue(plChannels.any { it.streamUrl == "http://x/sky4k.ts" })
        assertTrue(plChannels.any { it.streamUrl == "http://x/vs4k.ts" })
        assertFalse(plChannels.any { it.streamUrl == "http://x/f14k.ts" })

        // 4) Groups tab with 4K + Bundesliga ranks 4K hub and DE| BUNDESLIGA HD/4K
        val bl4kGroups = repo.observeGroups(
            contentType = "ALL",
            onlyStarred = false,
            query = "",
            only4k = true,
            leagues = setOf(com.iptvbeaver.app.data.FootballLeague.BUNDESLIGA)
        ).first()
        assertEquals(listOf("4K| ᵁᴴᴰ ³⁸⁴⁰ᴾ", "DE| BUNDESLIGA HD/4K"), bl4kGroups.map { it.name })
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun testContentTypePillToggleAndClearAllFilters() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val vm = MainViewModel(repo, PlayerManager(context))
            assertEquals("ALL", vm.contentTypeFilter.value)

            // Selecting a pill filters; tapping it again deselects back to ALL (no "All" pill needed)
            vm.toggleContentTypeFilter("LIVE")
            assertEquals("LIVE", vm.contentTypeFilter.value)
            vm.toggleContentTypeFilter("LIVE")
            assertEquals("ALL", vm.contentTypeFilter.value)

            // Switching directly to another content type, then combining with 4K & leagues
            vm.toggleContentTypeFilter("MOVIE")
            assertEquals("MOVIE", vm.contentTypeFilter.value)
            vm.toggleContentTypeFilter("SERIES")
            assertEquals("SERIES", vm.contentTypeFilter.value)

            vm.toggle4kFilter()
            vm.toggleLeague(com.iptvbeaver.app.data.FootballLeague.EREDIVISIE)
            assertTrue(vm.only4kFilter.value)
            assertEquals(setOf(com.iptvbeaver.app.data.FootballLeague.EREDIVISIE), vm.selectedLeagues.value)

            vm.clearLeagues()
            assertTrue(vm.selectedLeagues.value.isEmpty())
            assertTrue(vm.only4kFilter.value)

            vm.toggleLeague(com.iptvbeaver.app.data.FootballLeague.PREMIER_LEAGUE)
            vm.clearAllFilters()
            assertEquals("ALL", vm.contentTypeFilter.value)
            assertFalse(vm.only4kFilter.value)
            assertTrue(vm.selectedLeagues.value.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }
}
