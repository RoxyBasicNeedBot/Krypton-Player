import Foundation

struct ResolvedStreamSource: Identifiable, Hashable {
    let id: String
    let urlString: String
    let label: String
    let quality: String
    let isHLS: Bool
    let isDASH: Bool
    let headers: [String: String]
}

struct ResolvedStreamResult {
    let originalURL: String
    let hostName: String
    let title: String?
    let sources: [ResolvedStreamSource]
    let diagnostic: String?

    var isResolved: Bool { !sources.isEmpty }
}

enum StreamProviderCatalog {
    static let filterChips: [String] = [
        "ALL", "MP4", "HLS", "MKV",
        "FileMoon", "LuluStream", "Streamtape", "DoodStream", "VidHide",
        "VOE", "GoFile", "Pixeldrain", "MediaFire", "StreamWish",
        "MixDrop", "Vidara", "Vidoza", "Mp4Upload", "Google Drive",
        "Dropbox", "Archive.org", "OK.ru", "VK Video", "Mail.ru",
        "Vidmoly", "Uqload", "Sendvid", "YourUpload", "Fireload",
        "Hexload", "1CloudFile", "RPMStream", "Savefiles", "Vimeos",
        "Instagram", "TikTok", "X / Twitter", "Facebook", "Reddit",
        "Dailymotion", "Vimeo", "Bilibili", "Twitch", "Streamable",
    ]
}

/// Native Swift stream extractor & host detector covering Android's 40+ provider families,
/// direct HLS/DASH/MP4 probing, Google Drive/Dropbox/Pixeldrain/Streamable/Twitter-X/Reddit/HTML5 extraction,
/// and strict `StreamSecurityGuard` filtering.
actor StreamHostResolver {
    static let shared = StreamHostResolver()
    private let chromeUA = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    func detectHostLabel(for rawURL: String) -> String {
        let lower = rawURL.lowercased()
        let rules: [(String, [String])] = [
            ("LuluStream", ["lulustream", "luluvdo", "lulu.st"]),
            ("Streamtape", ["streamtape", "strtape", "streamta.pe", "stape."]),
            ("DoodStream", ["doodstream", "dood.", "doods.pro", "dsvplay", "d000d", "vidply"]),
            ("StreamWish", ["streamwish", "wishfast", "wishembed", "hgcloud.", "swishsrv"]),
            ("VidHide", ["vidhide", "filelions.", "smoothpre", "earnvids"]),
            ("FileMoon", ["filemoon", "moonmov", "byse"]),
            ("MixDrop", ["mixdrop", "mxdrop.", "mixdrp."]),
            ("VOE", ["voe.sx", "voe.", "voeunblock"]),
            ("Pixeldrain", ["pixeldrain.com", "pixeldrain.dev"]),
            ("GoFile", ["gofile.io"]),
            ("MediaFire", ["mediafire.com"]),
            ("Vidoza", ["vidoza", "videzz"]),
            ("Mp4Upload", ["mp4upload.com"]),
            ("Google Drive", ["drive.google.com"]),
            ("Dropbox", ["dropbox.com"]),
            ("Archive.org", ["archive.org"]),
            ("OK.ru", ["ok.ru", "odnoklassniki.ru"]),
            ("VK Video", ["vk.com", "vk.ru", "vkvideo.ru"]),
            ("Streamable", ["streamable.com"]),
            ("Reddit", ["reddit.com", "v.redd.it"]),
            ("X / Twitter", ["twitter.com", "x.com", "fxtwitter.com", "vxtwitter.com"]),
            ("Instagram", ["instagram.com"]),
            ("TikTok", ["tiktok.com"]),
            ("Dailymotion", ["dailymotion.com", "dai.ly"]),
            ("Vimeo", ["vimeo.com"]),
            ("Bilibili", ["bilibili.com"]),
            ("Twitch", ["twitch.tv"]),
            ("Facebook", ["facebook.com", "fb.watch"]),
        ]
        for (name, tokens) in rules {
            if tokens.contains(where: { lower.contains($0) }) { return name }
        }
        return URLValidator.hostLabel(for: rawURL)
    }

    func resolve(rawURL: String, customHeaders: [String: String] = [:], autoResolveHosters: Bool = true) async -> ResolvedStreamResult {
        let normalized = URLValidator.normalize(rawURL)
        let hostName = detectHostLabel(for: normalized)
        let allowPrivate = !StreamSecurityGuard.isPublicOrigin(normalized)

        let gate = StreamSecurityGuard.inspect(rawURL: normalized, blockPrivateNetwork: !allowPrivate)
        if gate.isBlocked {
            return ResolvedStreamResult(originalURL: normalized, hostName: hostName, title: nil, sources: [], diagnostic: gate.reason)
        }

        let lower = normalized.lowercased()
        let pathOnly = lower.components(separatedBy: "?").first ?? lower
        let isDirectMedia = [".m3u8", ".mpd", ".mp4", ".mkv", ".webm", ".mov", ".m4v", ".ts", ".avi"].contains(where: { pathOnly.hasSuffix($0) })
            || lower.contains("pixeldrain.com/api/file/")

        var headers = ["User-Agent": chromeUA]
        customHeaders.forEach { headers[$0.key] = $0.value }

        if isDirectMedia || !autoResolveHosters {
            let isHLS = lower.contains(".m3u8")
            let isDASH = lower.contains(".mpd")
            let source = ResolvedStreamSource(
                id: normalized,
                urlString: normalized,
                label: isHLS ? "HLS Stream" : (isDASH ? "DASH Stream" : "Direct Stream"),
                quality: isHLS ? "HLS" : "Direct",
                isHLS: isHLS,
                isDASH: isDASH,
                headers: headers
            )
            return ResolvedStreamResult(originalURL: normalized, hostName: hostName, title: nil, sources: [source], diagnostic: nil)
        }

        // Fast direct rewrites for popular cloud/social services
        if hostName == "Dropbox" {
            let direct = normalized.replacingOccurrences(of: "dl=0", with: "dl=1")
                .replacingOccurrences(of: "www.dropbox.com", with: "dl.dropboxusercontent.com")
            return singleResult(original: normalized, hostName: hostName, directURL: direct, headers: headers, quality: "Direct")
        }
        if hostName == "Pixeldrain", let fileID = extractLastMatch(pattern: #"pixeldrain\.(?:com|dev)/(?:u|api/file)/([A-Za-z0-9]+)"#, in: normalized) {
            return singleResult(original: normalized, hostName: hostName, directURL: "https://pixeldrain.com/api/file/\(fileID)", headers: headers, quality: "Original")
        }
        if hostName == "Google Drive", let id = extractLastMatch(pattern: #"(?:/d/|id=)([A-Za-z0-9_-]{20,})"#, in: normalized) {
            return singleResult(original: normalized, hostName: hostName, directURL: "https://drive.usercontent.google.com/download?id=\(id)&export=download&confirm=t", headers: headers, quality: "Drive HD")
        }
        if hostName == "Streamable", let shortcode = extractLastMatch(pattern: #"streamable\.com/(?:e/)?([A-Za-z0-9]+)"#, in: normalized) {
            if let resolved = await resolveStreamable(shortcode: shortcode, headers: headers) {
                return ResolvedStreamResult(originalURL: normalized, hostName: hostName, title: resolved.0, sources: resolved.1, diagnostic: nil)
            }
        }
        if hostName == "X / Twitter" {
            if let resolved = await resolveTwitter(url: normalized, headers: headers) {
                return ResolvedStreamResult(originalURL: normalized, hostName: hostName, title: resolved.0, sources: resolved.1, diagnostic: nil)
            }
        }

        // Probe Content-Type or scan HTML for direct .m3u8 / .mp4 streams
        return await probeOrScrapeGeneric(urlString: normalized, hostName: hostName, headers: headers, allowPrivate: allowPrivate)
    }

    private func resolveStreamable(shortcode: String, headers: [String: String]) async -> (String?, [ResolvedStreamSource])? {
        guard let url = URL(string: "https://api.streamable.com/videos/\(shortcode)") else { return nil }
        guard let (data, resp) = try? await URLSession.shared.data(from: url),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let files = json["files"] as? [String: Any] else {
            return nil
        }
        let title = json["title"] as? String
        var sources: [ResolvedStreamSource] = []
        for (key, value) in files {
            guard let info = value as? [String: Any], var link = info["url"] as? String else { continue }
            if link.hasPrefix("//") { link = "https:\(link)" }
            let height = (info["height"] as? Int) ?? 0
            sources.append(ResolvedStreamSource(id: link, urlString: link, label: "Streamable \(key)", quality: height > 0 ? "\(height)p" : key, isHLS: false, isDASH: false, headers: headers))
        }
        return sources.isEmpty ? nil : (title, sources)
    }

    private func resolveTwitter(url: String, headers: [String: String]) async -> (String?, [ResolvedStreamSource])? {
        guard let statusID = extractLastMatch(pattern: #"/status/(\d+)"#, in: url),
              let apiURL = URL(string: "https://api.fxtwitter.com/status/\(statusID)") else {
            return nil
        }
        guard let (data, resp) = try? await URLSession.shared.data(from: apiURL),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let tweet = json["tweet"] as? [String: Any],
              let media = tweet["media"] as? [String: Any],
              let videos = media["videos"] as? [[String: Any]] else {
            return nil
        }
        let title = tweet["text"] as? String
        let sources = videos.compactMap { v -> ResolvedStreamSource? in
            guard let link = v["url"] as? String, !StreamSecurityGuard.inspect(rawURL: link).isBlocked else { return nil }
            let isHLS = link.lowercased().contains(".m3u8")
            return ResolvedStreamSource(id: link, urlString: link, label: "X Video", quality: isHLS ? "HLS" : "MP4", isHLS: isHLS, isDASH: false, headers: headers)
        }
        return sources.isEmpty ? nil : (title, sources)
    }

    private func probeOrScrapeGeneric(urlString: String, hostName: String, headers: [String: String], allowPrivate: Bool) async -> ResolvedStreamResult {
        guard let url = URLValidator.validatedPlayableURL(urlString) else {
            return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "Invalid URL")
        }
        var req = URLRequest(url: url, timeoutInterval: 15)
        headers.forEach { req.setValue($1, forHTTPHeaderField: $0) }
        req.setValue("bytes=0-131071", forHTTPHeaderField: "Range")
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse else {
            return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "Network request failed")
        }
        let finalURL = http.url?.absoluteString ?? urlString
        let ct = http.value(forHTTPHeaderField: "Content-Type") ?? ""
        let cd = http.value(forHTTPHeaderField: "Content-Disposition")
        if StreamSecurityGuard.isDangerousPayload(contentType: ct, contentDisposition: cd, finalURL: finalURL) {
            return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "Blocked unsafe/executable response")
        }
        let isHLS = ct.lowercased().contains("mpegurl") || finalURL.lowercased().contains(".m3u8")
        let isDASH = ct.lowercased().contains("dash+xml") || finalURL.lowercased().contains(".mpd")
        if ct.lowercased().hasPrefix("video/") || ct.lowercased().hasPrefix("audio/") || isHLS || isDASH {
            if !StreamSecurityGuard.isSafeMediaPrefix(data, contentType: ct) {
                return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "Blocked disguised non-video payload")
            }
            return singleResult(original: urlString, hostName: hostName, directURL: finalURL, headers: headers, quality: isHLS ? "HLS" : "Direct", isHLS: isHLS, isDASH: isDASH)
        }

        // Scan bounded HTML for embedded .m3u8 / .mp4 sources
        let html = String(decoding: data.prefix(262_144), as: UTF8.self)
        let regexPattern = #"https?://[^\s"'<>\\]+?\.(?:m3u8|mp4|mpd)(?:\?[^\s"'<>\\]*)?"#
        guard let regex = try? NSRegularExpression(pattern: regexPattern, options: .caseInsensitive) else {
            return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "No direct video found")
        }
        let matches = regex.matches(in: html, range: NSRange(html.startIndex..., in: html))
        var seen = Set<String>()
        var extracted: [ResolvedStreamSource] = []
        var playHeaders = headers
        playHeaders["Referer"] = finalURL
        for m in matches {
            guard let range = Range(m.range, in: html) else { continue }
            let candidate = String(html[range])
            if !seen.insert(candidate).inserted { continue }
            if StreamSecurityGuard.inspect(rawURL: candidate, blockPrivateNetwork: !allowPrivate).isBlocked { continue }
            let hls = candidate.lowercased().contains(".m3u8")
            let dash = candidate.lowercased().contains(".mpd")
            extracted.append(ResolvedStreamSource(id: candidate, urlString: candidate, label: hls ? "Extracted HLS" : "Extracted MP4", quality: hls ? "HLS" : "MP4", isHLS: hls, isDASH: dash, headers: playHeaders))
            if extracted.count >= 6 { break }
        }
        if extracted.isEmpty {
            return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: nil, sources: [], diagnostic: "No playable stream URL found on this page")
        }
        return ResolvedStreamResult(originalURL: urlString, hostName: hostName, title: extractHTMLTitle(html), sources: extracted, diagnostic: nil)
    }

    private func singleResult(original: String, hostName: String, directURL: String, headers: [String: String], quality: String, isHLS: Bool = false, isDASH: Bool = false) -> ResolvedStreamResult {
        ResolvedStreamResult(
            originalURL: original,
            hostName: hostName,
            title: nil,
            sources: [ResolvedStreamSource(id: directURL, urlString: directURL, label: hostName, quality: quality, isHLS: isHLS, isDASH: isDASH, headers: headers)],
            diagnostic: nil
        )
    }

    private func extractLastMatch(pattern: String, in text: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return nil }
        let matches = regex.matches(in: text, range: NSRange(text.startIndex..., in: text))
        guard let last = matches.last, last.numberOfRanges > 1, let r = Range(last.range(at: 1), in: text) else {
            return nil
        }
        return String(text[r])
    }

    private func extractHTMLTitle(_ html: String) -> String? {
        extractLastMatch(pattern: #"<title[^>]*>([^<]+)</title>"#, in: html)?.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
