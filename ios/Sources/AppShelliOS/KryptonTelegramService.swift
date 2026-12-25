#if os(iOS)
import Combine
import Foundation

struct KryptonTelegramStreamConfig: Codable, Equatable {
    let bot_token: String?
    let api_id: Int?
    let api_hash: String?
}

struct KryptonTelegramAuthResponse: Codable {
    let success: Bool
    let user_id: Int64?
    let username: String?
    let first_name: String?
    let profile_photo: String?
    let stream_config: KryptonTelegramStreamConfig?
}

struct KryptonTelegramProfile: Codable, Equatable {
    let userId: Int64
    let username: String
    let firstName: String
    let profilePhoto: String
}

struct KryptonTelegramVideo: Identifiable, Hashable, Codable {
    let id: String
    let dbId: String?
    let fileId: String
    let fileName: String
    let mimeType: String
    let fileSize: Int64
    let durationSeconds: Double
    let chatId: Int64?
    let messageId: Int64?
    let thumbUrl: String?

    var isImage: Bool {
        let lowerMime = mimeType.lowercased()
        if lowerMime.hasPrefix("image/") { return true }
        let ext = (fileName as NSString).pathExtension.lowercased()
        return ["jpg", "jpeg", "png", "gif", "webp", "bmp", "tiff", "svg", "heic", "heif"].contains(ext)
    }

    var formattedSize: String {
        guard fileSize > 0 else { return "" }
        return ByteCountFormatter.string(fromByteCount: fileSize, countStyle: .file)
    }

    var formattedDuration: String {
        guard durationSeconds > 0, !isImage else { return "" }
        let total = Int(durationSeconds)
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}

struct KryptonTelegramChannel: Identifiable, Hashable, Codable {
    let id: Int64
    let title: String
    let username: String
    let videoCount: Int
}

private struct RawVideoResponse: Decodable {
    let videos: [RawVideoDTO]?
}

private struct RawVideoDTO: Decodable {
    let id: String?
    let db_id: String?
    let file_id: String?
    let file_name: String?
    let mime_type: String?
    let file_size: Int64?
    let duration: Double?
    let user_id: Int64?
    let chat_id: Int64?
    let channel_id: Int64?
    let message_id: Int64?
    let thumb_url: String?
    let thumb_file_id: String?
}

private struct RawChannelsResponse: Decodable {
    let channels: [RawChannelDTO]?
}

private struct RawChannelDTO: Decodable {
    let channel_id: Int64?
    let id: Int64?
    let title: String?
    let channel_title: String?
    let username: String?
    let channel_username: String?
    let video_count: Int?
    let count: Int?
}

/// Token-based Telegram Cloud service matching Android's `TelegramApi` + `TelegramRepository` + `TelegramViewModel`.
/// Authenticates strictly via linking code (`ARCH-XXXX`) against `ARCH_API_URL` with `X-Arch-Client-Key`.
@MainActor
final class KryptonTelegramService: ObservableObject {
    static let shared = KryptonTelegramService()

    private let defaults = UserDefaults(suiteName: "dev.roxy.kryptonplayer.ios.telegram") ?? .standard
    private let tokenKey = "linked_token"
    private let profileKey = "linked_profile"
    private let streamConfigKey = "linked_stream_config"

    @Published var token: String = ""
    @Published var profile: KryptonTelegramProfile?
    @Published var cloudVideos: [KryptonTelegramVideo] = []
    @Published var channels: [KryptonTelegramChannel] = []
    @Published var channelVideos: [KryptonTelegramVideo] = []
    @Published var selectedChannel: KryptonTelegramChannel?
    @Published var isLinking = false
    @Published var isLoadingVideos = false
    @Published var isLoadingChannels = false
    @Published var isLoadingChannelVideos = false
    @Published var linkError: String?
    @Published var statusMessage: String?

    var isLinked: Bool { !token.isEmpty }

    var baseURL: String {
        let raw = KryptonSecrets.archAPIURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty, let url = URL(string: raw), url.scheme != nil, url.host != nil else {
            return ""
        }
        return raw.hasSuffix("/") ? raw : raw + "/"
    }

    var clientKey: String {
        KryptonSecrets.archClientKey.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var hasBackendConfig: Bool { !baseURL.isEmpty }

    var authHeaders: [String: String] {
        var headers: [String: String] = ["User-Agent": "KryptonPlayer/1.0 (iOS)"]
        if !clientKey.isEmpty {
            headers["X-Arch-Client-Key"] = clientKey
        }
        return headers
    }

    private init() {
        restoreSession()
    }

    /// Exact port of Android's `TelegramViewModel.cleanToken`.
    static func cleanToken(_ raw: String) -> String {
        var t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let range = t.range(of: "/start ") {
            t = String(t[range.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let range = t.range(of: "/token ") {
            t = String(t[range.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let range = t.range(of: "start=") {
            t = String(t[range.upperBound...])
                .components(separatedBy: "&").first?
                .components(separatedBy: " ").first?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        }
        if let range = t.range(of: "token=") {
            t = String(t[range.upperBound...])
                .components(separatedBy: "&").first?
                .components(separatedBy: " ").first?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        }
        return t
            .replacingOccurrences(of: "\"", with: "")
            .replacingOccurrences(of: "'", with: "")
            .replacingOccurrences(of: "\r", with: "")
            .replacingOccurrences(of: "\n", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    func restoreSession() {
        guard let saved = defaults.string(forKey: tokenKey), !saved.isEmpty else { return }
        token = saved
        if let data = defaults.data(forKey: profileKey),
           let decoded = try? JSONDecoder().decode(KryptonTelegramProfile.self, from: data) {
            profile = decoded
        }
        if let cfgData = defaults.data(forKey: streamConfigKey),
           let cfg = try? JSONDecoder().decode(KryptonTelegramStreamConfig.self, from: cfgData),
           let botToken = cfg.bot_token, !botToken.isEmpty {
            TDLibClient.shared.initializeWithBotToken(
                botToken: botToken,
                apiId: cfg.api_id ?? KryptonSecrets.telegramAPIID,
                apiHash: cfg.api_hash ?? KryptonSecrets.telegramAPIHash
            )
        }
    }

    func linkAccount(rawInput: String) async -> Bool {
        let clean = Self.cleanToken(rawInput)
        guard !clean.isEmpty else {
            linkError = "Token cannot be empty"
            return false
        }
        guard hasBackendConfig else {
            linkError = "Backend API URL (`ARCH_API_URL`) is missing in this build."
            return false
        }

        isLinking = true
        linkError = nil
        defer { isLinking = false }

        do {
            guard let url = endpointURL(path: "api/auth/verify", query: ["token": clean]) else {
                linkError = "Invalid backend URL"
                return false
            }
            let (data, response) = try await fetchData(url: url)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                linkError = "Invalid or expired linking code. Send /token to @kryptonplayerbot."
                return false
            }
            let auth = try JSONDecoder().decode(KryptonTelegramAuthResponse.self, from: data)
            guard auth.success else {
                linkError = "Invalid or banned linking code."
                return false
            }

            let rawUsername = (auth.username ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let cleanUsername = rawUsername.caseInsensitiveCompare("Unknown") == .orderedSame ? "" : rawUsername
            let linkedProfile = KryptonTelegramProfile(
                userId: auth.user_id ?? 0,
                username: cleanUsername,
                firstName: auth.first_name ?? "",
                profilePhoto: auth.profile_photo ?? ""
            )

            token = clean
            profile = linkedProfile
            cloudVideos = []
            channels = []
            selectedChannel = nil
            channelVideos = []
            defaults.set(clean, forKey: tokenKey)
            if let encoded = try? JSONEncoder().encode(linkedProfile) {
                defaults.set(encoded, forKey: profileKey)
            }

            if let cfg = auth.stream_config, let botToken = cfg.bot_token, !botToken.isEmpty {
                if let cfgData = try? JSONEncoder().encode(cfg) {
                    defaults.set(cfgData, forKey: streamConfigKey)
                }
                TDLibClient.shared.initializeWithBotToken(
                    botToken: botToken,
                    apiId: cfg.api_id ?? KryptonSecrets.telegramAPIID,
                    apiHash: cfg.api_hash ?? KryptonSecrets.telegramAPIHash
                )
            } else {
                defaults.removeObject(forKey: streamConfigKey)
                TDLibClient.shared.shutdown()
            }

            await refreshAll()
            return true
        } catch {
            linkError = error.localizedDescription
            return false
        }
    }

    func disconnect() {
        token = ""
        profile = nil
        cloudVideos = []
        channels = []
        channelVideos = []
        selectedChannel = nil
        linkError = nil
        statusMessage = nil
        defaults.removeObject(forKey: tokenKey)
        defaults.removeObject(forKey: profileKey)
        defaults.removeObject(forKey: streamConfigKey)
        TDLibClient.shared.shutdown()
    }

    func refreshAll() async {
        guard isLinked else { return }
        async let vids: Void = fetchVideos()
        async let chs: Void = fetchChannels()
        _ = await (vids, chs)
        if let active = selectedChannel {
            await fetchChannelVideos(channel: active)
        }
    }

    func fetchVideos() async {
        guard isLinked, let url = endpointURL(path: "api/videos", query: ["token": token]) else { return }
        isLoadingVideos = true
        defer { isLoadingVideos = false }
        do {
            let (data, _) = try await fetchData(url: url)
            let decoded = try JSONDecoder().decode(RawVideoResponse.self, from: data)
            let parsed = (decoded.videos ?? []).compactMap { dto -> KryptonTelegramVideo? in
                guard let fid = dto.file_id, !fid.isEmpty else { return nil }
                let isChannelVideo = ((dto.channel_id ?? 0) != 0) || ((dto.chat_id ?? 0) < 0 && dto.chat_id != dto.user_id)
                if isChannelVideo { return nil }
                return KryptonTelegramVideo(
                    id: fid,
                    dbId: dto.db_id ?? dto.id,
                    fileId: fid,
                    fileName: dto.file_name ?? "Telegram Video",
                    mimeType: dto.mime_type ?? "video/mp4",
                    fileSize: dto.file_size ?? 0,
                    durationSeconds: dto.duration ?? 0,
                    chatId: dto.chat_id ?? dto.user_id,
                    messageId: dto.message_id,
                    thumbUrl: dto.thumb_url ?? dto.thumb_file_id
                )
            }
            cloudVideos = parsed
        } catch {
            statusMessage = "Could not load cloud videos: \(error.localizedDescription)"
        }
    }

    func fetchChannels() async {
        guard isLinked, let url = endpointURL(path: "api/channels", query: ["token": token]) else { return }
        isLoadingChannels = true
        defer { isLoadingChannels = false }
        do {
            let (data, _) = try await fetchData(url: url)
            let decoded = try JSONDecoder().decode(RawChannelsResponse.self, from: data)
            channels = (decoded.channels ?? []).compactMap { dto -> KryptonTelegramChannel? in
                guard let id = dto.channel_id ?? dto.id else { return nil }
                let title = (dto.title ?? dto.channel_title ?? dto.username ?? dto.channel_username ?? "Channel")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                return KryptonTelegramChannel(
                    id: id,
                    title: title.isEmpty ? "Channel" : title,
                    username: (dto.username ?? dto.channel_username ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                    videoCount: dto.video_count ?? dto.count ?? 0
                )
            }
        } catch {
            statusMessage = "Could not load channels: \(error.localizedDescription)"
        }
    }

    func fetchChannelVideos(channel: KryptonTelegramChannel, query: String = "") async {
        guard isLinked else { return }
        var params: [String: String] = ["token": token, "skip": "0", "limit": "50"]
        if !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            params["q"] = query.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        guard let url = endpointURL(path: "api/channels/\(channel.id)/videos", query: params) else { return }
        selectedChannel = channel
        isLoadingChannelVideos = true
        defer { isLoadingChannelVideos = false }
        do {
            let (data, _) = try await fetchData(url: url)
            let decoded = try JSONDecoder().decode(RawVideoResponse.self, from: data)
            channelVideos = (decoded.videos ?? []).compactMap { dto -> KryptonTelegramVideo? in
                guard let fid = dto.file_id, !fid.isEmpty else { return nil }
                return KryptonTelegramVideo(
                    id: "\(channel.id)_\(fid)",
                    dbId: dto.db_id ?? dto.id,
                    fileId: fid,
                    fileName: dto.file_name ?? "Channel Video",
                    mimeType: dto.mime_type ?? "video/mp4",
                    fileSize: dto.file_size ?? 0,
                    durationSeconds: dto.duration ?? 0,
                    chatId: dto.chat_id ?? dto.channel_id ?? channel.id,
                    messageId: dto.message_id,
                    thumbUrl: dto.thumb_url ?? dto.thumb_file_id
                )
            }
        } catch {
            statusMessage = "Could not load channel videos: \(error.localizedDescription)"
        }
    }

    func addChannel(username: String) async -> Bool {
        let cleaned = username
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "https://t.me/", with: "")
            .replacingOccurrences(of: "http://t.me/", with: "")
            .replacingOccurrences(of: "t.me/", with: "")
            .trimmingCharacters(in: CharacterSet(charactersIn: "@/"))
        guard !cleaned.isEmpty, isLinked,
              let url = endpointURL(path: "api/channels/add", query: ["token": token]) else {
            statusMessage = "Enter a valid channel @username."
            return false
        }
        do {
            var request = URLRequest(url: url, timeoutInterval: 20)
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            for (k, v) in authHeaders { request.setValue(v, forHTTPHeaderField: k) }
            request.httpBody = try JSONEncoder().encode(["username": cleaned])
            let (_, resp) = try await URLSession.shared.data(for: request)
            guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                statusMessage = "Could not add @\(cleaned)."
                return false
            }
            statusMessage = "Added @\(cleaned)"
            await fetchChannels()
            return true
        } catch {
            statusMessage = error.localizedDescription
            return false
        }
    }

    func removeChannel(_ channel: KryptonTelegramChannel) async {
        guard isLinked, let url = endpointURL(path: "api/channels/\(channel.id)", query: ["token": token]) else { return }
        var request = URLRequest(url: url, timeoutInterval: 20)
        request.httpMethod = "DELETE"
        for (k, v) in authHeaders { request.setValue(v, forHTTPHeaderField: k) }
        _ = try? await URLSession.shared.data(for: request)
        if selectedChannel?.id == channel.id {
            selectedChannel = nil
            channelVideos = []
        }
        await fetchChannels()
    }

    func deleteVideo(_ video: KryptonTelegramVideo) async {
        guard isLinked, let dbId = video.dbId, !dbId.isEmpty,
              let url = endpointURL(path: "api/videos/\(dbId)", query: ["token": token]) else { return }
        var request = URLRequest(url: url, timeoutInterval: 20)
        request.httpMethod = "DELETE"
        for (k, v) in authHeaders { request.setValue(v, forHTTPHeaderField: k) }
        _ = try? await URLSession.shared.data(for: request)
        await fetchVideos()
    }

    func makePlayableItem(for video: KryptonTelegramVideo) -> KryptonPlayableItem? {
        guard let url = endpointURL(path: "api/stream/\(video.fileId)", query: ["token": token]) else {
            return nil
        }
        return KryptonPlayableItem(
            title: video.fileName,
            url: url,
            needsSecurityScope: false,
            httpHeaders: authHeaders
        )
    }

    private func endpointURL(path: String, query: [String: String]) -> URL? {
        guard !baseURL.isEmpty,
              var components = URLComponents(string: baseURL + path) else {
            return nil
        }
        components.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        return components.url
    }

    private func fetchData(url: URL) async throws -> (Data, URLResponse) {
        var request = URLRequest(url: url, timeoutInterval: 25)
        for (k, v) in authHeaders {
            request.setValue(v, forHTTPHeaderField: k)
        }
        return try await URLSession.shared.data(for: request)
    }
}
#endif
