import Foundation

/// Central runtime API & backend configuration for iOS.
/// Values are injected at CI build time via gitignored `Secrets.plist` from GitHub Actions secrets
/// (never hardcoded in tracked source). User overrides stored in Keychain take precedence.
enum KryptonConfig {
    private static let bundledSecrets: [String: String] = {
        guard let url = Bundle.main.url(forResource: "Secrets", withExtension: "plist"),
              let data = try? Data(contentsOf: url),
              let dict = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any] else {
            return [:]
        }
        var out: [String: String] = [:]
        for (k, v) in dict {
            let text = String(describing: v)
                .replacingOccurrences(of: "\r", with: "")
                .replacingOccurrences(of: "\n", with: "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !text.isEmpty {
                out[k] = text
            }
        }
        return out
    }()

    static func value(for key: String, keychainOverride: String? = nil) -> String {
        if let overrideKey = keychainOverride,
           let stored = KeychainStore.string(for: overrideKey),
           !stored.isEmpty {
            return stored
        }
        return bundledSecrets[key] ?? ""
    }

    static var archApiURL: String {
        let raw = value(for: "ARCH_API_URL")
        if raw.isEmpty || raw.contains("streamlit.app") || raw.contains("onrender.com") {
            return ""
        }
        return raw.hasSuffix("/") ? raw : "\(raw)/"
    }

    static var archClientKey: String { value(for: "ARCH_CLIENT_KEY") }

    static var tmdbApiKey: String {
        value(for: "TMDB_API_KEY", keychainOverride: "tmdb_api_key_override")
    }

    static var fanartApiKey: String {
        value(for: "FANART_API_KEY", keychainOverride: "fanart_api_key_override")
    }

    static var openSubtitlesApiKey: String {
        value(for: "OPENSUBTITLES_API_KEY", keychainOverride: "opensubtitles_api_key_override")
    }

    static var discordClientID: String { value(for: "DISCORD_CLIENT_ID") }
    static var sentryDSN: String { value(for: "SENTRY_DSN") }

    static var telegramApiID: Int32 {
        Int32(value(for: "API_ID")) ?? 0
    }

    static var telegramApiHash: String { value(for: "API_HASH") }

    static var hasBundledTMDB: Bool { !(bundledSecrets["TMDB_API_KEY"] ?? "").isEmpty }
    static var hasBundledFanart: Bool { !(bundledSecrets["FANART_API_KEY"] ?? "").isEmpty }
    static var hasBundledOpenSubtitles: Bool { !(bundledSecrets["OPENSUBTITLES_API_KEY"] ?? "").isEmpty }
    static var hasBundledArchAPI: Bool { !archApiURL.isEmpty && !archClientKey.isEmpty }
    static var hasBundledDiscord: Bool { !discordClientID.isEmpty }
    static var hasBundledTelegram: Bool { telegramApiID > 0 && !telegramApiHash.isEmpty }
    static var hasBundledFirebase: Bool {
        Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil
    }
}
