#if os(iOS)
import Combine
import Foundation
#if canImport(TDLibFramework)
import TDLibFramework
#endif

enum TelegramAuthState: Equatable {
    case unconfigured
    case initializing
    case waitPhoneNumber
    case waitCode
    case waitPassword
    case ready
    case loggingOut
    case error(String)
}

struct TelegramChatItem: Identifiable, Hashable {
    let id: Int64
    let title: String
    let isChannel: Bool
    let unreadCount: Int
}

struct TelegramVideoItem: Identifiable, Hashable {
    let id: String
    let chatId: Int64
    let messageId: Int64
    let fileId: Int32
    let title: String
    let fileName: String
    let mimeType: String
    let sizeBytes: Int64
    let durationSeconds: Int
    var downloadedBytes: Int64
    var localPath: String
    var isDownloading: Bool
    var isCompleted: Bool

    var progress: Double {
        guard sizeBytes > 0 else { return 0 }
        return min(max(Double(downloadedBytes) / Double(sizeBytes), 0), 1)
    }
}

/// Native Swift TDLib Cloud client backed by `Swiftgram/TDLibFramework`.
/// Credentials (`API_ID`, `API_HASH`) are injected solely via GitHub Actions secrets.
@MainActor
final class TDLibClient: ObservableObject {
    static let shared = TDLibClient()

    @Published var authState: TelegramAuthState = .unconfigured
    @Published var currentUserLabel: String = ""
    @Published var chats: [TelegramChatItem] = []
    @Published var videos: [TelegramVideoItem] = []
    @Published var activeDownloads: [TelegramVideoItem] = []
    @Published var statusMessage: String?

    private var clientId: Int32 = 0
    private var receiveTask: Task<Void, Never>?
    private var fileProgress: [Int32: (downloaded: Int64, path: String, active: Bool, completed: Bool)] = [:]

    var isTDLibLinked: Bool {
        #if canImport(TDLibFramework)
        return true
        #else
        return false
        #endif
    }

    func startIfConfigured() {
        #if canImport(TDLibFramework)
        guard KryptonSecrets.hasBundledTelegram else {
            authState = .unconfigured
            return
        }
        guard clientId == 0 else { return }
        authState = .initializing
        clientId = td_create_client_id()
        send([
            "@type": "setLogVerbosityLevel",
            "new_verbosity_level": 1,
        ])
        startReceiveLoop()
        #else
        authState = .unconfigured
        #endif
    }

    func submitPhoneNumber(_ phone: String) {
        let cleaned = phone.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return }
        statusMessage = "Sending verification code..."
        send([
            "@type": "setAuthenticationPhoneNumber",
            "phone_number": cleaned,
        ])
    }

    func submitCode(_ code: String) {
        let cleaned = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return }
        statusMessage = "Verifying code..."
        send([
            "@type": "checkAuthenticationCode",
            "code": cleaned,
        ])
    }

    func submitPassword(_ password: String) {
        guard !password.isEmpty else { return }
        statusMessage = "Checking 2FA password..."
        send([
            "@type": "checkAuthenticationPassword",
            "password": password,
        ])
    }

    func logout() {
        authState = .loggingOut
        send(["@type": "logOut"])
    }

    func loadChats(limit: Int = 50) {
        guard authState == .ready else { return }
        send([
            "@type": "loadChats",
            "chat_list": ["@type": "chatListMain"],
            "limit": limit,
        ])
        send([
            "@type": "getChats",
            "chat_list": ["@type": "chatListMain"],
            "limit": limit,
        ])
    }

    func loadVideos(in chatId: Int64, limit: Int = 50) {
        guard authState == .ready else { return }
        send([
            "@type": "searchChatMessages",
            "chat_id": chatId,
            "query": "",
            "from_message_id": 0,
            "offset": 0,
            "limit": limit,
            "filter": ["@type": "searchMessagesFilterVideo"],
        ])
    }

    func startDownload(fileId: Int32, priority: Int = 16, synchronous: Bool = false) {
        send([
            "@type": "downloadFile",
            "file_id": fileId,
            "priority": priority,
            "offset": 0,
            "limit": 0,
            "synchronous": synchronous,
        ])
    }

    func cancelDownload(fileId: Int32) {
        send([
            "@type": "cancelDownloadFile",
            "file_id": fileId,
            "only_if_pending": false,
        ])
    }

    func prepareStreamingURL(for video: TelegramVideoItem) async -> URL? {
        startDownload(fileId: video.fileId, priority: 32)
        // Wait briefly for TDLib to create the local backing file before registering proxy.
        var resolvedPath = fileProgress[video.fileId]?.path ?? video.localPath
        if resolvedPath.isEmpty {
            for _ in 0..<24 {
                try? await Task.sleep(nanoseconds: 250_000_000)
                if let p = fileProgress[video.fileId]?.path, !p.isEmpty {
                    resolvedPath = p
                    break
                }
            }
        }
        guard !resolvedPath.isEmpty else { return nil }
        let token = "tg_\(video.chatId)_\(video.fileId)"
        return await TelegramStreamProxy.shared.registerStream(
            token: token,
            localPath: resolvedPath,
            expectedSize: video.sizeBytes,
            mimeType: video.mimeType.isEmpty ? "video/mp4" : video.mimeType
        ) { [weak self] offset, minBytes in
            guard let self else { return false }
            for _ in 0..<48 {
                let ok = await MainActor.run {
                    if let state = self.fileProgress[video.fileId] {
                        return state.completed || state.downloaded >= offset + minBytes
                    }
                    return false
                }
                if ok { return true }
                try? await Task.sleep(nanoseconds: 250_000_000)
            }
            return false
        }
    }

    func stopAll() {
        receiveTask?.cancel()
        receiveTask = nil
    }

    private func send(_ object: [String: Any]) {
        #if canImport(TDLibFramework)
        guard clientId != 0,
              let data = try? JSONSerialization.data(withJSONObject: object),
              let json = String(data: data, encoding: .utf8) else {
            return
        }
        td_send(clientId, json)
        #endif
    }

    private func startReceiveLoop() {
        #if canImport(TDLibFramework)
        receiveTask?.cancel()
        receiveTask = Task.detached(priority: .utility) { [weak self] in
            while !Task.isCancelled {
                guard let raw = td_receive(0.5) else { continue }
                let str = String(cString: raw)
                guard let data = str.data(using: .utf8),
                      let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                    continue
                }
                await self?.handleUpdate(dict)
            }
        }
        #endif
    }

    private func handleUpdate(_ obj: [String: Any]) {
        guard let type = obj["@type"] as? String else { return }
        switch type {
        case "updateAuthorizationState":
            if let state = obj["authorization_state"] as? [String: Any],
               let stateType = state["@type"] as? String {
                handleAuthState(stateType)
            }
        case "error":
            let message = obj["message"] as? String ?? "Telegram error"
            statusMessage = message
        case "user":
            let first = obj["first_name"] as? String ?? ""
            let last = obj["last_name"] as? String ?? ""
            let name = "\(first) \(last)".trimmingCharacters(in: .whitespaces)
            if !name.isEmpty { currentUserLabel = name }
        case "chat":
            if let id = (obj["id"] as? NSNumber)?.int64Value, let title = obj["title"] as? String {
                let unread = (obj["unread_count"] as? NSNumber)?.intValue ?? 0
                let typeDict = obj["type"] as? [String: Any]
                let isChannel = (typeDict?["is_channel"] as? Bool) ?? false
                let item = TelegramChatItem(id: id, title: title, isChannel: isChannel, unreadCount: unread)
                if let idx = chats.firstIndex(where: { $0.id == id }) {
                    chats[idx] = item
                } else {
                    chats.append(item)
                }
            }
        case "chats":
            if let rawIds = obj["chat_ids"] as? [Any] {
                for rawId in rawIds {
                    if let cid = (rawId as? NSNumber)?.int64Value {
                        send(["@type": "getChat", "chat_id": cid])
                    }
                }
            }
        case "foundChatMessages":
            if let messages = obj["messages"] as? [[String: Any]] {
                for msg in messages {
                    parseVideoMessage(msg)
                }
            }
        case "updateFile":
            if let file = obj["file"] as? [String: Any] {
                updateFileState(file)
            }
        default:
            break
        }
    }

    private func handleAuthState(_ stateType: String) {
        switch stateType {
        case "authorizationStateWaitTdlibParameters":
            let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
                ?? FileManager.default.temporaryDirectory
            let dbPath = base.appendingPathComponent("TDLib/db", isDirectory: true).path
            let filesPath = base.appendingPathComponent("TDLib/files", isDirectory: true).path
            try? FileManager.default.createDirectory(atPath: dbPath, withIntermediateDirectories: true)
            try? FileManager.default.createDirectory(atPath: filesPath, withIntermediateDirectories: true)
            send([
                "@type": "setTdlibParameters",
                "use_test_dc": false,
                "database_directory": dbPath,
                "files_directory": filesPath,
                "database_encryption_key": "",
                "use_file_database": true,
                "use_chat_info_database": true,
                "use_message_database": true,
                "use_secret_chats": false,
                "api_id": KryptonSecrets.telegramAPIID,
                "api_hash": KryptonSecrets.telegramAPIHash,
                "system_language_code": Locale.current.language.languageCode?.identifier ?? "en",
                "device_model": "iPhone",
                "system_version": "iOS",
                "application_version": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.16.155",
            ])
        case "authorizationStateWaitPhoneNumber":
            statusMessage = nil
            authState = .waitPhoneNumber
        case "authorizationStateWaitCode":
            statusMessage = nil
            authState = .waitCode
        case "authorizationStateWaitPassword":
            statusMessage = nil
            authState = .waitPassword
        case "authorizationStateReady":
            statusMessage = nil
            authState = .ready
            send(["@type": "getMe"])
            loadChats()
        case "authorizationStateClosed":
            clientId = 0
            chats = []
            videos = []
            activeDownloads = []
            authState = .waitPhoneNumber
        default:
            break
        }
    }

    private func parseVideoMessage(_ msg: [String: Any]) {
        guard let chatId = (msg["chat_id"] as? NSNumber)?.int64Value,
              let messageId = (msg["id"] as? NSNumber)?.int64Value,
              let content = msg["content"] as? [String: Any],
              content["@type"] as? String == "messageVideo",
              let videoDict = content["video"] as? [String: Any],
              let fileDict = videoDict["video"] as? [String: Any],
              let fileId = (fileDict["id"] as? NSNumber)?.int32Value else {
            return
        }
        let fileName = videoDict["file_name"] as? String ?? "Telegram Video"
        let captionText = ((content["caption"] as? [String: Any])?["text"] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let title = captionText.isEmpty ? fileName : captionText
        let mime = videoDict["mime_type"] as? String ?? "video/mp4"
        let size = (fileDict["expected_size"] as? NSNumber)?.int64Value
            ?? (fileDict["size"] as? NSNumber)?.int64Value ?? 0
        let duration = videoDict["duration"] as? Int ?? 0
        let local = fileDict["local"] as? [String: Any]
        let path = local?["path"] as? String ?? ""
        let downloaded = (local?["downloaded_size"] as? NSNumber)?.int64Value ?? 0
        let isDownloading = (local?["is_downloading_active"] as? Bool) ?? false
        let isCompleted = (local?["is_downloading_completed"] as? Bool) ?? false

        let item = TelegramVideoItem(
            id: "\(chatId)_\(messageId)",
            chatId: chatId,
            messageId: messageId,
            fileId: fileId,
            title: title,
            fileName: fileName,
            mimeType: mime,
            sizeBytes: size,
            durationSeconds: duration,
            downloadedBytes: downloaded,
            localPath: path,
            isDownloading: isDownloading,
            isCompleted: isCompleted
        )
        fileProgress[fileId] = (downloaded, path, isDownloading, isCompleted)
        if let idx = videos.firstIndex(where: { $0.id == item.id }) {
            videos[idx] = item
        } else {
            videos.append(item)
        }
        syncDownloadsList()
    }

    private func updateFileState(_ file: [String: Any]) {
        guard let fileId = (file["id"] as? NSNumber)?.int32Value,
              let local = file["local"] as? [String: Any] else {
            return
        }
        let path = local["path"] as? String ?? ""
        let downloaded = (local["downloaded_size"] as? NSNumber)?.int64Value ?? 0
        let active = (local["is_downloading_active"] as? Bool) ?? false
        let completed = (local["is_downloading_completed"] as? Bool) ?? false
        fileProgress[fileId] = (downloaded, path, active, completed)

        for idx in videos.indices where videos[idx].fileId == fileId {
            videos[idx].downloadedBytes = downloaded
            videos[idx].localPath = path
            videos[idx].isDownloading = active
            videos[idx].isCompleted = completed
        }
        syncDownloadsList()
    }

    private func syncDownloadsList() {
        activeDownloads = videos.filter { $0.isDownloading || $0.isCompleted }
    }
}
#endif
