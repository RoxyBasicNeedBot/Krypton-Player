#if os(iOS)
import AVFoundation
import Combine
import CoreMedia
import Foundation
import UniformTypeIdentifiers

struct KryptonLocalFolder: Identifiable, Hashable {
    let id: String
    let name: String
    let url: URL
    let videoCount: Int
    let isAppDocuments: Bool
    let isSecurityScoped: Bool
}

struct KryptonLocalVideo: Identifiable, Hashable {
    let id: String
    let title: String
    let url: URL
    let fileExtension: String
    let sizeBytes: Int64
    let modifiedDate: Date
    let isSecurityScoped: Bool
}

/// Manages local media inside `On My iPhone / Krypton Player` (Documents) plus
/// user-picked Files app folders/videos persisted via security-scoped bookmarks.
@MainActor
final class KryptonLocalMediaStore: ObservableObject {
    static let shared = KryptonLocalMediaStore()

    private static let folderBookmarksKey = "dev.roxy.kryptonplayer.ios.localFolderBookmarks"
    private static let fileBookmarksKey = "dev.roxy.kryptonplayer.ios.localFileBookmarks"
    static let supportedExtensions: Set<String> = [
        "mp4", "mkv", "mov", "m4v", "avi", "webm", "ts", "flv", "wmv", "mpeg", "mpg",
        "mp3", "m4a", "flac", "wav", "aac", "ogg", "opus",
    ]

    static var supportedContentTypes: [UTType] {
        var types: [UTType] = [.movie, .video, .audiovisualContent, .audio, .mpeg4Movie, .quickTimeMovie]
        if let mkv = UTType(filenameExtension: "mkv") { types.append(mkv) }
        if let webm = UTType(filenameExtension: "webm") { types.append(webm) }
        return types
    }

    @Published private(set) var folders: [KryptonLocalFolder] = []
    @Published private(set) var videos: [KryptonLocalVideo] = []
    @Published var lastError: String?

    private let defaults = UserDefaults.standard

    var documentsURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
    }

    func reload() {
        var foundFolders: [KryptonLocalFolder] = []
        var foundVideos: [KryptonLocalVideo] = []

        // 1. App Documents folder (always available via iOS Files / Finder sharing).
        let docs = documentsURL
        let docContents = listMedia(in: docs, securityScoped: false)
        foundFolders.append(
            KryptonLocalFolder(
                id: "app_documents",
                name: "On My iPhone",
                url: docs,
                videoCount: docContents.videos.count,
                isAppDocuments: true,
                isSecurityScoped: false
            )
        )
        foundFolders.append(contentsOf: docContents.subfolders)
        foundVideos.append(contentsOf: docContents.videos)

        // 2. Persisted external folders added through the Files picker.
        for (index, bookmark) in loadBookmarks(forKey: Self.folderBookmarksKey).enumerated() {
            guard let url = resolveBookmark(bookmark) else { continue }
            let accessed = url.startAccessingSecurityScopedResource()
            defer { if accessed { url.stopAccessingSecurityScopedResource() } }
            let count = listMedia(in: url, securityScoped: true).videos.count
            foundFolders.append(
                KryptonLocalFolder(
                    id: "ext_folder_\(index)_\(url.path)",
                    name: url.lastPathComponent.isEmpty ? "Folder" : url.lastPathComponent,
                    url: url,
                    videoCount: count,
                    isAppDocuments: false,
                    isSecurityScoped: true
                )
            )
        }

        // 3. Persisted standalone video files added through the Files picker.
        for (index, bookmark) in loadBookmarks(forKey: Self.fileBookmarksKey).enumerated() {
            guard let url = resolveBookmark(bookmark) else { continue }
            let accessed = url.startAccessingSecurityScopedResource()
            defer { if accessed { url.stopAccessingSecurityScopedResource() } }
            if let video = makeVideo(from: url, isSecurityScoped: true, idPrefix: "ext_\(index)_") {
                if !foundVideos.contains(where: { $0.url.path == video.url.path }) {
                    foundVideos.append(video)
                }
            }
        }

        folders = foundFolders
        videos = foundVideos.sorted { $0.modifiedDate > $1.modifiedDate }
    }

    func videos(in folder: KryptonLocalFolder) -> [KryptonLocalVideo] {
        let accessed = folder.isSecurityScoped ? folder.url.startAccessingSecurityScopedResource() : false
        defer { if accessed { folder.url.stopAccessingSecurityScopedResource() } }
        return listMedia(in: folder.url, securityScoped: folder.isSecurityScoped).videos
            .sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
    }

    func addExternalURL(_ url: URL) {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }

        var isDir: ObjCBool = false
        let exists = FileManager.default.fileExists(atPath: url.path, isDirectory: &isDir)
        guard exists else {
            lastError = "Selected item could not be opened."
            return
        }

        do {
            let bookmark = try url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil)
            let key = isDir.boolValue ? Self.folderBookmarksKey : Self.fileBookmarksKey
            var existing = loadBookmarks(forKey: key)
            let existingPaths = Set(existing.compactMap { resolveBookmark($0)?.path })
            if !existingPaths.contains(url.path) {
                existing.append(bookmark)
                defaults.set(existing, forKey: key)
            }
            lastError = nil
            reload()
        } catch {
            lastError = "Could not save folder access: \(error.localizedDescription)"
        }
    }

    func removeFolder(_ folder: KryptonLocalFolder) {
        guard folder.isSecurityScoped else { return }
        let kept = loadBookmarks(forKey: Self.folderBookmarksKey).filter { data in
            resolveBookmark(data)?.path != folder.url.path
        }
        defaults.set(kept, forKey: Self.folderBookmarksKey)
        reload()
    }

    func loadDuration(for video: KryptonLocalVideo) async -> Double? {
        let accessed = video.isSecurityScoped ? video.url.startAccessingSecurityScopedResource() : false
        defer { if accessed { video.url.stopAccessingSecurityScopedResource() } }
        let asset = AVURLAsset(url: video.url)
        guard let duration = try? await asset.load(.duration) else { return nil }
        let seconds = CMTimeGetSeconds(duration)
        return seconds.isFinite && seconds > 0 ? seconds : nil
    }

    private func listMedia(in directory: URL, securityScoped: Bool) -> (subfolders: [KryptonLocalFolder], videos: [KryptonLocalVideo]) {
        guard let entries = try? FileManager.default.contentsOfDirectory(
            at: directory,
            includingPropertiesForKeys: [.isDirectoryKey, .fileSizeKey, .contentModificationDateKey],
            options: [.skipsHiddenFiles]
        ) else {
            return ([], [])
        }

        var subfolders: [KryptonLocalFolder] = []
        var items: [KryptonLocalVideo] = []

        for entry in entries {
            let values = try? entry.resourceValues(forKeys: [.isDirectoryKey])
            if values?.isDirectory == true {
                let nestedCount = listMedia(in: entry, securityScoped: securityScoped).videos.count
                subfolders.append(
                    KryptonLocalFolder(
                        id: "dir_\(entry.path)",
                        name: entry.lastPathComponent,
                        url: entry,
                        videoCount: nestedCount,
                        isAppDocuments: false,
                        isSecurityScoped: securityScoped
                    )
                )
            } else if let video = makeVideo(from: entry, isSecurityScoped: securityScoped) {
                items.append(video)
            }
        }
        return (subfolders.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }, items)
    }

    private func makeVideo(from url: URL, isSecurityScoped: Bool, idPrefix: String = "") -> KryptonLocalVideo? {
        let ext = url.pathExtension.lowercased()
        guard Self.supportedExtensions.contains(ext) else { return nil }
        let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
        let size = Int64(values?.fileSize ?? 0)
        let date = values?.contentModificationDate ?? .distantPast
        return KryptonLocalVideo(
            id: "\(idPrefix)\(url.path)",
            title: url.deletingPathExtension().lastPathComponent,
            url: url,
            fileExtension: ext.uppercased(),
            sizeBytes: size,
            modifiedDate: date,
            isSecurityScoped: isSecurityScoped
        )
    }

    private func loadBookmarks(forKey key: String) -> [Data] {
        defaults.array(forKey: key) as? [Data] ?? []
    }

    private func resolveBookmark(_ data: Data) -> URL? {
        var stale = false
        return try? URL(resolvingBookmarkData: data, options: [], relativeTo: nil, bookmarkDataIsStale: &stale)
    }

    static func formatBytes(_ bytes: Int64) -> String {
        guard bytes > 0 else { return "—" }
        return ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }

    static func formatDuration(_ seconds: Double) -> String {
        let total = max(0, Int(seconds))
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}
#endif
