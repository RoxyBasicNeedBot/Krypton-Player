import Foundation

enum ThreatCategory: String {
    case trackerTelemetry
    case adPopupRedirect
    case cryptoMiner
    case executableMalware
    case localNetworkSSRF
    case unsafeScheme
}

struct ThreatCheckResult {
    let isBlocked: Bool
    let category: ThreatCategory?
    let reason: String?
}

/// Security guardrail matching Android `StreamSecurityGuard.kt`:
/// rejects control characters, invalid ports, executables, trackers, ad networks, miners, and SSRF hops.
enum StreamSecurityGuard {
    private static let allowedSchemes: Set<String> = ["http", "https"]

    private static let executableExtensions = [
        ".apk", ".xapk", ".ipa", ".exe", ".msi", ".bat", ".cmd", ".ps1",
        ".sh", ".deb", ".rpm", ".dmg", ".pkg", ".jar", ".zip", ".rar", ".7z", ".wasm",
    ]

    private static let dangerousContentTypes = [
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-executable",
        "application/x-sh",
        "application/x-apple-diskimage",
    ]

    private static let trackerDomains = [
        "google-analytics.com", "analytics.google.com", "googletagmanager.com",
        "mc.yandex.ru", "cloudflareinsights.com", "histats.com", "mixpanel.com",
        "amplitude.com", "segment.io", "hotjar.com", "clarity.ms", "doubleclick.net",
        "googlesyndication.com", "googleadservices.com", "popads.net", "popcash.net",
        "exoclick.com", "adsterra", "propellerads", "monetag", "hilltopads",
        "juicyads.com", "clickadu", "admaven", "trafficjunky", "taboola.com", "outbrain.com",
    ]

    private static let minerTokens = [
        "coinhive", "coin-hive", "jsecoin", "cryptonight", "webminepool", "coinimp",
    ]

    static func inspect(rawURL: String, blockPrivateNetwork: Bool = true) -> ThreatCheckResult {
        let trimmed = rawURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return ThreatCheckResult(isBlocked: true, category: .unsafeScheme, reason: "Empty URL")
        }
        guard !trimmed.unicodeScalars.contains(where: { $0 == "\n" || $0 == "\r" || $0 == "\0" }) else {
            return ThreatCheckResult(isBlocked: true, category: .unsafeScheme, reason: "Invalid URL format")
        }
        guard let url = URLValidator.validatedPlayableURL(trimmed),
              let scheme = url.scheme?.lowercased(),
              allowedSchemes.contains(scheme),
              let host = url.host?.lowercased(),
              !host.isEmpty else {
            return ThreatCheckResult(isBlocked: true, category: .unsafeScheme, reason: "Invalid or non-HTTP URL")
        }

        if blockPrivateNetwork && isPrivateOrLocal(host: host) {
            return ThreatCheckResult(isBlocked: true, category: .localNetworkSSRF, reason: "Blocked private/local host (\(host))")
        }

        let lower = url.absoluteString.lowercased()
        let pathOnly = lower.components(separatedBy: "?").first ?? lower
        if executableExtensions.contains(where: { pathOnly.hasSuffix($0) || lower.contains("\($0)?") }) {
            return ThreatCheckResult(isBlocked: true, category: .executableMalware, reason: "Blocked executable/archive payload")
        }
        if minerTokens.contains(where: { lower.contains($0) }) {
            return ThreatCheckResult(isBlocked: true, category: .cryptoMiner, reason: "Blocked crypto-miner URL")
        }
        if trackerDomains.contains(where: { host.contains($0) }) {
            return ThreatCheckResult(isBlocked: true, category: .adPopupRedirect, reason: "Blocked ad/tracker domain (\(host))")
        }
        return ThreatCheckResult(isBlocked: false, category: nil, reason: nil)
    }

    static func isDangerousPayload(contentType: String?, contentDisposition: String?, finalURL: String) -> Bool {
        let ct = (contentType ?? "").lowercased()
        let cd = (contentDisposition ?? "").lowercased()
        if dangerousContentTypes.contains(where: { ct.contains($0) }) { return true }
        if executableExtensions.contains(where: { cd.contains($0) }) { return true }
        return inspect(rawURL: finalURL, blockPrivateNetwork: false).category == .executableMalware
    }

    static func isPrivateOrLocal(host rawHost: String) -> Bool {
        let host = rawHost.trimmingCharacters(in: CharacterSet(charactersIn: "[]")).lowercased()
        if host.isEmpty || host == "localhost" || host == "0.0.0.0" || host == "::1" || host.hasSuffix(".local") || host.hasSuffix(".internal") {
            return true
        }
        let parts = host.split(separator: ".").compactMap { Int($0) }
        if parts.count == 4 && parts.allSatisfy({ (0...255).contains($0) }) {
            let (a, b) = (parts[0], parts[1])
            return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && (16...31).contains(b)) || (a == 192 && b == 168)
        }
        return false
    }

    static func isPublicOrigin(_ rawURL: String) -> Bool {
        guard let host = URLValidator.validatedPlayableURL(rawURL)?.host else { return false }
        return !isPrivateOrLocal(host: host)
    }

    /// 64-byte magic-header check mirroring Android `StreamMediaVerifier.kt`.
    static func isSafeMediaPrefix(_ data: Data, contentType: String) -> Bool {
        let ct = contentType.lowercased()
        if data.count >= 2 && data[0] == 0x4D && data[1] == 0x5A { return false } // MZ / EXE
        if data.count >= 4 && data[0] == 0x7F && data[1] == 0x45 && data[2] == 0x4C && data[3] == 0x46 { return false } // ELF
        if data.count >= 4 && data[0] == 0x50 && data[1] == 0x4B { return false } // PK / ZIP / APK
        if ct.contains("mpegurl") || ct.contains("dash+xml") || ct.hasPrefix("video/") || ct.hasPrefix("audio/") {
            return true
        }
        let headText = String(decoding: data.prefix(64), as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if headText.hasPrefix("#extm3u") || headText.hasPrefix("<mpd") { return true }
        if headText.hasPrefix("<!doctype html") || headText.hasPrefix("<html") { return false }
        return true
    }
}
