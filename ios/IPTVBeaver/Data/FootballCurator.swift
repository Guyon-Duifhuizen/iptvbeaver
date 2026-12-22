import Foundation

enum FootballLeague: String, CaseIterable, Hashable, Identifiable, Sendable {
    case all = "ALL"
    case premierLeague = "PL"
    case bundesliga = "BL"
    case eredivisie = "ED"
    case laLiga = "LL"

    var id: String { rawValue }
    var key: String { rawValue }

    var label: String {
        switch self {
        case .all: return "All UHD"
        case .premierLeague: return "Premier League"
        case .bundesliga: return "Bundesliga"
        case .eredivisie: return "Eredivisie"
        case .laLiga: return "La Liga"
        }
    }
}

enum QualityBadge: String, Sendable {
    case uhd3840p = "UHD 3840p"
    case raw = "RAW"
    case hevc = "HEVC"
    case lowRes = "720p/SD"
}

enum FootballCurator {
    private static let unicodeFoldMap: [Character: Character] = [
        "ᴬ": "A", "ᴮ": "B", "ᴰ": "D", "ᴱ": "E", "ᴳ": "G", "ᴴ": "H",
        "ᴵ": "I", "ᴶ": "J", "ᴷ": "K", "ᴸ": "L", "ᴹ": "M", "ᴺ": "N",
        "ᴼ": "O", "ᴾ": "P", "ᴿ": "R", "ᵀ": "T", "ᵁ": "U", "ⱽ": "V",
        "ᵂ": "W",
        "ᵃ": "A", "ᵇ": "B", "ᶜ": "C", "ᵈ": "D", "ᵉ": "E", "ᶠ": "F",
        "ᵍ": "G", "ʰ": "H", "ⁱ": "I", "ʲ": "J", "ᵏ": "K", "ˡ": "L",
        "ᵐ": "M", "ⁿ": "N", "ᵒ": "O", "ᵖ": "P", "ʳ": "R", "ˢ": "S",
        "ᵗ": "T", "ᵘ": "U", "ᵛ": "V", "ʷ": "W", "ˣ": "X", "ʸ": "Y",
        "ᶻ": "Z",
        "ᴀ": "A", "ʙ": "B", "ᴄ": "C", "ᴅ": "D", "ᴇ": "E", "ғ": "F",
        "ꜰ": "F", "ɢ": "G", "ʜ": "H", "ɪ": "I", "ᴊ": "J", "ᴋ": "K",
        "ʟ": "L", "ᴍ": "M", "ɴ": "N", "ᴏ": "O", "ᴘ": "P", "ʀ": "R",
        "ꜱ": "S", "ᴛ": "T", "ᴜ": "U", "ᴠ": "V", "ᴡ": "W", "ʏ": "Y",
        "ᴢ": "Z",
        "⁰": "0", "¹": "1", "²": "2", "³": "3", "⁴": "4",
        "⁵": "5", "⁶": "6", "⁷": "7", "⁸": "8", "⁹": "9",
        "⁽": "(", "⁾": ")"
    ]

    static func normalize(_ raw: String) -> String {
        var result = ""
        result.reserveCapacity(raw.count)
        var lastWasSpace = true
        for ch in raw {
            if ch.isWhitespace {
                if !lastWasSpace {
                    result.append(" ")
                    lastWasSpace = true
                }
            } else {
                if let mapped = unicodeFoldMap[ch] {
                    result.append(mapped)
                } else {
                    result.append(contentsOf: String(ch).uppercased())
                }
                lastWasSpace = false
            }
        }
        if result.last == " " {
            result.removeLast()
        }
        return result
    }

    static func isDividerChannel(_ channelName: String) -> Bool {
        let t = channelName.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.hasPrefix("###") || t.hasPrefix("## ") || t.hasPrefix("---") || t.hasPrefix("===")
    }

    static func isStaleGroup(_ groupName: String) -> Bool {
        let n = normalize(groupName)
        return (n.contains("VIAPLAY PPV") && n.contains("SUPER")) ||
            n.hasPrefix("DK| VIAPLAY PPV VIP")
    }

    static func isLowQualityGroup(_ groupName: String) -> Bool {
        let n = normalize(groupName)
        return n.hasSuffix(" SD") || n.contains(" SD ") || n.contains("NETHERLANDS SD")
    }

    static func detectChannelBadge(_ channelName: String) -> QualityBadge? {
        if isDividerChannel(channelName) { return nil }
        let n = normalize(channelName)

        if n.contains("720P") || n.contains("(MOBIL)") || n.contains("(MOBILE)") ||
            n.hasSuffix(" SD") || n.contains(" SD ") {
            return .lowRes
        }

        if isTrueUhdChannelName(n) {
            return .uhd3840p
        }

        if n.contains("RAW") || n.contains("50FPS") || n.contains("50 FPS") ||
            n.contains("60FPS") || n.contains("60 FPS") || n.contains("(SAT)") ||
            n.contains("(KABEL)") {
            return .raw
        }

        if n.contains("HEVC") {
            return .hevc
        }

        return nil
    }

    static func isTrueUhdChannelName(_ normalized: String) -> Bool {
        if normalized.contains("3840") { return true }
        if normalized.contains("UHD") { return true }
        if normalized.contains("HDR") { return true }
        if normalized.contains("TNT") && normalized.contains("ULTIMATE") { return true }
        return false
    }
}
