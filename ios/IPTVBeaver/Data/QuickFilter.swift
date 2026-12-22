import Foundation

enum QuickFilter {
    static let quickLeagues: [FootballLeague] = [
        .premierLeague,
        .bundesliga,
        .eredivisie,
        .laLiga
    ]

    private static let nonFootballSportsTokens: [String] = [
        "F1", "FORMULA 1", "FORMULA ONE", "GOLF", "CRICKET", "DARTS", "TENNIS",
        "RUGBY", "BOXING", "NBA", "NFL", "NHL", "MLB", "UFC", "MMA", "MOTOGP",
        "MOTO GP", "MOTORSPORT", "RACING", "CYCLING", "SNOOKER", "BALONCESTO",
        "BASKET", "HOCKEY", "HANDBALL", "VOLLEYBALL", "WWE", "WRESTLING", "DOCU",
        "NEWS", "TRANSFER"
    ]

    static func is4kGroup(_ groupName: String) -> Bool {
        let n = FootballCurator.normalize(groupName)
        if n.isEmpty { return false }
        return n.contains("3840") ||
            n.contains("2160") ||
            n.contains("UHD") ||
            containsToken(n, token: "4K") ||
            n.hasPrefix("4K|") ||
            n.hasPrefix("4K:")
    }

    static func is4kChannel(channelName: String, groupName: String) -> Bool {
        if FootballCurator.isDividerChannel(channelName) { return false }
        let n = FootballCurator.normalize(channelName)
        if n.isEmpty { return false }
        if isLowRes(n) { return false }

        if n.contains("3840") ||
            n.contains("2160") ||
            n.contains("UHD") ||
            n.contains("HDR") ||
            containsToken(n, token: "4K") ||
            n.hasPrefix("4K:") ||
            n.hasPrefix("4K|") ||
            (n.contains("TNT") && n.contains("ULTIMATE")) {
            return true
        }

        let g = FootballCurator.normalize(groupName)
        return g.hasPrefix("4K|") ||
            g.contains("3840") ||
            g.contains("2160") ||
            (g.contains("UHD") && !g.contains("HD/4K"))
    }

    static func matchesGroup(
        _ groupName: String,
        only4k: Bool,
        selectedLeagues: Set<FootballLeague>
    ) -> Bool {
        if only4k && !is4kGroup(groupName) { return false }
        if selectedLeagues.isEmpty { return true }
        if FootballCurator.isStaleGroup(groupName) { return false }
        return selectedLeagues.contains { matchesGroupForLeague(groupName, league: $0) }
    }

    static func matchesChannel(
        channelName: String,
        groupName: String,
        only4k: Bool,
        selectedLeagues: Set<FootballLeague>
    ) -> Bool {
        if only4k && !is4kChannel(channelName: channelName, groupName: groupName) { return false }
        if selectedLeagues.isEmpty { return true }
        if FootballCurator.isDividerChannel(channelName) { return false }
        if FootballCurator.isStaleGroup(groupName) { return false }
        return selectedLeagues.contains { matchesChannelForLeague(channelName: channelName, groupName: groupName, league: $0) }
    }

    static func matchesGroupForLeague(_ groupName: String, league: FootballLeague) -> Bool {
        if league == .all { return true }
        if FootballCurator.isStaleGroup(groupName) { return false }
        let n = FootballCurator.normalize(groupName)
        if n.isEmpty { return false }

        let is4kSportsHub = n.hasPrefix("4K|") &&
            (n.contains("UHD") || n.contains("3840") || n.contains("SPORT")) &&
            !n.contains("RELAX") &&
            !n.contains("MOVIE") &&
            !n.contains("VOD") &&
            !n.contains("CINEMA")
        if is4kSportsHub { return true }

        switch league {
        case .all:
            return true
        case .premierLeague:
            return n.contains("PREMIER LEAGUE") ||
                containsToken(n, token: "EPL") ||
                n.contains("HUB PREMIER") ||
                n.contains("NOW TV SPORT") ||
                n.contains("TNT SPORT") ||
                n.contains("BT SPORT") ||
                n.hasPrefix("UK| SPORT") ||
                n.hasPrefix("UK| FOOTBALL") ||
                (n.hasPrefix("UK| SKY") && n.contains("SPORT")) ||
                (n.hasPrefix("IE| SKY") && n.contains("SPORT")) ||
                n == "NL| VIAPLAY PPV" ||
                n == "NL| VIAPLAY PPV VIP" ||
                n.hasPrefix("NL| TELE2 SPORT") ||
                n.hasPrefix("DE| SPORT HD/4K") ||
                n.hasPrefix("DE| WOW SPORT") ||
                n.hasPrefix("NO| NORWAY ULTRA RAW") ||
                n.hasPrefix("SE| SWEDEN ULTRA RAW")
        case .bundesliga:
            return n.contains("BUNDESLIGA") ||
                n.hasPrefix("DE| SPORT") ||
                n.hasPrefix("DE| SKY SPORT") ||
                n.hasPrefix("DE| DAZN") ||
                n.hasPrefix("DE| WOW SPORT") ||
                n.hasPrefix("AT| SKY SPORT") ||
                n.hasPrefix("CH| BLUE SPORT") ||
                n == "NL| VIAPLAY PPV" ||
                n == "NL| VIAPLAY PPV VIP" ||
                n.hasPrefix("NL| TELE2 SPORT") ||
                n.hasPrefix("NO| NORWAY ULTRA RAW") ||
                n.hasPrefix("SE| SWEDEN ULTRA RAW")
        case .eredivisie:
            return n.contains("EREDIVISIE") ||
                n.hasPrefix("NL| SPORT") ||
                n.hasPrefix("NL| ESPN") ||
                n.hasPrefix("NL| TELE2 SPORT") ||
                n.hasPrefix("NL| CANAL+ ONLINE SPORT") ||
                n.hasPrefix("NL| ZIGGO") ||
                n.hasPrefix("NL| VOETBAL") ||
                (n.contains("NETHERLANDS") && n.contains("SPORT"))
        case .laLiga:
            return n.contains("LALIGA") ||
                n.contains("LA LIGA") ||
                n.hasPrefix("ES| DEPORTES") ||
                n.hasPrefix("ES| FUTBOL") ||
                n.hasPrefix("ES| FÚTBOL") ||
                n.hasPrefix("ES| DAZN") ||
                n.hasPrefix("ES| SPORT") ||
                (n.hasPrefix("ES| MOVISTAR") && (n.contains("DEPORT") || n.contains("LALIGA") || n.contains("LA LIGA") || n.contains("SPORT") || n.contains("FUTBOL"))) ||
                n.hasPrefix("NL| SPORT") ||
                n.hasPrefix("NL| ZIGGO") ||
                n.hasPrefix("PL| ELEVEN") ||
                n.hasPrefix("PT| ELEVEN") ||
                n.hasPrefix("PT| DAZN") ||
                n.hasPrefix("UK| PREMIER SPORT")
        }
    }

    static func matchesChannelForLeague(
        channelName: String,
        groupName: String,
        league: FootballLeague
    ) -> Bool {
        if league == .all { return true }
        if FootballCurator.isDividerChannel(channelName) { return false }
        if FootballCurator.isStaleGroup(groupName) { return false }

        let n = FootballCurator.normalize(channelName)
        let g = FootballCurator.normalize(groupName)
        if n.isEmpty { return false }
        if hasNonFootballSport(n) { return false }

        switch league {
        case .all:
            return true
        case .premierLeague:
            return n.contains("PREMIER LEAGUE") ||
                containsToken(n, token: "EPL") ||
                n.contains("HUB PREMIER") ||
                n.contains("NOW SPORTS PREMIER") ||
                n.contains("SKY SPORTS MAIN EVENT") ||
                n.contains("SKY SPORTS PREMIER") ||
                n.contains("SKY SPORT PREMIER") ||
                n.contains("SKY SPORTS FOOTBALL") ||
                n.contains("TNT SPORT") ||
                n.contains("BT SPORT") ||
                (n.contains("V SPORT") && (n.contains("PREMIER") || n.contains("ULTRA") || n.contains("FOOTBALL") || n.contains("UHD") || n.contains("4K") || n.contains("V SPORT+"))) ||
                (n.contains("VIAPLAY") && (g.hasPrefix("NL|") || g.hasPrefix("UK|") || g.hasPrefix("NO|") || g.hasPrefix("SE|") || g.hasPrefix("DK|") || n.hasPrefix("NL:"))) ||
                n.contains("OPTUS SPORT") ||
                (n.contains("PEACOCK") && n.contains("PREMIER")) ||
                g.contains("PREMIER LEAGUE") ||
                g.contains("HUB PREMIER") ||
                (g.hasPrefix("UK|") && (g.contains("NOW TV SPORT") || g.contains("TNT SPORT"))) ||
                (g.hasPrefix("DE|") && n.contains("SKY SPORT") && (n.contains("PREMIER") || n.contains("UHD") || n.contains("3840")))
        case .bundesliga:
            return n.contains("BUNDESLIGA") ||
                g.contains("BUNDESLIGA") ||
                ((g.hasPrefix("DE|") || g.hasPrefix("AT|") || n.hasPrefix("DE:")) && (
                    (n.contains("SKY SPORT") && (n.contains("UHD") || n.contains("3840") || n.contains("TOP EVENT"))) ||
                        n.contains("DAZN 1") ||
                        n.contains("DAZN 2") ||
                        n.contains("PROSIEBENSAT.1 UHD") ||
                        n.contains("RTL UHD")
                )) ||
                g.hasPrefix("CH| BLUE SPORT") ||
                n.contains("BLUE SPORT") ||
                (n.contains("V SPORT") && (n.contains("ULTRA") || n.contains("FOOTBALL") || n.contains("UHD") || n.contains("4K"))) ||
                (n.contains("VIAPLAY") && (g.hasPrefix("NL|") || g.hasPrefix("NO|") || g.hasPrefix("SE|") || g.hasPrefix("DK|") || n.hasPrefix("NL:"))) ||
                (n.contains("ELEVEN SPORTS 1") && (g.hasPrefix("4K|") || g.hasPrefix("PL|")))
        case .eredivisie:
            return n.contains("EREDIVISIE") ||
                g.contains("EREDIVISIE") ||
                (n.contains("ESPN") && (g.hasPrefix("NL|") || g.hasPrefix("4K|") || n.hasPrefix("NL:") || n.hasPrefix("NL|") || n.hasPrefix("4K:")) && !n.contains("DEPORTES") && !n.contains("US:")) ||
                n.contains("ZIGGO SPORT") ||
                (n.contains("NPO 1") && (n.contains("UHD") || n.contains("3840"))) ||
                ((g.hasPrefix("NL| TELE2 SPORT") || g.hasPrefix("NL| CANAL+ ONLINE SPORT")) && (n.contains("ESPN") || n.contains("ZIGGO")))
        case .laLiga:
            return n.contains("LALIGA") ||
                n.contains("LA LIGA") ||
                g.contains("LALIGA") ||
                g.contains("LA LIGA") ||
                (n.contains("MOVISTAR") && (n.contains("DEPORTES") || n.contains("CAMPEONES") || n.contains("LALIGA") || n.contains("LA LIGA"))) ||
                (n.contains("DAZN") && (g.hasPrefix("ES|") || g.hasPrefix("PT|") || n.hasPrefix("ES:") || n.contains("LALIGA") || n.contains("LA LIGA"))) ||
                n.contains("ZIGGO SPORT") ||
                n.contains("ELEVEN SPORTS") ||
                (n.contains("ELEVEN") && (g.hasPrefix("4K|") || g.hasPrefix("PL|") || g.hasPrefix("PT|"))) ||
                (n.contains("PREMIER SPORTS") && (g.hasPrefix("UK|") || g.hasPrefix("IE|") || n.hasPrefix("UK:"))) ||
                (n.contains("BEIN SPORTS") && (n.contains("LALIGA") || n.contains("LA LIGA")))
        }
    }

    static func channelQualityPriority(channelName: String, groupName: String) -> Int {
        let n = FootballCurator.normalize(channelName)
        let g = FootballCurator.normalize(groupName)
        var score = 0
        if n.contains("3840") || n.contains("2160") || n.contains("UHD") { score += 40 }
        if containsToken(n, token: "4K") || n.hasPrefix("4K:") || g.hasPrefix("4K|") { score += 25 }
        if n.contains("HDR") { score += 10 }
        if n.contains("RAW") || n.contains("50FPS") || n.contains("60FPS") { score += 15 }
        if n.contains("FHD") || n.contains("1080") { score += 6 }
        if isLowRes(n) { score -= 30 }
        return score
    }

    static func groupPriority(_ groupName: String) -> Int {
        let n = FootballCurator.normalize(groupName)
        if n.hasPrefix("4K|") && !n.contains("RELAX") { return 100 }
        if n.contains("3840") || n.contains("UHD") { return 80 }
        if containsToken(n, token: "4K") { return 60 }
        if n.contains("RAW") { return 40 }
        return 0
    }

    private static func isLowRes(_ normalized: String) -> Bool {
        normalized.contains("720P") ||
            normalized.contains("(MOBIL)") ||
            normalized.contains("(MOBILE)") ||
            normalized.hasSuffix(" SD") ||
            normalized.contains(" SD ")
    }

    private static func hasNonFootballSport(_ normalized: String) -> Bool {
        nonFootballSportsTokens.contains { containsToken(normalized, token: $0) }
    }

    private static func containsToken(_ haystack: String, token: String) -> Bool {
        var searchStart = haystack.startIndex
        while let range = haystack.range(of: token, range: searchStart..<haystack.endIndex) {
            let beforeOk: Bool
            if range.lowerBound == haystack.startIndex {
                beforeOk = true
            } else {
                let prev = haystack[haystack.index(before: range.lowerBound)]
                beforeOk = !prev.isLetter && !prev.isNumber
            }
            let afterOk: Bool
            if range.upperBound == haystack.endIndex {
                afterOk = true
            } else {
                let next = haystack[range.upperBound]
                afterOk = !next.isLetter && !next.isNumber
            }
            if beforeOk && afterOk { return true }
            searchStart = haystack.index(after: range.lowerBound)
        }
        return false
    }
}
