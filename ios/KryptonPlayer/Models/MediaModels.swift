import Foundation

enum KryptonTab: Int, CaseIterable, Identifiable {
    case home = 0
    case search = 1
    case explore = 2
    case settings = 3

    var id: Int { rawValue }

    var title: String {
        switch self {
        case .home: return "Home"
        case .search: return "Search"
        case .explore: return "Explore"
        case .settings: return "Settings"
        }
    }

    var systemIcon: String {
        switch self {
        case .home: return "house"
        case .search: return "magnifyingglass"
        case .explore: return "safari"
        case .settings: return "gearshape"
        }
    }

    var selectedSystemIcon: String {
        switch self {
        case .home: return "house.fill"
        case .search: return "magnifyingglass"
        case .explore: return "safari.fill"
        case .settings: return "gearshape.fill"
        }
    }
}

enum AspectRatioPreset: String, CaseIterable, Identifiable {
    case fit = "Fit"
    case fill = "Fill"
    case stretch = "Stretch"
    case r16x9 = "16:9"
    case r4x3 = "4:3"
    case r21x9 = "21:9"
    case r185 = "1.85:1"
    case r235 = "2.35:1"
    case r1x1 = "1:1"
    case r9x16 = "9:16"
    case original = "Original"

    var id: String { rawValue }

    var mpvValue: String {
        switch self {
        case .fit, .original, .fill, .stretch: return "-1"
        case .r16x9: return "16:9"
        case .r4x3: return "4:3"
        case .r21x9: return "21:9"
        case .r185: return "1.85"
        case .r235: return "2.35"
        case .r1x1: return "1:1"
        case .r9x16: return "9:16"
        }
    }
}

enum LibrarySortOrder: String, CaseIterable, Identifiable {
    case recent = "Recent"
    case titleAZ = "Title A–Z"
    case duration = "Duration"

    var id: String { rawValue }
}

struct MediaItem: Identifiable, Codable, Hashable {
    let id: UUID
    var title: String
    var urlString: String
    var isRemote: Bool
    var hostLabel: String
    var durationSeconds: Double
    var lastPositionSeconds: Double
    var lastPlayedAt: Date?
    var addedAt: Date
    var bookmarkData: Data?
    var httpHeaders: [String: String]

    enum CodingKeys: String, CodingKey {
        case id, title, urlString, isRemote, hostLabel, durationSeconds
        case lastPositionSeconds, lastPlayedAt, addedAt, bookmarkData, httpHeaders
    }

    init(
        id: UUID = UUID(),
        title: String,
        urlString: String,
        isRemote: Bool,
        hostLabel: String = "Local",
        durationSeconds: Double = 0,
        lastPositionSeconds: Double = 0,
        lastPlayedAt: Date? = nil,
        addedAt: Date = Date(),
        bookmarkData: Data? = nil,
        httpHeaders: [String: String] = [:]
    ) {
        self.id = id
        self.title = title
        self.urlString = urlString
        self.isRemote = isRemote
        self.hostLabel = hostLabel
        self.durationSeconds = durationSeconds
        self.lastPositionSeconds = lastPositionSeconds
        self.lastPlayedAt = lastPlayedAt
        self.addedAt = addedAt
        self.bookmarkData = bookmarkData
        self.httpHeaders = httpHeaders
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        title = try c.decode(String.self, forKey: .title)
        urlString = try c.decode(String.self, forKey: .urlString)
        isRemote = try c.decode(Bool.self, forKey: .isRemote)
        hostLabel = try c.decodeIfPresent(String.self, forKey: .hostLabel) ?? "Local"
        durationSeconds = try c.decodeIfPresent(Double.self, forKey: .durationSeconds) ?? 0
        lastPositionSeconds = try c.decodeIfPresent(Double.self, forKey: .lastPositionSeconds) ?? 0
        lastPlayedAt = try c.decodeIfPresent(Date.self, forKey: .lastPlayedAt)
        addedAt = try c.decodeIfPresent(Date.self, forKey: .addedAt) ?? Date()
        bookmarkData = try c.decodeIfPresent(Data.self, forKey: .bookmarkData)
        httpHeaders = try c.decodeIfPresent([String: String].self, forKey: .httpHeaders) ?? [:]
    }

    var progressFraction: Double {
        guard durationSeconds > 0 else { return 0 }
        return min(max(lastPositionSeconds / durationSeconds, 0), 1)
    }

    var resolvedURL: URL? {
        if let bookmarkData {
            var isStale = false
            if let restored = try? URL(
                resolvingBookmarkData: bookmarkData,
                options: [],
                relativeTo: nil,
                bookmarkDataIsStale: &isStale
            ) {
                return restored
            }
        }
        return URLValidator.validatedPlayableURL(urlString)
    }
}

struct StreamHistoryEntry: Identifiable, Codable, Hashable {
    let id: UUID
    var urlString: String
    var title: String
    var hostLabel: String
    var playedAt: Date
    var headers: [String: String]

    enum CodingKeys: String, CodingKey {
        case id, urlString, title, hostLabel, playedAt, headers
    }

    init(
        id: UUID = UUID(),
        urlString: String,
        title: String,
        hostLabel: String,
        playedAt: Date = Date(),
        headers: [String: String] = [:]
    ) {
        self.id = id
        self.urlString = urlString
        self.title = title
        self.hostLabel = hostLabel
        self.playedAt = playedAt
        self.headers = headers
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        urlString = try c.decode(String.self, forKey: .urlString)
        title = try c.decode(String.self, forKey: .title)
        hostLabel = try c.decodeIfPresent(String.self, forKey: .hostLabel) ?? "Stream"
        playedAt = try c.decodeIfPresent(Date.self, forKey: .playedAt) ?? Date()
        headers = try c.decodeIfPresent([String: String].self, forKey: .headers) ?? [:]
    }
}

struct KryptonBackupPayload: Codable {
    var version: Int
    var exportedAt: Date
    var displayName: String
    var customInterests: [String]
    var streamHistory: [StreamHistoryEntry]
    var libraryMetadata: [MediaItem]
}

enum URLValidator {
    private static let allowedSchemes: Set<String> = ["http", "https", "rtsp", "rtmp", "file"]

    static func normalize(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        if trimmed.hasPrefix("//") {
            return "https:\(trimmed)"
        }
        if trimmed.contains("://") {
            return trimmed
        }
        return "https://\(trimmed)"
    }

    static func validatedPlayableURL(_ raw: String) -> URL? {
        let normalized = normalize(raw)
        guard !normalized.isEmpty else { return nil }
        guard !normalized.unicodeScalars.contains(where: { $0 == "\n" || $0 == "\r" || $0 == "\0" }) else {
            return nil
        }
        guard let components = URLComponents(string: normalized),
              let scheme = components.scheme?.lowercased(),
              allowedSchemes.contains(scheme) else {
            return nil
        }
        if scheme == "file" {
            return components.url
        }
        guard let host = components.host, !host.isEmpty else { return nil }
        if let port = components.port, !(1...65535).contains(port) {
            return nil
        }
        return components.url
    }

    static func hostLabel(for raw: String) -> String {
        guard let url = validatedPlayableURL(raw), let host = url.host?.lowercased() else {
            return "Stream"
        }
        return host.replacingOccurrences(of: "www.", with: "")
    }
}
