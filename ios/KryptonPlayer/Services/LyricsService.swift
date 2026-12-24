import Foundation

struct LyricLine: Identifiable, Hashable {
    let id: Int
    let timeSeconds: Double
    let text: String
}

/// Live synced lyrics client backed by LRCLIB (free, no API key required).
actor LyricsService {
    static let shared = LyricsService()

    func searchSyncedLyrics(trackTitle: String, artist: String = "") async throws -> [LyricLine] {
        let q = trackTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return [] }
        var components = URLComponents(string: "https://lrclib.net/api/search")!
        components.queryItems = [
            URLQueryItem(name: "q", value: artist.isEmpty ? q : "\(artist) \(q)"),
        ]
        guard let url = components.url else { return [] }
        let (data, response) = try await URLSession.shared.data(from: url)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            return []
        }
        let items = try JSONDecoder().decode([LRCLibEntry].self, from: data)
        if let synced = items.first(where: { !($0.syncedLyrics ?? "").isEmpty })?.syncedLyrics {
            return parseLRC(synced)
        }
        if let plain = items.first(where: { !($0.plainLyrics ?? "").isEmpty })?.plainLyrics {
            return plain
                .components(separatedBy: .newlines)
                .enumerated()
                .map { LyricLine(id: $0.offset, timeSeconds: Double($0.offset) * 3.0, text: $0.element) }
        }
        return []
    }

    func parseLRC(_ raw: String) -> [LyricLine] {
        let pattern = #"\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\](.*)"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        var result: [LyricLine] = []
        let lines = raw.components(separatedBy: .newlines)
        for line in lines {
            let range = NSRange(line.startIndex..., in: line)
            guard let match = regex.firstMatch(in: line, range: range),
                  let minRange = Range(match.range(at: 1), in: line),
                  let secRange = Range(match.range(at: 2), in: line),
                  let textRange = Range(match.range(at: 4), in: line) else {
                continue
            }
            let minutes = Double(line[minRange]) ?? 0
            let seconds = Double(line[secRange]) ?? 0
            let frac: Double
            if let fRange = Range(match.range(at: 3), in: line) {
                let rawFrac = String(line[fRange])
                let div = pow(10.0, Double(rawFrac.count))
                frac = (Double(rawFrac) ?? 0) / div
            } else {
                frac = 0
            }
            let text = line[textRange].trimmingCharacters(in: .whitespaces)
            guard !text.isEmpty else { continue }
            result.append(LyricLine(id: result.count, timeSeconds: minutes * 60 + seconds + frac, text: text))
        }
        return result.sorted { $0.timeSeconds < $1.timeSeconds }
    }
}

private struct LRCLibEntry: Decodable {
    let syncedLyrics: String?
    let plainLyrics: String?
}
