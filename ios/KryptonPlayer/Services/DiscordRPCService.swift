import Foundation

struct DiscordProfile: Codable, Equatable {
    let id: String
    let username: String
    let globalName: String?
    let avatar: String?

    var displayName: String {
        (globalName?.isEmpty == false) ? globalName! : username
    }

    var avatarURL: URL? {
        guard let avatar, !avatar.isEmpty else { return nil }
        return URL(string: "https://cdn.discordapp.com/avatars/\(id)/\(avatar).png?size=128")
    }
}

/// Native Discord Rich Presence client using `DISCORD_CLIENT_ID` from `KryptonConfig`
/// and Keychain-persisted verified user session token (zero embedded secrets).
@MainActor
final class DiscordRPCService: ObservableObject {
    static let shared = DiscordRPCService()

    private let tokenKey = "discord_session_token"
    @Published var profile: DiscordProfile?
    @Published var isConnected: Bool = false
    @Published var statusText: String = "Disconnected"
    @Published var activityTemplate: String = "Watching {title}"

    var hasSavedToken: Bool { KeychainStore.string(for: tokenKey) != nil }

    func oauthAuthorizeURL() -> URL? {
        let clientID = KryptonConfig.discordClientID
        guard !clientID.isEmpty else { return nil }
        var components = URLComponents(string: "https://discord.com/oauth2/authorize")!
        components.queryItems = [
            URLQueryItem(name: "client_id", value: clientID),
            URLQueryItem(name: "response_type", value: "token"),
            URLQueryItem(name: "redirect_uri", value: "kryptonplayer://discord/callback"),
            URLQueryItem(name: "scope", value: "identify"),
        ]
        return components.url
    }

    func connectWithToken(_ rawToken: String) async -> Bool {
        let cleaned = rawToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty, let url = URL(string: "https://discord.com/api/v10/users/@me") else {
            statusText = "Enter a valid Discord token"
            return false
        }
        var req = URLRequest(url: url, timeoutInterval: 12)
        req.setValue(cleaned, forHTTPHeaderField: "Authorization")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                statusText = "Token rejected (HTTP \((resp as? HTTPURLResponse)?.statusCode ?? 0))"
                return false
            }
            let decoded = try JSONDecoder().decode(DiscordProfileDTO.self, from: data)
            let user = DiscordProfile(id: decoded.id, username: decoded.username, globalName: decoded.global_name, avatar: decoded.avatar)
            KeychainStore.set(cleaned, for: tokenKey)
            profile = user
            isConnected = true
            statusText = "Connected as @\(user.username)"
            return true
        } catch {
            statusText = "Connection failed"
            return false
        }
    }

    func disconnect() {
        KeychainStore.delete(for: tokenKey)
        profile = nil
        isConnected = false
        statusText = "Disconnected"
    }

    func formattedPreview(title: String, quality: String = "HD") -> String {
        activityTemplate
            .replacingOccurrences(of: "{title}", with: title)
            .replacingOccurrences(of: "{quality}", with: quality)
    }
}

private struct DiscordProfileDTO: Decodable {
    let id: String
    let username: String
    let global_name: String?
    let avatar: String?
}
