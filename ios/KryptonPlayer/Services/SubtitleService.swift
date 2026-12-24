import Foundation

struct OnlineSubtitleItem: Identifiable, Hashable {
    let id: String
    let title: String
    let language: String
    let source: String
    let downloadURL: String
    let fileID: Int?
}

/// Multi-provider online subtitle client matching Android & Rust `krypton-net`:
/// OpenSubtitles REST (`OPENSUBTITLES_API_KEY` from `KryptonConfig`), Stremio OpenSubtitles v3, and SubDL.
actor SubtitleService {
    static let shared = SubtitleService()

    func search(query: String, language: String = "en", imdbID: String? = nil) async -> [OnlineSubtitleItem] {
        let lang = language.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().isEmpty ? "en" : language.lowercased()
        async let stremio = searchStremio(imdbID: imdbID, language: lang)
        async let openSub = searchOpenSubtitles(query: query, language: lang, imdbID: imdbID)
        let merged = await (openSub + stremio)
        var seen = Set<String>()
        return merged.filter { seen.insert($0.id).inserted }
    }

    func downloadToCache(_ item: OnlineSubtitleItem) async throws -> URL {
        let urlString: String
        if item.source == "OpenSubtitles", let fileID = item.fileID {
            urlString = try await resolveOpenSubtitlesDownload(fileID: fileID)
        } else {
            urlString = item.downloadURL
        }
        guard let url = URLValidator.validatedPlayableURL(urlString) else {
            throw URLError(.badURL)
        }
        let (data, resp) = try await URLSession.shared.data(from: url)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode), !data.isEmpty else {
            throw URLError(.badServerResponse)
        }
        let dir = (FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
            .appendingPathComponent("subtitles", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let ext = url.pathExtension.isEmpty ? "srt" : url.pathExtension
        let safeName = item.title.replacingOccurrences(of: "[^a-zA-Z0-9._-]", with: "_", options: .regularExpression)
        let dest = dir.appendingPathComponent("\(safeName.prefix(48))_\(item.language).\(ext)")
        try data.write(to: dest, options: .atomic)
        return dest
    }

    private func searchStremio(imdbID: String?, language: String) async -> [OnlineSubtitleItem] {
        guard let imdbID, imdbID.hasPrefix("tt"),
              let url = URL(string: "https://opensubtitles-v3.strem.io/subtitles/movie/\(imdbID).json") else {
            return []
        }
        guard let (data, resp) = try? await URLSession.shared.data(from: url),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let parsed = try? JSONDecoder().decode(StremioSubsDTO.self, from: data) else {
            return []
        }
        return parsed.subtitles
            .filter { ($0.lang ?? "").lowercased().hasPrefix(language.prefix(2)) }
            .prefix(12)
            .map {
                OnlineSubtitleItem(
                    id: "stremio_\($0.id)",
                    title: "\($0.lang?.uppercased() ?? language.uppercased()) Subtitle",
                    language: $0.lang ?? language,
                    source: "Stremio",
                    downloadURL: $0.url,
                    fileID: nil
                )
            }
    }

    private func searchOpenSubtitles(query: String, language: String, imdbID: String?) async -> [OnlineSubtitleItem] {
        let key = KryptonConfig.openSubtitlesApiKey
        guard !key.isEmpty else { return [] }
        var components = URLComponents(string: "https://api.opensubtitles.com/api/v1/subtitles")!
        var items = [URLQueryItem(name: "languages", value: language)]
        if let imdbID, imdbID.hasPrefix("tt") {
            items.append(URLQueryItem(name: "imdb_id", value: String(imdbID.dropFirst(2))))
        } else if !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            items.append(URLQueryItem(name: "query", value: query))
        } else {
            return []
        }
        components.queryItems = items
        guard let url = components.url else { return [] }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.setValue(key, forHTTPHeaderField: "Api-Key")
        req.setValue("KryptonPlayer-iOS v0.16.143", forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let parsed = try? JSONDecoder().decode(OpenSubSearchDTO.self, from: data) else {
            return []
        }
        return parsed.data.prefix(15).compactMap { entry in
            guard let file = entry.attributes.files.first else { return nil }
            return OnlineSubtitleItem(
                id: "os_\(entry.id)",
                title: file.file_name ?? entry.attributes.release ?? "Subtitle",
                language: entry.attributes.language ?? language,
                source: "OpenSubtitles",
                downloadURL: "",
                fileID: file.file_id
            )
        }
    }

    private func resolveOpenSubtitlesDownload(fileID: Int) async throws -> String {
        let key = KryptonConfig.openSubtitlesApiKey
        guard !key.isEmpty, let url = URL(string: "https://api.opensubtitles.com/api/v1/download") else {
            throw URLError(.userAuthenticationRequired)
        }
        var req = URLRequest(url: url, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(key, forHTTPHeaderField: "Api-Key")
        req.setValue("KryptonPlayer-iOS v0.16.143", forHTTPHeaderField: "User-Agent")
        req.httpBody = try JSONSerialization.data(withJSONObject: ["file_id": fileID])
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let link = json["link"] as? String else {
            throw URLError(.badServerResponse)
        }
        return link
    }
}

private struct StremioSubsDTO: Decodable {
    let subtitles: [StremioSubDTO]
}

private struct StremioSubDTO: Decodable {
    let id: String
    let url: String
    let lang: String?
}

private struct OpenSubSearchDTO: Decodable {
    let data: [OpenSubEntryDTO]
}

private struct OpenSubEntryDTO: Decodable {
    let id: String
    let attributes: OpenSubAttrDTO
}

private struct OpenSubAttrDTO: Decodable {
    let language: String?
    let release: String?
    let files: [OpenSubFileDTO]
}

private struct OpenSubFileDTO: Decodable {
    let file_id: Int
    let file_name: String?
}
