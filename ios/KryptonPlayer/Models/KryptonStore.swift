import Foundation
import SwiftUI

final class KryptonStore: ObservableObject {
    @AppStorage("displayName") var displayName: String = "Krypton Viewer"
    @AppStorage("memberBio") var memberBio: String = "OLED Cinema Member"
    @AppStorage("pureBlackTheme") var pureBlackTheme: Bool = true
    @AppStorage("useSystemFont") var useSystemFont: Bool = false
    @AppStorage("highContrastDark") var highContrastDark: Bool = false
    @AppStorage("hideSettingsRecommendations") var hideSettingsRecommendations: Bool = false
    @AppStorage("gridSettingsLayout") var gridSettingsLayout: Bool = true
    @AppStorage("libraryGridView") var libraryGridView: Bool = false
    @AppStorage("librarySortOrder") var librarySortOrderRaw: String = LibrarySortOrder.recent.rawValue
    @AppStorage("dismissHighlightsIntro") var dismissHighlightsIntro: Bool = false

    @AppStorage("defaultPlaybackSpeed") var defaultPlaybackSpeed: Double = 1.0
    @AppStorage("pressHoldSpeed") var pressHoldSpeed: Double = 2.0
    @AppStorage("seekIncrementSeconds") var seekIncrementSeconds: Double = 10.0
    @AppStorage("resumePlayback") var resumePlayback: Bool = true
    @AppStorage("keepScreenAwake") var keepScreenAwake: Bool = true
    @AppStorage("autoPlayNext") var autoPlayNext: Bool = false
    @AppStorage("backgroundAudio") var backgroundAudio: Bool = true
    @AppStorage("hardwareDecoding") var hardwareDecoding: Bool = true
    @AppStorage("hdrEnabled") var hdrEnabled: Bool = true
    @AppStorage("anime4kMode") var anime4kMode: String = "Off"
    @AppStorage("audioBoostPercent") var audioBoostPercent: Double = 100.0
    @AppStorage("aspectRatioPreset") var aspectRatioRaw: String = AspectRatioPreset.fit.rawValue
    @AppStorage("showSeekButtons") var showSeekButtons: Bool = true
    @AppStorage("showRemainingTime") var showRemainingTime: Bool = false
    @AppStorage("doubleTapSeekEnabled") var doubleTapSeekEnabled: Bool = true
    @AppStorage("volumeSwipeGesture") var volumeSwipeGesture: Bool = true
    @AppStorage("brightnessSwipeGesture") var brightnessSwipeGesture: Bool = true
    @AppStorage("seekbarStyle") var seekbarStyle: String = "Minimal"

    @AppStorage("preferredSubtitleLanguage") var preferredSubtitleLanguage: String = "en"
    @AppStorage("preferredAudioLanguage") var preferredAudioLanguage: String = ""
    @AppStorage("subtitleTextSize") var subtitleTextSize: Double = 36.0
    @AppStorage("subtitleBold") var subtitleBold: Bool = false
    @AppStorage("subtitleBackground") var subtitleBackground: Bool = true
    @AppStorage("applyEmbeddedStyles") var applyEmbeddedStyles: Bool = true
    @AppStorage("subtitleDelaySeconds") var subtitleDelaySeconds: Double = 0.0

    @AppStorage("tmdbApiKey") var tmdbApiKey: String = ""
    @AppStorage("tmdbRegion") var tmdbRegion: String = "US"
    @AppStorage("discordRpcEnabled") var discordRpcEnabled: Bool = false
    @AppStorage("watchPartyEnabled") var watchPartyEnabled: Bool = false

    @Published var localLibrary: [MediaItem] = []
    @Published var streamHistory: [StreamHistoryEntry] = []
    @Published var favoriteStreamIDs: Set<String> = []
    @Published var customInterests: [String] = ["Sci-Fi", "Thriller", "Anime", "Cyberpunk"]
    @Published var activePlaybackItem: MediaItem?
    @Published var isShowingStreamSheet: Bool = false
    @Published var isShowingTelegramSheet: Bool = false
    @Published var isShowingFileImporter: Bool = false
    @Published var selectedTab: KryptonTab = .home
    @Published var totalWatchedSeconds: Double = 0
    @Published var videosCompletedCount: Int = 0
    @Published var toastMessage: String?
    @Published var configRevision: Int = 0

    private let libraryURL: URL
    private let historyURL: URL
    private let interestsKey = "krypton_custom_interests"
    private let favoritesKey = "krypton_favorite_streams"
    private let watchedKey = "totalWatchedSeconds"
    private let completedKey = "videosCompletedCount"

    init() {
        let supportDir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let kryptonDir = supportDir.appendingPathComponent("KryptonPlayer", isDirectory: true)
        try? FileManager.default.createDirectory(at: kryptonDir, withIntermediateDirectories: true)
        self.libraryURL = kryptonDir.appendingPathComponent("library.json")
        self.historyURL = kryptonDir.appendingPathComponent("stream_history.json")
        self.totalWatchedSeconds = UserDefaults.standard.double(forKey: watchedKey)
        self.videosCompletedCount = UserDefaults.standard.integer(forKey: completedKey)
        if let savedInterests = UserDefaults.standard.stringArray(forKey: interestsKey), !savedInterests.isEmpty {
            self.customInterests = savedInterests
        }
        if let savedFavs = UserDefaults.standard.stringArray(forKey: favoritesKey) {
            self.favoriteStreamIDs = Set(savedFavs)
        }
        loadPersistedState()
        scanDocumentsFolder()
    }

    var effectiveTMDBKey: String {
        let configured = KryptonConfig.tmdbApiKey
        if !configured.isEmpty { return configured }
        return tmdbApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var canUseExplore: Bool {
        KryptonConfig.hasBundledArchAPI || !effectiveTMDBKey.isEmpty
    }

    var aspectRatioPreset: AspectRatioPreset {
        get { AspectRatioPreset(rawValue: aspectRatioRaw) ?? .fit }
        set { aspectRatioRaw = newValue.rawValue }
    }

    var librarySortOrder: LibrarySortOrder {
        get { LibrarySortOrder(rawValue: librarySortOrderRaw) ?? .recent }
        set { librarySortOrderRaw = newValue.rawValue }
    }

    var sortedLocalLibrary: [MediaItem] {
        switch librarySortOrder {
        case .recent:
            return localLibrary.sorted { ($0.lastPlayedAt ?? $0.addedAt) > ($1.lastPlayedAt ?? $1.addedAt) }
        case .titleAZ:
            return localLibrary.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .duration:
            return localLibrary.sorted { $0.durationSeconds > $1.durationSeconds }
        }
    }

    var continueWatching: [MediaItem] {
        localLibrary
            .filter { $0.lastPlayedAt != nil }
            .sorted { ($0.lastPlayedAt ?? .distantPast) > ($1.lastPlayedAt ?? .distantPast) }
    }

    var lastPlayedItem: MediaItem? {
        continueWatching.first
    }

    var cacheSizeBytes: Int64 {
        let cacheURL = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
        guard let cacheURL else { return 0 }
        return Self.directorySize(at: cacheURL)
    }

    func notifyConfigChanged() {
        configRevision += 1
    }

    func play(item: MediaItem) {
        var updated = item
        updated.lastPlayedAt = Date()
        if let idx = localLibrary.firstIndex(where: { $0.id == item.id || $0.urlString == item.urlString }) {
            localLibrary[idx].lastPlayedAt = updated.lastPlayedAt
            saveLibrary()
        }
        activePlaybackItem = updated
    }

    @discardableResult
    func playStreamURL(
        _ rawURL: String,
        customTitle: String? = nil,
        headers: [String: String] = [:]
    ) -> Bool {
        guard let url = URLValidator.validatedPlayableURL(rawURL) else {
            showToast("Enter a valid http, https, or rtsp URL")
            return false
        }
        let normalized = url.absoluteString
        let host = URLValidator.hostLabel(for: normalized)
        let inferredTitle = customTitle?.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = (inferredTitle?.isEmpty == false)
            ? inferredTitle!
            : (url.lastPathComponent.isEmpty ? host : url.deletingPathExtension().lastPathComponent)

        let entry = StreamHistoryEntry(urlString: normalized, title: title, hostLabel: host, headers: headers)
        streamHistory.removeAll { $0.urlString == normalized }
        streamHistory.insert(entry, at: 0)
        if streamHistory.count > 40 {
            streamHistory = Array(streamHistory.prefix(40))
        }
        saveHistory()

        let item = MediaItem(
            title: title,
            urlString: normalized,
            isRemote: true,
            hostLabel: host,
            lastPlayedAt: Date(),
            httpHeaders: headers
        )
        activePlaybackItem = item
        return true
    }

    func toggleFavoriteStream(_ urlString: String) {
        if favoriteStreamIDs.contains(urlString) {
            favoriteStreamIDs.remove(urlString)
        } else {
            favoriteStreamIDs.insert(urlString)
        }
        UserDefaults.standard.set(Array(favoriteStreamIDs), forKey: favoritesKey)
    }

    func toggleInterest(_ interest: String) {
        let trimmed = interest.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        if let idx = customInterests.firstIndex(where: { $0.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            customInterests.remove(at: idx)
        } else {
            customInterests.append(trimmed)
        }
        UserDefaults.standard.set(customInterests, forKey: interestsKey)
    }

    func importDocument(url: URL) {
        let didAccess = url.startAccessingSecurityScopedResource()
        defer {
            if didAccess { url.stopAccessingSecurityScopedResource() }
        }

        let bookmark = try? url.bookmarkData(
            options: [],
            includingResourceValuesForKeys: nil,
            relativeTo: nil
        )
        let title = url.deletingPathExtension().lastPathComponent
        let item = MediaItem(
            title: title.isEmpty ? url.lastPathComponent : title,
            urlString: url.absoluteString,
            isRemote: false,
            hostLabel: "Files",
            bookmarkData: bookmark
        )
        if let existing = localLibrary.firstIndex(where: { $0.urlString == item.urlString }) {
            localLibrary[existing].bookmarkData = bookmark ?? localLibrary[existing].bookmarkData
        } else {
            localLibrary.insert(item, at: 0)
        }
        saveLibrary()
        showToast("Added \(item.title)")
    }

    func updateProgress(for itemID: UUID, positionSeconds: Double, durationSeconds: Double) {
        guard let idx = localLibrary.firstIndex(where: { $0.id == itemID }) else { return }
        localLibrary[idx].lastPositionSeconds = max(0, positionSeconds)
        if durationSeconds > 0 {
            localLibrary[idx].durationSeconds = durationSeconds
            if positionSeconds >= durationSeconds * 0.90 {
                videosCompletedCount += 1
                UserDefaults.standard.set(videosCompletedCount, forKey: completedKey)
            }
        }
        localLibrary[idx].lastPlayedAt = Date()
        saveLibrary()
    }

    func addWatchedTime(_ seconds: Double) {
        guard seconds > 0, seconds < 14_400 else { return }
        totalWatchedSeconds += seconds
        UserDefaults.standard.set(totalWatchedSeconds, forKey: watchedKey)
    }

    func clearStreamHistory() {
        streamHistory.removeAll()
        saveHistory()
        showToast("Stream history cleared")
    }

    func clearCaches() {
        let fm = FileManager.default
        if let cacheURL = fm.urls(for: .cachesDirectory, in: .userDomainMask).first,
           let items = try? fm.contentsOfDirectory(at: cacheURL, includingPropertiesForKeys: nil) {
            for item in items {
                try? fm.removeItem(at: item)
            }
        }
        URLCache.shared.removeAllCachedResponses()
        showToast("Caches cleared")
    }

    func removeLibraryItem(_ item: MediaItem) {
        localLibrary.removeAll { $0.id == item.id }
        saveLibrary()
    }

    func exportBackupJSON() -> Data? {
        let payload = KryptonBackupPayload(
            version: 1,
            exportedAt: Date(),
            displayName: displayName,
            customInterests: customInterests,
            streamHistory: streamHistory,
            libraryMetadata: localLibrary
        )
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        return try? encoder.encode(payload)
    }

    func importBackupJSON(_ data: Data) -> Bool {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        guard let payload = try? decoder.decode(KryptonBackupPayload.self, from: data) else {
            showToast("Invalid backup file")
            return false
        }
        if !payload.displayName.isEmpty { displayName = payload.displayName }
        if !payload.customInterests.isEmpty {
            customInterests = payload.customInterests
            UserDefaults.standard.set(customInterests, forKey: interestsKey)
        }
        var seenURLs = Set(streamHistory.map(\.urlString))
        for entry in payload.streamHistory where seenURLs.insert(entry.urlString).inserted {
            streamHistory.append(entry)
        }
        saveHistory()
        showToast("Backup restored")
        return true
    }

    func scanDocumentsFolder() {
        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
        let extensions: Set<String> = ["mp4", "mov", "m4v", "mkv", "webm", "avi", "ts", "flv"]
        guard let enumerator = fm.enumerator(at: docs, includingPropertiesForKeys: [.isRegularFileKey]) else { return }
        var changed = false
        for case let fileURL as URL in enumerator {
            guard extensions.contains(fileURL.pathExtension.lowercased()) else { continue }
            if !localLibrary.contains(where: { $0.urlString == fileURL.absoluteString }) {
                let title = fileURL.deletingPathExtension().lastPathComponent
                localLibrary.append(
                    MediaItem(
                        title: title.isEmpty ? fileURL.lastPathComponent : title,
                        urlString: fileURL.absoluteString,
                        isRemote: false,
                        hostLabel: "On My iPhone"
                    )
                )
                changed = true
            }
        }
        if changed { saveLibrary() }
    }

    func showToast(_ message: String) {
        toastMessage = message
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.2) { [weak self] in
            if self?.toastMessage == message {
                self?.toastMessage = nil
            }
        }
    }

    func formattedByteCount(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }

    private func loadPersistedState() {
        let decoder = JSONDecoder()
        if let data = try? Data(contentsOf: libraryURL),
           let items = try? decoder.decode([MediaItem].self, from: data) {
            localLibrary = items
        }
        if let data = try? Data(contentsOf: historyURL),
           let entries = try? decoder.decode([StreamHistoryEntry].self, from: data) {
            streamHistory = entries
        }
    }

    private func saveLibrary() {
        if let data = try? JSONEncoder().encode(localLibrary) {
            try? data.write(to: libraryURL, options: .atomic)
        }
    }

    private func saveHistory() {
        if let data = try? JSONEncoder().encode(streamHistory) {
            try? data.write(to: historyURL, options: .atomic)
        }
    }

    private static func directorySize(at url: URL) -> Int64 {
        let fm = FileManager.default
        guard let enumerator = fm.enumerator(at: url, includingPropertiesForKeys: [.fileSizeKey]) else {
            return 0
        }
        var total: Int64 = 0
        for case let fileURL as URL in enumerator {
            let values = try? fileURL.resourceValues(forKeys: [.fileSizeKey])
            total += Int64(values?.fileSize ?? 0)
        }
        return total
    }
}
