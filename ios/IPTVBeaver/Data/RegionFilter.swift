import Foundation

enum RegionTag: String, CaseIterable, Hashable, Identifiable, Sendable {
    case nl = "NL"
    case uk = "UK"
    case de = "DE"
    case es = "ES"
    case pt = "PT"

    var id: String { rawValue }
    var code: String { rawValue }
    var label: String { rawValue }

    var displayName: String {
        switch self {
        case .nl: return "Netherlands"
        case .uk: return "United Kingdom"
        case .de: return "Germany"
        case .es: return "Spain"
        case .pt: return "Portugal"
        }
    }

    var prefixes: [String] {
        switch self {
        case .nl: return ["NL"]
        case .uk: return ["UK", "GB"]
        case .de: return ["DE"]
        case .es: return ["ES"]
        case .pt: return ["PT"]
        }
    }

    var keywords: [String] {
        switch self {
        case .nl: return ["NETHERLANDS", "NEDERLAND", "HOLLAND", "DUTCH"]
        case .uk: return ["UNITED KINGDOM", "BRITISH"]
        case .de: return ["GERMANY", "GERMAN", "DEUTSCH"]
        case .es: return ["SPAIN", "SPANISH", "ESPANA", "ESPAÑA"]
        case .pt: return ["PORTUGAL", "PORTUGUESE", "PORTUGUES", "PORTUGUÊS"]
        }
    }

    static func fromCode(_ code: String) -> RegionTag? {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        return RegionTag.allCases.first { $0.code == trimmed }
    }

    static func parseCodes(_ codes: Set<String>) -> Set<RegionTag> {
        Set(codes.compactMap { fromCode($0) })
    }
}

enum RegionFilter {
    private static let delimiters: Set<Character> = ["|", ":", " ", "-", "_", "/", "]", ")", ".", "•"]

    static func matchesText(_ text: String, region: RegionTag) -> Bool {
        let raw = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.isEmpty { return false }
        let upper = raw.uppercased()

        // Strip leading decorative wrappers like "|NL|", "[DE]", "(UK)", "★ NL|"
        let stripped = String(upper.drop { !$0.isLetter && !$0.isNumber })

        for prefix in region.prefixes {
            if stripped.hasPrefix(prefix) {
                let afterPrefix = stripped.dropFirst(prefix.count)
                if afterPrefix.isEmpty || delimiters.contains(afterPrefix.first!) {
                    return true
                }
            }
            if upper.contains("|\(prefix)|") ||
                upper.contains("[\(prefix)]") ||
                upper.contains("(\(prefix))") ||
                upper.contains("| \(prefix)|") ||
                upper.contains("| \(prefix) ") ||
                upper.contains("| \(prefix):") ||
                upper.contains("|\(prefix):") ||
                upper.contains("|\(prefix) ") {
                return true
            }
        }

        for keyword in region.keywords {
            if containsWholeWord(upper, needle: keyword) {
                return true
            }
        }

        return false
    }

    static func matchesGroup(_ groupName: String, selectedRegions: Set<RegionTag>) -> Bool {
        if selectedRegions.isEmpty { return true }
        return selectedRegions.contains { matchesText(groupName, region: $0) }
    }

    static func matchesChannel(channelName: String, groupName: String, selectedRegions: Set<RegionTag>) -> Bool {
        if selectedRegions.isEmpty { return true }
        return selectedRegions.contains { region in
            matchesText(groupName, region: region) || matchesText(channelName, region: region)
        }
    }

    private static func containsWholeWord(_ haystack: String, needle: String) -> Bool {
        var searchStart = haystack.startIndex
        while let range = haystack.range(of: needle, range: searchStart..<haystack.endIndex) {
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
