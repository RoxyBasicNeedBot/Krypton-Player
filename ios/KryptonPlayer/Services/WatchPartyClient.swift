import Foundation

struct WatchPartyMessage: Identifiable, Equatable {
    let id = UUID()
    let sender: String
    let text: String
    let timestamp: Date
}

/// Real-time Watch Party WebSocket client matching `krypton-net/src/sync.rs`
/// (`ws(s)://{host}/ws/sync/{room_id}?token={token}`).
@MainActor
final class WatchPartyClient: ObservableObject {
    static let shared = WatchPartyClient()

    @Published var isConnected: Bool = false
    @Published var activeRoomID: String?
    @Published var messages: [WatchPartyMessage] = []
    @Published var statusMessage: String?

    private var socketTask: URLSessionWebSocketTask?

    func connect(roomID: String, token: String) {
        disconnect()
        let base = KryptonConfig.archApiURL
        guard !base.isEmpty, let httpURL = URL(string: base), let host = httpURL.host else {
            statusMessage = "Gateway URL not configured in build secrets"
            return
        }
        let wsScheme = httpURL.scheme?.lowercased() == "http" ? "ws" : "wss"
        let portPart = httpURL.port.map { ":\($0)" } ?? ""
        let safeRoom = roomID.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? roomID
        let safeToken = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? token
        guard let wsURL = URL(string: "\(wsScheme)://\(host)\(portPart)/ws/sync/\(safeRoom)?token=\(safeToken)") else {
            statusMessage = "Invalid Watch Party URL"
            return
        }
        let task = URLSession.shared.webSocketTask(with: wsURL)
        socketTask = task
        activeRoomID = roomID
        isConnected = true
        statusMessage = "Connected to room \(roomID)"
        task.resume()
        listen(task: task)
    }

    func sendChat(_ text: String, sender: String) {
        let payload: [String: Any] = ["type": "chat", "sender": sender, "text": text]
        sendJSON(payload)
        messages.append(WatchPartyMessage(sender: sender, text: text, timestamp: Date()))
    }

    func sendSync(action: String, positionSeconds: Double) {
        sendJSON(["type": action, "position": positionSeconds])
    }

    func disconnect() {
        socketTask?.cancel(with: .goingAway, reason: nil)
        socketTask = nil
        isConnected = false
        activeRoomID = nil
    }

    private func sendJSON(_ obj: [String: Any]) {
        guard let task = socketTask,
              let data = try? JSONSerialization.data(withJSONObject: obj),
              let text = String(data: data, encoding: .utf8) else { return }
        task.send(.string(text)) { _ in }
    }

    private func listen(task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            Task { @MainActor in
                guard let self, self.socketTask === task else { return }
                switch result {
                case .success(let message):
                    if case let .string(text) = message,
                       let data = text.data(using: .utf8),
                       let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                       obj["type"] as? String == "chat" {
                        let sender = obj["sender"] as? String ?? "Member"
                        let body = obj["text"] as? String ?? ""
                        if !body.isEmpty {
                            self.messages.append(WatchPartyMessage(sender: sender, text: body, timestamp: Date()))
                        }
                    }
                    self.listen(task: task)
                case .failure:
                    self.isConnected = false
                    self.statusMessage = "Disconnected"
                }
            }
        }
    }
}
