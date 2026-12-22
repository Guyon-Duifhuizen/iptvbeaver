import Foundation

enum FuzzyMatcher {
    static func normalizeForSearch(_ raw: String) -> String {
        if raw.isEmpty { return "" }
        let folded = FootballCurator.normalize(raw)
        let stripped = folded.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX"))
            .uppercased()

        var out = ""
        out.reserveCapacity(stripped.count)
        var lastWasSpace = true
        for ch in stripped {
            if ch.isLetter || ch.isNumber {
                out.append(ch)
                lastWasSpace = false
            } else {
                if !lastWasSpace {
                    out.append(" ")
                    lastWasSpace = true
                }
            }
        }
        if out.last == " " {
            out.removeLast()
        }
        return out
    }

    static func buildSqlAnchors(_ query: String) -> [String] {
        let norm = normalizeForSearch(query)
        if norm.isEmpty { return [] }
        let tokens = norm.split(separator: " ").map(String.init)
        var anchors: [String] = []
        var seen = Set<String>()

        for token in tokens {
            let anchor = token.count <= 3 ? token : String(token.prefix(3))
            if seen.insert(anchor).inserted {
                anchors.append(anchor)
            }
            if anchors.count >= 4 { break }
        }
        return anchors
    }

    static func buildFallbackSqlAnchors(_ query: String) -> [String] {
        let norm = normalizeForSearch(query)
        if norm.isEmpty { return [] }
        let tokens = norm.split(separator: " ").map(String.init)
        var anchors: [String] = []
        var seen = Set<String>()

        for token in tokens {
            let anchor: String
            if token.count <= 3 {
                anchor = token
            } else if token.count == 4 {
                anchor = String(token.prefix(2))
            } else {
                anchor = String(token.prefix(3))
            }
            if seen.insert(anchor).inserted {
                anchors.append(anchor)
            }
            if anchors.count >= 4 { return anchors }
        }

        for token in tokens {
            if token.count >= 4 {
                let tailLen = token.count == 4 ? 2 : 3
                let tail = String(token.suffix(tailLen))
                if seen.insert(tail).inserted {
                    anchors.append(tail)
                }
                if anchors.count >= 4 { return anchors }
            }
            if token.count >= 6 {
                let mid = token.count / 2 - 1
                let start = token.index(token.startIndex, offsetBy: mid)
                let end = token.index(start, offsetBy: 3)
                let slice = String(token[start..<end])
                if seen.insert(slice).inserted {
                    anchors.append(slice)
                }
                if anchors.count >= 4 { return anchors }
            }
        }
        return Array(anchors.prefix(4))
    }

    static func score(query: String, candidate: String) -> Int? {
        let normQuery = normalizeForSearch(query)
        if normQuery.isEmpty { return 1 }
        let normCandidate = normalizeForSearch(candidate)
        if normCandidate.isEmpty { return nil }

        let queryTokens = normQuery.split(separator: " ").map(String.init)
        if queryTokens.isEmpty { return 1 }
        let candidateWords = normCandidate.split(separator: " ").map(String.init)

        var totalScore = 0
        if let fullRange = normCandidate.range(of: normQuery) {
            totalScore += (fullRange.lowerBound == normCandidate.startIndex) ? 200 : 140
        }

        let compactCandidate = normCandidate.replacingOccurrences(of: " ", with: "")
        let compactChars = Array(compactCandidate)

        for token in queryTokens {
            guard let tokenScore = scoreToken(
                token: token,
                normCandidate: normCandidate,
                compactCandidate: compactCandidate,
                compactChars: compactChars,
                candidateWords: candidateWords
            ) else {
                return nil
            }
            totalScore += tokenScore
        }

        totalScore -= min(normCandidate.count / 10, 20)
        return max(totalScore, 1)
    }

    static func scoreChannel(query: String, channelName: String, groupName: String) -> Int? {
        if let nameScore = score(query: query, candidate: channelName) {
            return nameScore + 40
        }
        return score(query: query, candidate: "\(channelName) \(groupName)")
    }

    private static func scoreToken(
        token: String,
        normCandidate: String,
        compactCandidate: String,
        compactChars: [Character],
        candidateWords: [String]
    ) -> Int? {
        if candidateWords.contains(where: { $0 == token }) { return 100 }
        if candidateWords.contains(where: { $0.hasPrefix(token) }) { return 80 }
        if normCandidate.contains(token) { return 65 }
        if token.count >= 3 && compactCandidate.contains(token) { return 55 }

        if token.count >= 4 {
            let maxEdits = token.count >= 7 ? 2 : 1
            let tokenChars = Array(token)
            var bestDist = Int.max

            for word in candidateWords {
                let wordChars = Array(word)
                if abs(wordChars.count - tokenChars.count) <= maxEdits {
                    let d = damerauLevenshtein(tokenChars, wordChars, maxDistance: maxEdits)
                    if d < bestDist { bestDist = d }
                } else if wordChars.count > tokenChars.count {
                    let minLen = max(tokenChars.count - 1, 3)
                    let maxLen = min(tokenChars.count + 1, wordChars.count)
                    if minLen <= maxLen {
                        for prefixLen in minLen...maxLen {
                            let d = damerauLevenshtein(tokenChars, Array(wordChars.prefix(prefixLen)), maxDistance: maxEdits)
                            if d < bestDist { bestDist = d }
                            if bestDist == 1 { break }
                        }
                    }
                }
                if bestDist == 1 { break }
            }
            if bestDist <= maxEdits {
                return 45 - bestDist * 10
            }
        }

        if token.count >= 3 {
            if let sub = subsequenceScore(Array(token), haystack: compactChars) {
                return sub
            }
        }

        return nil
    }

    private static func subsequenceScore(_ needle: [Character], haystack: [Character]) -> Int? {
        if needle.count > haystack.count || needle.isEmpty { return nil }
        let maxSpan = needle.count * 2 + 2
        var bestSpan = Int.max

        for startIdx in 0..<haystack.count where haystack[startIdx] == needle[0] {
            var hi = startIdx + 1
            var ni = 1
            while ni < needle.count && hi < haystack.count {
                if haystack[hi] == needle[ni] {
                    ni += 1
                }
                hi += 1
                if hi - startIdx > maxSpan { break }
            }
            if ni == needle.count {
                let span = hi - startIdx
                if span < bestSpan { bestSpan = span }
            }
        }

        if bestSpan <= maxSpan {
            return max(30 - (bestSpan - needle.count), 10)
        }
        return nil
    }

    private static func damerauLevenshtein(_ a: [Character], _ b: [Character], maxDistance: Int) -> Int {
        let m = a.count
        let n = b.count
        if abs(m - n) > maxDistance { return maxDistance + 1 }
        if m == 0 { return n }
        if n == 0 { return m }

        var d = Array(repeating: Array(repeating: 0, count: n + 1), count: m + 1)
        for i in 0...m { d[i][0] = i }
        for j in 0...n { d[0][j] = j }

        for i in 1...m {
            var rowMin = Int.max
            for j in 1...n {
                let cost = (a[i - 1] == b[j - 1]) ? 0 : 1
                var best = min(
                    d[i - 1][j] + 1,
                    d[i][j - 1] + 1,
                    d[i - 1][j - 1] + cost
                )
                if i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1] {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
                if best < rowMin { rowMin = best }
            }
            if rowMin > maxDistance { return maxDistance + 1 }
        }
        return d[m][n]
    }
}
