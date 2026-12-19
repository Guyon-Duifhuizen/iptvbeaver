package com.streamcast.iptv.data

enum class FootballLeague(val key: String, val label: String) {
    ALL("ALL", "All UHD"),
    PREMIER_LEAGUE("PL", "Premier League"),
    BUNDESLIGA("BL", "Bundesliga"),
    EREDIVISIE("ED", "Eredivisie"),
    LA_LIGA("LL", "La Liga")
}

enum class QualityBadge(val label: String) {
    UHD_3840P("UHD 3840p"),
    RAW("RAW"),
    HEVC("HEVC"),
    LOW_RES("720p/SD")
}

data class CuratedGroup(
    val group: GroupSummary,
    val leagues: Set<FootballLeague>,
    val rank: Int,
    val badge: String,
    val note: String
)

data class CuratedChannel(
    val channel: ChannelItem,
    val leagues: Set<FootballLeague>,
    val rank: Int,
    val badge: String,
    val note: String
)

data class FootballPicksSnapshot(
    val channels: List<CuratedChannel> = emptyList(),
    val groups: List<CuratedGroup> = emptyList()
)

data class GroupQualityInfo(
    val isRecommended: Boolean = false,
    val isStaleOrLowQuality: Boolean = false,
    val badge: String? = null
)

/**
 * Pattern-based curator for Premier League, Bundesliga, and Eredivisie UHD / RAW streams.
 * Uses Unicode superscript/small-cap normalization so matching stays resilient across
 * playlist refreshes without hardcoding credentials or stream IDs.
 */
object FootballCurator {

    private val unicodeFoldMap: Map<Char, Char> = mapOf(
        // Superscript & small-cap letters commonly used in IPTV provider labels
        'ᴬ' to 'A', 'ᴮ' to 'B', 'ᴰ' to 'D', 'ᴱ' to 'E', 'ᴳ' to 'G', 'ᴴ' to 'H',
        'ᴵ' to 'I', 'ᴶ' to 'J', 'ᴷ' to 'K', 'ᴸ' to 'L', 'ᴹ' to 'M', 'ᴺ' to 'N',
        'ᴼ' to 'O', 'ᴾ' to 'P', 'ᴿ' to 'R', 'ᵀ' to 'T', 'ᵁ' to 'U', 'ⱽ' to 'V',
        'ᵂ' to 'W',
        'ᵃ' to 'A', 'ᵇ' to 'B', 'ᶜ' to 'C', 'ᵈ' to 'D', 'ᵉ' to 'E', 'ᶠ' to 'F',
        'ᵍ' to 'G', 'ʰ' to 'H', 'ⁱ' to 'I', 'ʲ' to 'J', 'ᵏ' to 'K', 'ˡ' to 'L',
        'ᵐ' to 'M', 'ⁿ' to 'N', 'ᵒ' to 'O', 'ᵖ' to 'P', 'ʳ' to 'R', 'ˢ' to 'S',
        'ᵗ' to 'T', 'ᵘ' to 'U', 'ᵛ' to 'V', 'ʷ' to 'W', 'ˣ' to 'X', 'ʸ' to 'Y',
        'ᶻ' to 'Z',
        'ᴀ' to 'A', 'ʙ' to 'B', 'ᴄ' to 'C', 'ᴅ' to 'D', 'ᴇ' to 'E', 'ғ' to 'F',
        'ꜰ' to 'F', 'ɢ' to 'G', 'ʜ' to 'H', 'ɪ' to 'I', 'ᴊ' to 'J', 'ᴋ' to 'K',
        'ʟ' to 'L', 'ᴍ' to 'M', 'ɴ' to 'N', 'ᴏ' to 'O', 'ᴘ' to 'P', 'ʀ' to 'R',
        'ꜱ' to 'S', 'ᴛ' to 'T', 'ᴜ' to 'U', 'ᴠ' to 'V', 'ᴡ' to 'W', 'ʏ' to 'Y',
        'ᴢ' to 'Z',
        // Superscript digits
        '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9',
        '⁽' to '(', '⁾' to ')'
    )

    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        var lastWasSpace = true
        for (ch in raw) {
            if (ch.isWhitespace()) {
                if (!lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                val mapped = unicodeFoldMap[ch] ?: ch.uppercaseChar()
                sb.append(mapped)
                lastWasSpace = false
            }
        }
        val len = sb.length
        if (len > 0 && sb[len - 1] == ' ') {
            sb.setLength(len - 1)
        }
        return sb.toString()
    }

    fun isDividerChannel(channelName: String): Boolean {
        val t = channelName.trim()
        return t.startsWith("###") || t.startsWith("## ") || t.startsWith("---") || t.startsWith("===")
    }

    fun isStaleGroup(groupName: String): Boolean {
        val n = normalize(groupName)
        return (n.contains("VIAPLAY PPV") && n.contains("SUPER")) ||
            n.startsWith("DK| VIAPLAY PPV VIP")
    }

    fun isLowQualityGroup(groupName: String): Boolean {
        val n = normalize(groupName)
        return n.endsWith(" SD") || n.contains(" SD ") || n.contains("NETHERLANDS SD")
    }

    /**
     * Detects genuine quality tier of a channel name while avoiding false positives from
     * providers that append plain "4K" to standard 1080p channels.
     */
    fun detectChannelBadge(channelName: String): QualityBadge? {
        if (isDividerChannel(channelName)) return null
        val n = normalize(channelName)

        if (n.contains("720P") || n.contains("(MOBIL)") || n.contains("(MOBILE)") ||
            n.endsWith(" SD") || n.contains(" SD ")
        ) {
            return QualityBadge.LOW_RES
        }

        if (isTrueUhdChannelName(n)) {
            return QualityBadge.UHD_3840P
        }

        if (n.contains("RAW") || n.contains("50FPS") || n.contains("50 FPS") ||
            n.contains("60FPS") || n.contains("60 FPS") || n.contains("(SAT)") ||
            n.contains("(KABEL)")
        ) {
            return QualityBadge.RAW
        }

        if (n.contains("HEVC")) {
            return QualityBadge.HEVC
        }

        return null
    }

    private fun isTrueUhdChannelName(normalized: String): Boolean {
        if (normalized.contains("3840")) return true
        if (normalized.contains("UHD")) return true
        if (normalized.contains("HDR")) return true
        if (normalized.contains("TNT") && normalized.contains("ULTIMATE")) return true
        return false
    }

    private data class GroupRule(
        val rank: Int,
        val leagues: Set<FootballLeague>,
        val badge: String,
        val note: String,
        val matches: (String) -> Boolean
    )

    private val groupRules: List<GroupRule> = listOf(
        GroupRule(
            rank = 1,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA, FootballLeague.EREDIVISIE),
            badge = "UHD 3840p",
            note = "All-in-one 3840p hub (Sky, TNT, Now PL, V Sport, ESPN, Ziggo)",
            matches = { n -> n.startsWith("4K|") && n.contains("UHD") && !n.contains("RELAX") }
        ),
        GroupRule(
            rank = 2,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "UHD 3840p",
            note = "Cleanest UK 4K Sky & TNT Sports folder",
            matches = { n -> n.startsWith("UK|") && n.contains("NOW TV SPORT") && (n.contains("UHD") || n.contains("3840")) }
        ),
        GroupRule(
            rank = 3,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "UHD + RAW",
            note = "Sky Sports 4K 3840p + RAW Dolby backups",
            matches = { n -> n.startsWith("UK| SPORT RAW VIP") }
        ),
        GroupRule(
            rank = 4,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "UHD + 50fps",
            note = "TNT Sports Ultimate 4K + TNT 1–4 RAW 50fps",
            matches = { n -> n.startsWith("UK| TNT SPORT RAW VIP") }
        ),
        GroupRule(
            rank = 5,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "3pm OK • 4K",
            note = "StarHub English — all 3pm PL matches + Hub 2 UHD",
            matches = { n -> n.startsWith("UK| HUB PREMIER") }
        ),
        GroupRule(
            rank = 6,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "UHD + RAW",
            note = "Extra Sky & TNT 3840p backup feeds",
            matches = { n -> n == "UK| SPORT RAW" }
        ),
        GroupRule(
            rank = 7,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE),
            badge = "3pm OK • UHD",
            note = "Matchday EPL 1–2 UHD + club & beIN English feeds",
            matches = { n -> n == "UK| EPL PREMIER LEAGUE PPV" }
        ),
        GroupRule(
            rank = 8,
            leagues = setOf(FootballLeague.EREDIVISIE),
            badge = "UHD + RAW",
            note = "ESPN UHD, ESPN 1–4 Ultra RAW & Ziggo Sport",
            matches = { n -> n.startsWith("NL| SPORT HD/4K") || n == "NL| SPORT" }
        ),
        GroupRule(
            rank = 9,
            leagues = setOf(FootballLeague.EREDIVISIE, FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
            badge = "RAW Gold",
            note = "Fast direct RAW ESPN 1–4, Ziggo & Viaplay TV",
            matches = { n -> n.startsWith("NL| TELE2 SPORT") }
        ),
        GroupRule(
            rank = 10,
            leagues = setOf(FootballLeague.EREDIVISIE),
            badge = "RAW",
            note = "Clean Canal+ NL RAW backup for ESPN 1–4",
            matches = { n -> n.startsWith("NL| CANAL+ ONLINE SPORT RAW") }
        ),
        GroupRule(
            rank = 11,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
            badge = "Live NL",
            note = "Live Dutch Viaplay for all PL & Bundesliga matches",
            matches = { n -> n == "NL| VIAPLAY PPV" }
        ),
        GroupRule(
            rank = 12,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
            badge = "Live NL",
            note = "Backup live Dutch Viaplay match feeds",
            matches = { n -> n == "NL| VIAPLAY PPV VIP" }
        ),
        GroupRule(
            rank = 13,
            leagues = setOf(FootballLeague.BUNDESLIGA),
            badge = "UHD 3840p",
            note = "Sky Sport Bundesliga UHD + Bundesliga 1–10 (SAT)",
            matches = { n -> n.startsWith("DE| BUNDESLIGA HD/4K") || n == "DE| BUNDESLIGA" }
        ),
        GroupRule(
            rank = 14,
            leagues = setOf(FootballLeague.BUNDESLIGA, FootballLeague.PREMIER_LEAGUE),
            badge = "UHD + SAT",
            note = "Sky Sport UHD, Sky PL (SAT) & DAZN 1–2 RAW",
            matches = { n -> n == "DE| SPORT HD/4K" }
        ),
        GroupRule(
            rank = 15,
            leagues = setOf(FootballLeague.BUNDESLIGA),
            badge = "Fri/Sun RAW",
            note = "Friday & Sunday Bundesliga on DAZN 1–2 RAW",
            matches = { n -> n.startsWith("DE| DAZN EXCLUSIVE") }
        ),
        GroupRule(
            rank = 16,
            leagues = setOf(FootballLeague.BUNDESLIGA, FootballLeague.PREMIER_LEAGUE),
            badge = "Dolby RAW",
            note = "Stable Sky Bundesliga 1–10 & Sky PL Dolby feeds",
            matches = { n -> n.startsWith("DE| WOW SPORT") }
        ),
        GroupRule(
            rank = 17,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
            badge = "Multi-Audio 4K",
            note = "V Sport Ultra UHD (PL & Bundesliga multi-audio)",
            matches = { n -> n.startsWith("NO| NORWAY ULTRA RAW") }
        ),
        GroupRule(
            rank = 18,
            leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
            badge = "Multi-Audio 4K",
            note = "Swedish V Sport Ultra UHD multi-audio backup",
            matches = { n -> n.startsWith("SE| SWEDEN ULTRA RAW") }
        ),
        GroupRule(
            rank = 19,
            leagues = setOf(FootballLeague.BUNDESLIGA),
            badge = "DE UHD",
            note = "Swiss German Blue Sport 1–4 UHD",
            matches = { n -> n.startsWith("CH| BLUE SPORT DIRECT RAW") }
        )
    )

    fun inspectGroupQuality(groupName: String): GroupQualityInfo {
        if (isStaleGroup(groupName)) {
            return GroupQualityInfo(isStaleOrLowQuality = true, badge = "Stale")
        }
        if (isLowQualityGroup(groupName)) {
            return GroupQualityInfo(isStaleOrLowQuality = true, badge = "SD")
        }
        val n = normalize(groupName)
        val matched = groupRules.firstOrNull { it.matches(n) }
        if (matched != null) {
            return GroupQualityInfo(isRecommended = true, badge = matched.badge)
        }
        return GroupQualityInfo()
    }

    fun curateGroups(allGroups: List<GroupSummary>): List<CuratedGroup> {
        val result = mutableListOf<CuratedGroup>()
        for (group in allGroups) {
            if (isStaleGroup(group.name)) continue
            val n = normalize(group.name)
            val rule = groupRules.firstOrNull { it.matches(n) } ?: continue
            result.add(
                CuratedGroup(
                    group = group,
                    leagues = rule.leagues,
                    rank = rule.rank,
                    badge = rule.badge,
                    note = rule.note
                )
            )
        }
        return result.sortedBy { it.rank }
    }

    /**
     * Groups to query channels from when assembling the curated Football UHD channel list.
     * Also pulls DE| GENERAL HD/4K if present so free-to-air Sat.1 UHD / RTL UHD are found.
     */
    fun channelSourceGroupNames(allGroups: List<GroupSummary>, curatedGroups: List<CuratedGroup>): List<String> {
        val names = curatedGroups.map { it.group.name }.toMutableSet()
        for (group in allGroups) {
            val n = normalize(group.name)
            if (n == "DE| GENERAL HD/4K") {
                names.add(group.name)
            }
        }
        return names.toList()
    }

    fun curateChannels(candidateChannels: List<ChannelItem>): List<CuratedChannel> {
        val curated = mutableListOf<CuratedChannel>()
        val seenStreamUrls = HashSet<String>()

        for (ch in candidateChannels) {
            if (isDividerChannel(ch.name)) continue
            if (!seenStreamUrls.add(ch.streamUrl)) continue

            val n = normalize(ch.name)
            val g = normalize(ch.groupName)

            val match = classifyChannel(n, g) ?: continue
            curated.add(
                CuratedChannel(
                    channel = ch,
                    leagues = match.leagues,
                    rank = match.rank,
                    badge = match.badge,
                    note = match.note
                )
            )
        }

        return curated.sortedWith(compareBy<CuratedChannel> { it.rank }.thenBy { it.channel.name })
    }

    private data class ChannelMatch(
        val leagues: Set<FootballLeague>,
        val rank: Int,
        val badge: String,
        val note: String
    )

    private fun classifyChannel(n: String, g: String): ChannelMatch? {
        // --- EREDIVISIE (UHD + Top RAW ESPN 1-4) ---
        if (n.contains("ESPN") && (n.contains("UHD") || n.contains("3840"))) {
            val isHub = g.startsWith("4K|")
            return ChannelMatch(
                leagues = setOf(FootballLeague.EREDIVISIE),
                rank = if (isHub) 10 else 11,
                badge = "UHD 3840p",
                note = if (isHub) "Primary Eredivisie 4K UHD" else "Backup Eredivisie 4K UHD"
            )
        }
        if (n.contains("ZIGGO SPORT") && (n.contains("UHD") || n.contains("3840"))) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.EREDIVISIE),
                rank = 14,
                badge = "UHD 3840p",
                note = "Dutch European football in 4K UHD"
            )
        }
        if (n.contains("NPO 1") && (n.contains("UHD") || n.contains("3840"))) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.EREDIVISIE),
                rank = 15,
                badge = "UHD 3840p",
                note = "Oranje & Studio Sport in 4K UHD"
            )
        }
        if (g.startsWith("NL| SPORT") && n.contains("ESPN") && n.contains("ULTRA RAW")) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.EREDIVISIE),
                rank = 35,
                badge = "ULTRA RAW",
                note = "Full Eredivisie weekend coverage (50fps RAW)"
            )
        }

        // --- PREMIER LEAGUE (True 3840p UHD + No-Blackout 4K) ---
        if (n.contains("NOW SPORTS PREMIER LEAGUE") && isTrueUhdChannelName(n)) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.PREMIER_LEAGUE),
                rank = 12,
                badge = "UHD • 3pm OK",
                note = "Hong Kong Now Sports 4K — English, no UK blackout"
            )
        }
        if (n.contains("HUB PREMIER") && isTrueUhdChannelName(n)) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.PREMIER_LEAGUE),
                rank = 13,
                badge = "UHD • 3pm OK",
                note = "StarHub Singapore 4K — English, no UK blackout"
            )
        }
        if (n.contains("SKY SPORTS MAIN EVENT") && isTrueUhdChannelName(n)) {
            val rank = when {
                g.contains("NOW TV") -> 1
                g.contains("VIP") -> 3
                g.startsWith("4K|") -> 5
                else -> 7
            }
            val note = when {
                g.contains("NOW TV") -> "Primary UK Sky Sports 4K"
                g.contains("VIP") -> "Dolby Audio Sky Sports 4K backup"
                g.startsWith("4K|") -> "4K Hub Sky Sports backup"
                else -> "UK RAW Sky Sports 4K backup"
            }
            return ChannelMatch(setOf(FootballLeague.PREMIER_LEAGUE), rank, "UHD 3840p", note)
        }
        if (n.contains("TNT") && isTrueUhdChannelName(n)) {
            val rank = when {
                g.contains("NOW TV") -> 2
                g.contains("VIP") -> 4
                g.startsWith("4K|") -> 6
                else -> 8
            }
            val note = when {
                g.contains("NOW TV") -> "Primary TNT Sports 4K (12:30 PL & UCL)"
                g.contains("VIP") -> "Dolby Audio TNT Ultimate 4K backup"
                g.startsWith("4K|") -> "4K Hub TNT Ultimate backup"
                else -> "UK RAW TNT Ultimate 4K backup"
            }
            return ChannelMatch(setOf(FootballLeague.PREMIER_LEAGUE), rank, "UHD 3840p", note)
        }
        if (!g.startsWith("DE|") &&
            (n.contains("SKY SPORTS 1 ") || n.contains("SKY SPORTS 2 ") || n.contains("SKY SPORTS UHD") || n.contains("SKY SPORT UHD")) &&
            isTrueUhdChannelName(n) && !n.contains("F1") && !n.contains("DARTS")
        ) {
            val rank = when {
                g.contains("NOW TV") -> 16
                g.contains("VIP") -> 17
                else -> 18
            }
            return ChannelMatch(
                leagues = setOf(FootballLeague.PREMIER_LEAGUE),
                rank = rank,
                badge = "UHD 3840p",
                note = "Secondary UK Sky Sports 4K feed"
            )
        }
        if (n.contains("EPL") && n.contains("PPV") && isTrueUhdChannelName(n)) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.PREMIER_LEAGUE),
                rank = 19,
                badge = "UHD • 3pm OK",
                note = "Matchday Premier League UHD event feed"
            )
        }

        // --- BUNDESLIGA (True 3840p UHD + Fri/Sun DAZN RAW) ---
        if (n.contains("SKY SPORT BUNDESLIGA") && isTrueUhdChannelName(n)) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA),
                rank = 9,
                badge = "UHD 3840p",
                note = "#1 Bundesliga 4K HDR (Sat 15:30 & 18:30 Topspiel)"
            )
        }
        if (g.startsWith("DE|") && n.contains("SKY SPORT") && isTrueUhdChannelName(n) && !n.contains("BUNDESLIGA")) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA, FootballLeague.PREMIER_LEAGUE),
                rank = 20,
                badge = "UHD 3840p",
                note = "Sky Germany 4K UHD (Bundesliga & Premier League)"
            )
        }
        if (g.startsWith("DE|") && (n.contains("PROSIEBENSAT.1 UHD") || n.contains("RTL UHD"))) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA),
                rank = 25,
                badge = "UHD 3840p",
                note = "Free-to-air German 4K marquee matches"
            )
        }
        if (g.startsWith("CH| BLUE SPORT") && n.contains("UHD")) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA),
                rank = 26,
                badge = "DE UHD",
                note = "Swiss German UHD football feed"
            )
        }
        if (n.contains("ELEVEN SPORTS 1") && isTrueUhdChannelName(n) && g.startsWith("4K|")) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA),
                rank = 27,
                badge = "UHD 3840p",
                note = "Eleven Sports 1 4K (Bundesliga coverage)"
            )
        }
        if (g.startsWith("DE| DAZN EXCLUSIVE") && (n == "DE: DAZN 1 RAW" || n == "DE: DAZN 2 RAW")) {
            return ChannelMatch(
                leagues = setOf(FootballLeague.BUNDESLIGA),
                rank = 34,
                badge = "Fri/Sun RAW",
                note = "DAZN Germany Friday & Sunday Bundesliga"
            )
        }

        // --- MULTI-LEAGUE NORDIC 4K (PL + BUNDESLIGA) ---
        if (n.contains("V SPORT") && isTrueUhdChannelName(n)) {
            val isMulti = n.contains("MULTI")
            val isHub = g.startsWith("4K|")
            val rank = when {
                isHub -> 21
                g.startsWith("NO|") -> 22
                else -> 23
            }
            return ChannelMatch(
                leagues = setOf(FootballLeague.PREMIER_LEAGUE, FootballLeague.BUNDESLIGA),
                rank = rank,
                badge = if (isMulti) "UHD • Multi-Audio" else "UHD 3840p",
                note = "Nordic 4K (Premier League & Bundesliga, no UK blackout)"
            )
        }

        return null
    }

    fun filterByLeague(snapshot: FootballPicksSnapshot, league: FootballLeague): FootballPicksSnapshot {
        if (league == FootballLeague.ALL) return snapshot
        return FootballPicksSnapshot(
            channels = snapshot.channels.filter { league in it.leagues },
            groups = snapshot.groups.filter { league in it.leagues }
        )
    }
}
