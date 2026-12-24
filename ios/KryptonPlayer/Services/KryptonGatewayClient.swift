import Foundation

/// Central API gateway client matching Android `NetworkConfig.kt` & Rust `krypton-net/src/config.rs`.
/// Uses `ARCH_API_URL` + `ARCH_CLIENT_KEY` (injected from GitHub Actions secrets via `Secrets.plist`)
/// with automatic direct failover to TMDB, IMDb, Fanart.tv, and OpenSubtitles.
actor KryptonGatewayClient {
    static let shared = KryptonGatewayClient()

    private let deviceIDKey = "krypton_device_id"
    private let approvalTokenKey = "krypton_approval_token"

    var deviceID: String {
        if let existing = KeychainStore.string(for: deviceIDKey) {
            return existing
        }
        let generated = "ios_\(UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(16))"
        KeychainStore.set(generated, for: deviceIDKey)
        return generated
    }

    var approvalToken: String {
        KeychainStore.string(for: approvalTokenKey) ?? ""
    }

    func setApprovalToken(_ token: String) {
        KeychainStore.set(token, for: approvalTokenKey)
    }

    func gatewayHeaders() -> [String: String] {
        var headers: [String: String] = [
            "X-Device-Id": deviceID,
            "Accept": "application/json",
        ]
        if !KryptonConfig.archClientKey.isEmpty {
            headers["X-Arch-Client-Key"] = KryptonConfig.archClientKey
        }
        if !approvalToken.isEmpty {
            headers["X-Approval-Token"] = approvalToken
        }
        return headers
    }

    func getData(gatewayPath: String?, directURL: URL?, extraHeaders: [String: String] = [:]) async throws -> Data {
        if let gatewayPath, !KryptonConfig.archApiURL.isEmpty,
           let gwURL = URL(string: KryptonConfig.archApiURL + gatewayPath.trimmingCharacters(in: CharacterSet(charactersIn: "/"))) {
            var req = URLRequest(url: gwURL, timeoutInterval: 15)
            gatewayHeaders().forEach { req.setValue($1, forHTTPHeaderField: $0) }
            extraHeaders.forEach { req.setValue($1, forHTTPHeaderField: $0) }
            if let (data, resp) = try? await URLSession.shared.data(for: req),
               let http = resp as? HTTPURLResponse,
               (200...299).contains(http.statusCode),
               !data.isEmpty {
                return data
            }
        }
        guard let directURL else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: directURL, timeoutInterval: 15)
        extraHeaders.forEach { req.setValue($1, forHTTPHeaderField: $0) }
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        return data
    }

    func postJSON(gatewayPath: String, body: [String: Any]) async throws -> Data {
        guard !KryptonConfig.archApiURL.isEmpty,
              let gwURL = URL(string: KryptonConfig.archApiURL + gatewayPath.trimmingCharacters(in: CharacterSet(charactersIn: "/"))) else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: gwURL, timeoutInterval: 15)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        gatewayHeaders().forEach { req.setValue($1, forHTTPHeaderField: $0) }
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        return data
    }

    func fetchIMDbTitle(imdbID: String) async throws -> IMDbQuickInfo {
        let clean = imdbID.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.hasPrefix("tt") else { throw URLError(.badURL) }
        let direct = URL(string: "https://api.imdbapi.dev/titles/\(clean)")
        let data = try await getData(gatewayPath: "imdb/titles/\(clean)", directURL: direct)
        return try JSONDecoder().decode(IMDbQuickInfo.self, from: data)
    }

    func verifyBotLinkCode(_ code: String) async throws -> String {
        let data = try await postJSON(gatewayPath: "api/auth/verify", body: ["code": code.trimmingCharacters(in: .whitespacesAndNewlines)])
        let json = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        if let token = json?["approval_token"] as? String ?? json?["token"] as? String, !token.isEmpty {
            setApprovalToken(token)
            return token
        }
        throw URLError(.userAuthenticationRequired)
    }

    func createWatchPartyRoom(title: String, mediaURL: String) async throws -> String {
        let data = try await postJSON(
            gatewayPath: "api/sync/rooms",
            body: ["title": title, "url": mediaURL]
        )
        let json = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        guard let roomID = json?["room_id"] as? String ?? json?["id"] as? String else {
            throw URLError(.badServerResponse)
        }
        return roomID
    }
}

struct IMDbQuickInfo: Decodable {
    let id: String
    let primaryTitle: String?
    let startYear: Int?
    let plot: String?
}
