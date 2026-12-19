package com.streamcast.iptv.data

/**
 * Quick filter matching & ranking for 4K / UHD quality and major European football leagues
 * (Premier League, Bundesliga, Eredivisie, La Liga) across both Groups and Channels tabs.
 * Uses [FootballCurator.normalize] so Unicode superscript/small-cap labels match reliably.
 */
object QuickFilter {

    val QUICK_LEAGUES: List<FootballLeague> = listOf(
        FootballLeague.PREMIER_LEAGUE,
        FootballLeague.BUNDESLIGA,
        FootballLeague.EREDIVISIE,
        FootballLeague.LA_LIGA
    )

    private val nonFootballSportsTokens = listOf(
        "F1", "FORMULA 1", "FORMULA ONE", "GOLF", "CRICKET", "DARTS", "TENNIS",
        "RUGBY", "BOXING", "NBA", "NFL", "NHL", "MLB", "UFC", "MMA", "MOTOGP",
        "MOTO GP", "MOTORSPORT", "RACING", "CYCLING", "SNOOKER", "BALONCESTO",
        "BASKET", "HOCKEY", "HANDBALL", "VOLLEYBALL", "WWE", "WRESTLING", "DOCU",
        "NEWS", "TRANSFER"
    )

    fun is4kGroup(groupName: String): Boolean {
        val n = FootballCurator.normalize(groupName)
        if (n.isEmpty()) return false
        return n.contains("3840") ||
            n.contains("2160") ||
            n.contains("UHD") ||
            containsToken(n, "4K") ||
            n.startsWith("4K|") ||
            n.startsWith("4K:")
    }

    fun is4kChannel(channelName: String, groupName: String): Boolean {
        if (FootballCurator.isDividerChannel(channelName)) return false
        val n = FootballCurator.normalize(channelName)
        if (n.isEmpty()) return false
        if (isLowRes(n)) return false

        if (n.contains("3840") ||
            n.contains("2160") ||
            n.contains("UHD") ||
            n.contains("HDR") ||
            containsToken(n, "4K") ||
            n.startsWith("4K:") ||
            n.startsWith("4K|") ||
            (n.contains("TNT") && n.contains("ULTIMATE"))
        ) {
            return true
        }

        val g = FootballCurator.normalize(groupName)
        return g.startsWith("4K|") ||
            g.contains("3840") ||
            g.contains("2160") ||
            (g.contains("UHD") && !g.contains("HD/4K"))
    }

    fun matchesGroup(
        groupName: String,
        only4k: Boolean,
        selectedLeagues: Set<FootballLeague>
    ): Boolean {
        if (only4k && !is4kGroup(groupName)) return false
        if (selectedLeagues.isEmpty()) return true
        if (FootballCurator.isStaleGroup(groupName)) return false
        return selectedLeagues.any { matchesGroupForLeague(groupName, it) }
    }

    fun matchesChannel(
        channelName: String,
        groupName: String,
        only4k: Boolean,
        selectedLeagues: Set<FootballLeague>
    ): Boolean {
        if (only4k && !is4kChannel(channelName, groupName)) return false
        if (selectedLeagues.isEmpty()) return true
        if (FootballCurator.isDividerChannel(channelName)) return false
        if (FootballCurator.isStaleGroup(groupName)) return false
        return selectedLeagues.any { matchesChannelForLeague(channelName, groupName, it) }
    }

    fun matchesGroupForLeague(groupName: String, league: FootballLeague): Boolean {
        if (league == FootballLeague.ALL) return true
        if (FootballCurator.isStaleGroup(groupName)) return false
        val n = FootballCurator.normalize(groupName)
        if (n.isEmpty()) return false

        // All-in-one 4K live sports hub carries all 4 leagues
        val is4kSportsHub = n.startsWith("4K|") &&
            (n.contains("UHD") || n.contains("3840") || n.contains("SPORT")) &&
            !n.contains("RELAX") &&
            !n.contains("MOVIE") &&
            !n.contains("VOD") &&
            !n.contains("CINEMA")
        if (is4kSportsHub) return true

        return when (league) {
            FootballLeague.ALL -> true

            FootballLeague.PREMIER_LEAGUE -> {
                n.contains("PREMIER LEAGUE") ||
                    containsToken(n, "EPL") ||
                    n.contains("HUB PREMIER") ||
                    n.contains("NOW TV SPORT") ||
                    n.contains("TNT SPORT") ||
                    n.contains("BT SPORT") ||
                    n.startsWith("UK| SPORT") ||
                    n.startsWith("UK| FOOTBALL") ||
                    (n.startsWith("UK| SKY") && n.contains("SPORT")) ||
                    (n.startsWith("IE| SKY") && n.contains("SPORT")) ||
                    n == "NL| VIAPLAY PPV" ||
                    n == "NL| VIAPLAY PPV VIP" ||
                    n.startsWith("NL| TELE2 SPORT") ||
                    n.startsWith("DE| SPORT HD/4K") ||
                    n.startsWith("DE| WOW SPORT") ||
                    n.startsWith("NO| NORWAY ULTRA RAW") ||
                    n.startsWith("SE| SWEDEN ULTRA RAW")
            }

            FootballLeague.BUNDESLIGA -> {
                n.contains("BUNDESLIGA") ||
                    n.startsWith("DE| SPORT") ||
                    n.startsWith("DE| SKY SPORT") ||
                    n.startsWith("DE| DAZN") ||
                    n.startsWith("DE| WOW SPORT") ||
                    n.startsWith("AT| SKY SPORT") ||
                    n.startsWith("CH| BLUE SPORT") ||
                    n == "NL| VIAPLAY PPV" ||
                    n == "NL| VIAPLAY PPV VIP" ||
                    n.startsWith("NL| TELE2 SPORT") ||
                    n.startsWith("NO| NORWAY ULTRA RAW") ||
                    n.startsWith("SE| SWEDEN ULTRA RAW")
            }

            FootballLeague.EREDIVISIE -> {
                n.contains("EREDIVISIE") ||
                    n.startsWith("NL| SPORT") ||
                    n.startsWith("NL| ESPN") ||
                    n.startsWith("NL| TELE2 SPORT") ||
                    n.startsWith("NL| CANAL+ ONLINE SPORT") ||
                    n.startsWith("NL| ZIGGO") ||
                    n.startsWith("NL| VOETBAL") ||
                    (n.contains("NETHERLANDS") && n.contains("SPORT"))
            }

            FootballLeague.LA_LIGA -> {
                n.contains("LALIGA") ||
                    n.contains("LA LIGA") ||
                    n.startsWith("ES| DEPORTES") ||
                    n.startsWith("ES| FUTBOL") ||
                    n.startsWith("ES| FÚTBOL") ||
                    n.startsWith("ES| DAZN") ||
                    n.startsWith("ES| SPORT") ||
                    (n.startsWith("ES| MOVISTAR") && (n.contains("DEPORT") || n.contains("LALIGA") || n.contains("LA LIGA") || n.contains("SPORT") || n.contains("FUTBOL"))) ||
                    n.startsWith("NL| SPORT") ||
                    n.startsWith("NL| ZIGGO") ||
                    n.startsWith("PL| ELEVEN") ||
                    n.startsWith("PT| ELEVEN") ||
                    n.startsWith("PT| DAZN") ||
                    n.startsWith("UK| PREMIER SPORT")
            }
        }
    }

    fun matchesChannelForLeague(
        channelName: String,
        groupName: String,
        league: FootballLeague
    ): Boolean {
        if (league == FootballLeague.ALL) return true
        if (FootballCurator.isDividerChannel(channelName)) return false
        if (FootballCurator.isStaleGroup(groupName)) return false

        val n = FootballCurator.normalize(channelName)
        val g = FootballCurator.normalize(groupName)
        if (n.isEmpty()) return false
        if (hasNonFootballSport(n)) return false

        return when (league) {
            FootballLeague.ALL -> true

            FootballLeague.PREMIER_LEAGUE -> {
                n.contains("PREMIER LEAGUE") ||
                    containsToken(n, "EPL") ||
                    n.contains("HUB PREMIER") ||
                    n.contains("NOW SPORTS PREMIER") ||
                    n.contains("SKY SPORTS MAIN EVENT") ||
                    n.contains("SKY SPORTS PREMIER") ||
                    n.contains("SKY SPORT PREMIER") ||
                    n.contains("SKY SPORTS FOOTBALL") ||
                    n.contains("TNT SPORT") ||
                    n.contains("BT SPORT") ||
                    (n.contains("V SPORT") && (n.contains("PREMIER") || n.contains("ULTRA") || n.contains("FOOTBALL") || n.contains("UHD") || n.contains("4K") || n.contains("V SPORT+"))) ||
                    (n.contains("VIAPLAY") && (g.startsWith("NL|") || g.startsWith("UK|") || g.startsWith("NO|") || g.startsWith("SE|") || g.startsWith("DK|") || n.startsWith("NL:"))) ||
                    n.contains("OPTUS SPORT") ||
                    (n.contains("PEACOCK") && n.contains("PREMIER")) ||
                    g.contains("PREMIER LEAGUE") ||
                    g.contains("HUB PREMIER") ||
                    (g.startsWith("UK|") && (g.contains("NOW TV SPORT") || g.contains("TNT SPORT"))) ||
                    (g.startsWith("DE|") && n.contains("SKY SPORT") && (n.contains("PREMIER") || n.contains("UHD") || n.contains("3840")))
            }

            FootballLeague.BUNDESLIGA -> {
                n.contains("BUNDESLIGA") ||
                    g.contains("BUNDESLIGA") ||
                    ((g.startsWith("DE|") || g.startsWith("AT|") || n.startsWith("DE:")) && (
                        (n.contains("SKY SPORT") && (n.contains("UHD") || n.contains("3840") || n.contains("TOP EVENT"))) ||
                            n.contains("DAZN 1") ||
                            n.contains("DAZN 2") ||
                            n.contains("PROSIEBENSAT.1 UHD") ||
                            n.contains("RTL UHD")
                        )) ||
                    g.startsWith("CH| BLUE SPORT") ||
                    n.contains("BLUE SPORT") ||
                    (n.contains("V SPORT") && (n.contains("ULTRA") || n.contains("FOOTBALL") || n.contains("UHD") || n.contains("4K"))) ||
                    (n.contains("VIAPLAY") && (g.startsWith("NL|") || g.startsWith("NO|") || g.startsWith("SE|") || g.startsWith("DK|") || n.startsWith("NL:"))) ||
                    (n.contains("ELEVEN SPORTS 1") && (g.startsWith("4K|") || g.startsWith("PL|")))
            }

            FootballLeague.EREDIVISIE -> {
                n.contains("EREDIVISIE") ||
                    g.contains("EREDIVISIE") ||
                    (n.contains("ESPN") && (g.startsWith("NL|") || g.startsWith("4K|") || n.startsWith("NL:") || n.startsWith("NL|") || n.startsWith("4K:")) && !n.contains("DEPORTES") && !n.contains("US:")) ||
                    n.contains("ZIGGO SPORT") ||
                    (n.contains("NPO 1") && (n.contains("UHD") || n.contains("3840"))) ||
                    ((g.startsWith("NL| TELE2 SPORT") || g.startsWith("NL| CANAL+ ONLINE SPORT")) && (n.contains("ESPN") || n.contains("ZIGGO")))
            }

            FootballLeague.LA_LIGA -> {
                n.contains("LALIGA") ||
                    n.contains("LA LIGA") ||
                    g.contains("LALIGA") ||
                    g.contains("LA LIGA") ||
                    (n.contains("MOVISTAR") && (n.contains("DEPORTES") || n.contains("CAMPEONES") || n.contains("LALIGA") || n.contains("LA LIGA"))) ||
                    (n.contains("DAZN") && (g.startsWith("ES|") || g.startsWith("PT|") || n.startsWith("ES:") || n.contains("LALIGA") || n.contains("LA LIGA"))) ||
                    n.contains("ZIGGO SPORT") ||
                    n.contains("ELEVEN SPORTS") ||
                    (n.contains("ELEVEN") && (g.startsWith("4K|") || g.startsWith("PL|") || g.startsWith("PT|"))) ||
                    (n.contains("PREMIER SPORTS") && (g.startsWith("UK|") || g.startsWith("IE|") || n.startsWith("UK:"))) ||
                    (n.contains("BEIN SPORTS") && (n.contains("LALIGA") || n.contains("LA LIGA")))
            }
        }
    }

    /**
     * Higher score = surfaces first when browsing with 4K or League quick filters active.
     */
    fun channelQualityPriority(channelName: String, groupName: String): Int {
        val n = FootballCurator.normalize(channelName)
        val g = FootballCurator.normalize(groupName)
        var score = 0
        if (n.contains("3840") || n.contains("2160") || n.contains("UHD")) score += 40
        if (containsToken(n, "4K") || n.startsWith("4K:") || g.startsWith("4K|")) score += 25
        if (n.contains("HDR")) score += 10
        if (n.contains("RAW") || n.contains("50FPS") || n.contains("60FPS")) score += 15
        if (n.contains("FHD") || n.contains("1080")) score += 6
        if (isLowRes(n)) score -= 30
        return score
    }

    fun groupPriority(groupName: String): Int {
        val n = FootballCurator.normalize(groupName)
        return when {
            n.startsWith("4K|") && !n.contains("RELAX") -> 100
            n.contains("3840") || n.contains("UHD") -> 80
            containsToken(n, "4K") -> 60
            n.contains("RAW") -> 40
            else -> 0
        }
    }

    private fun isLowRes(normalized: String): Boolean {
        return normalized.contains("720P") ||
            normalized.contains("(MOBIL)") ||
            normalized.contains("(MOBILE)") ||
            normalized.endsWith(" SD") ||
            normalized.contains(" SD ")
    }

    private fun hasNonFootballSport(normalized: String): Boolean {
        return nonFootballSportsTokens.any { token -> containsToken(normalized, token) }
    }

    private fun containsToken(haystack: String, token: String): Boolean {
        var idx = haystack.indexOf(token)
        while (idx >= 0) {
            val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val afterIdx = idx + token.length
            val afterOk = afterIdx == haystack.length || !haystack[afterIdx].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            idx = haystack.indexOf(token, idx + 1)
        }
        return false
    }
}
