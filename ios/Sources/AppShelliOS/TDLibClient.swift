#if os(iOS)
import Combine
import Foundation
#if canImport(TDLibFramework)
import TDLibFramework
#endif

enum TelegramAuthState: Equatable {
    case idle
    case initializing
    case ready
    case loggingOut
    case error(String)
}

/// Native Swift TDLib Cloud client backed by `Swiftgram/TDLibFramework`.
/// Uses Android-matching Bot Token verification (`checkAuthenticationBotToken`) — no phone login.
@MainActor
final class TDLibClient: ObservableObject {
    static let shared = TDLibClient()

    @Published var authState: TelegramAuthState = .idle
    @Published var statusMessage: String?

    private var clientId: Int32 = 0
    private var activeBotToken: String = ""
    private var activeAPIId: Int = 0
    private var activeAPIHash: String = ""
    private var receiveTask: Task<Void, Never>?
    private var fileProgress: [Int32: (downloaded: Int64, path: String, active: Bool, completed: Bool)] = [:]

    var isTDLibLinked: Bool {
        #if canImport(TDLibFramework)
        return true
        #else
        return false
        #endif
    }

    func initializeWithBotToken(botToken: String, apiId: Int, apiHash: String) {
        #if canImport(TDLibFramework)
        let cleanToken = botToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let resolvedId = apiId > 0 ? apiId : KryptonSecrets.telegramAPIID
        let resolvedHash = apiHash.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? KryptonSecrets.telegramAPIHash
            : apiHash.trimmingCharacters(in: .whitespacesAndNewlines)

        guard !cleanToken.isEmpty, resolvedId > 0, !resolvedHash.isEmpty else {
            authState = .idle
            return
        }
        if clientId != 0 && activeBotToken == cleanToken && activeAPIId == resolvedId && authState == .ready {
            return
        }

        shutdown()
        activeBotToken = cleanToken
        activeAPIId = resolvedId
        activeAPIHash = resolvedHash
        authState = .initializing
        statusMessage = "Connecting TDLib bot session…"
        clientId = td_create_client_id()
        send([
            "@type": "setLogVerbosityLevel",
            "new_verbosity_level": 1,
        ])
        startReceiveLoop()
        #else
        authState = .idle
        #endif
    }

    func shutdown() {
        receiveTask?.cancel()
        receiveTask = nil
        if clientId != 0 {
            send(["@type": "close"])
        }
        clientId = 0
        activeBotToken = ""
        activeAPIId = 0
        activeAPIHash = ""
        fileProgress.removeAll()
        authState = .idle
        statusMessage = nil
    }

    func logout() {
        authState = .loggingOut
        send(["@type": "logOut"])
        shutdown()
    }

    func startDownload(fileId: Int32, priority: Int = 16) {
        send([
            "@type": "downloadFile",
            "file_id": fileId,
            "priority": priority,
            "offset": 0,
            "limit": 0,
            "synchronous": false,
        ])
    }

    func cancelDownload(fileId: Int32) {
        send([
            "@type": "cancelDownloadFile",
            "file_id": fileId,
            "only_if_pending": false,
        ])
    }

    func prepareStreamingURL(fileId: Int32, chatId: Int64, expectedSize: Int64, mimeType: String) async -> URL? {
        guard authState == .ready else { return nil }
        startDownload(fileId: fileId, priority: 32)
        var resolvedPath = fileProgress[fileId]?.path ?? ""
        if resolvedPath.isEmpty {
            for _ in 0..<24 {
                try? await Task.sleep(nanoseconds: 250_000_000)
                if let p = fileProgress[fileId]?.path, !p.isEmpty {
                    resolvedPath = p
                    break
                }
            }
        }
        guard !resolvedPath.isEmpty else { return nil }
        let token = "tg_\(chatId)_\(fileId)"
        return await TelegramStreamProxy.shared.registerStream(
            token: token,
            localPath: resolvedPath,
            expectedSize: expectedSize,
            mimeType: mimeType.isEmpty ? "video/mp4" : mimeType
        ) { [weak self] offset, minBytes in
            guard let self else { return false }
            for _ in 0..<48 {
                let ok = await MainActor.run {
                    if let state = self.fileProgress[fileId] {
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
            let message = obj["message"] as? String ?? "TDLib error"
            statusMessage = message
        case "updateFile":
            if let file = obj["file"] as? [String: Any],
               let fileId = (file["id"] as? NSNumber)?.int32Value,
               let local = file["local"] as? [String: Any] {
                let path = local["path"] as? String ?? ""
                let downloaded = (local["downloaded_size"] as? NSNumber)?.int64Value ?? 0
                let active = (local["is_downloading_active"] as? Bool) ?? false
                let completed = (local["is_downloading_completed"] as? Bool) ?? false
                fileProgress[fileId] = (downloaded, path, active, completed)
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
                "api_id": activeAPIId,
                "api_hash": activeAPIHash,
                "system_language_code": Locale.current.language.languageCode?.identifier ?? "en",
                "device_model": "iPhone",
                "system_version": "iOS",
                "application_version": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.16.156",
            ])
        case "authorizationStateWaitPhoneNumber":
            if !activeBotToken.isEmpty {
                send([
                    "@type": "checkAuthenticationBotToken",
                    "token": activeBotToken,
                ])
            } else {
                authState = .error("Bot token missing from verification response.")
            }
        case "authorizationStateReady":
            statusMessage = nil
            authState = .ready
        case "authorizationStateClosed":
            clientId = 0
            authState = .idle
        default:
            break
        }
    }
}
#endif
