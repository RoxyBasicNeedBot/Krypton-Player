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
        bookmarkData: Data? = nil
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

    init(
        id: UUID = UUID(),
        urlString: String,
        title: String,
        hostLabel: String,
        playedAt: Date = Date()
    ) {
        self.id = id
        self.urlString = urlString
        self.title = title
        self.hostLabel = hostLabel
        self.playedAt = playedAt
    }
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
