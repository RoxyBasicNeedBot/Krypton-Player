#if os(iOS)
import Foundation

/// Runtime configuration read strictly from `Info.plist` build settings injected
/// from gitignored `Secrets.local.xcconfig` / GitHub Actions secrets.
enum KryptonSecrets {
    private static func value(_ key: String) -> String {
        guard let raw = Bundle.main.object(forInfoDictionaryKey: key) as? String else {
            return ""
        }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed.hasPrefix("$(") {
            return ""
        }
        return trimmed
    }

    static var telegramAPIID: Int {
        Int(value("TelegramAPIID")) ?? 0
    }

    static var telegramAPIHash: String {
        value("TelegramAPIHash")
    }

    static var hasBundledTelegram: Bool {
        telegramAPIID > 0 && !telegramAPIHash.isEmpty
    }

    static var tmdbAPIKey: String {
        value("TMDBAPIKey")
    }

    static var fanartAPIKey: String {
        value("FanartAPIKey")
    }

    static var archAPIURL: String {
        value("ArchAPIURL")
    }

    static var archClientKey: String {
        value("ArchClientKey")
    }
}
#endif
