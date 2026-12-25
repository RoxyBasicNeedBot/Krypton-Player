#if os(iOS)
import Foundation
import Network

/// Loopback HTTP server (`127.0.0.1`) supporting RFC 7233 byte-range requests so
/// AVPlayer streams partially downloaded TDLib video files immediately.
actor TelegramStreamProxy {
    static let shared = TelegramStreamProxy()

    private struct StreamRegistration {
        let localPath: String
        let expectedSize: Int64
        let mimeType: String
        let waitForBytes: @Sendable (_ offset: Int64, _ minBytes: Int64) async -> Bool
    }

    private final class ResumeOnce: @unchecked Sendable {
        private let lock = NSLock()
        private var resumed = false

        func claim() -> Bool {
            lock.lock(); defer { lock.unlock() }
            if resumed { return false }
            resumed = true
            return true
        }
    }

    private var listener: NWListener?
    private var port: UInt16 = 0
    private var registrations: [String: StreamRegistration] = [:]
    private let serverQueue = DispatchQueue(label: "dev.roxy.kryptonplayer.tgproxy", qos: .userInitiated)

    func startIfNeeded() async throws -> UInt16 {
        if let listener, listener.state == .ready, port > 0 {
            return port
        }
        let params = NWParameters.tcp
        params.requiredLocalEndpoint = NWEndpoint.hostPort(host: "127.0.0.1", port: .any)
        let nwListener = try NWListener(using: params)
        self.listener = nwListener

        return try await withCheckedThrowingContinuation { continuation in
            let gate = ResumeOnce()
            nwListener.stateUpdateHandler = { [weak self] state in
                switch state {
                case .ready:
                    if let assigned = nwListener.port?.rawValue, gate.claim() {
                        Task { await self?.setPort(assigned) }
                        continuation.resume(returning: assigned)
                    }
                case .failed(let error):
                    if gate.claim() {
                        continuation.resume(throwing: error)
                    }
                default:
                    break
                }
            }
            nwListener.newConnectionHandler = { [weak self] conn in
                conn.start(queue: DispatchQueue(label: "dev.roxy.kryptonplayer.tgconn", qos: .userInitiated))
                Task { await self?.handleConnection(conn) }
            }
            nwListener.start(queue: serverQueue)
        }
    }

    private func setPort(_ value: UInt16) {
        self.port = value
    }

    func registerStream(
        token: String,
        localPath: String,
        expectedSize: Int64,
        mimeType: String = "video/mp4",
        waitForBytes: @escaping @Sendable (_ offset: Int64, _ minBytes: Int64) async -> Bool
    ) async -> URL? {
        guard let activePort = try? await startIfNeeded() else { return nil }
        registrations[token] = StreamRegistration(
            localPath: localPath,
            expectedSize: expectedSize,
            mimeType: mimeType,
            waitForBytes: waitForBytes
        )
        return URL(string: "http://127.0.0.1:\(activePort)/stream/\(token)")
    }

    func unregisterStream(token: String) {
        registrations.removeValue(forKey: token)
    }

    private func handleConnection(_ connection: NWConnection) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 16_384) { [weak self] data, _, _, error in
            guard let self, error == nil, let data, !data.isEmpty,
                  let requestText = String(data: data, encoding: .utf8) else {
                connection.cancel()
                return
            }
            Task {
                await self.serve(requestText: requestText, on: connection)
            }
        }
    }

    private func serve(requestText: String, on connection: NWConnection) async {
        let lines = requestText.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            sendSimple(status: "400 Bad Request", connection: connection)
            return
        }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else {
            sendSimple(status: "400 Bad Request", connection: connection)
            return
        }
        let method = String(parts[0]).uppercased()
        let path = String(parts[1]).components(separatedBy: "?").first ?? ""
        guard path.hasPrefix("/stream/") else {
            sendSimple(status: "404 Not Found", connection: connection)
            return
        }
        let token = String(path.dropFirst("/stream/".count))
        guard let reg = registrations[token] else {
            sendSimple(status: "404 Not Found", connection: connection)
            return
        }

        let rangeHeader = lines.first { $0.lowercased().hasPrefix("range:") }
            .map { $0.dropFirst(6).trimmingCharacters(in: .whitespaces) }

        let totalSize = max(reg.expectedSize, currentFileSize(path: reg.localPath))
        var start: Int64 = 0
        var end: Int64 = totalSize > 0 ? totalSize - 1 : 0
        var isPartial = false

        if let rangeHeader, rangeHeader.lowercased().hasPrefix("bytes=") {
            let spec = String(rangeHeader.dropFirst(6)).components(separatedBy: ",").first ?? ""
            let bounds = spec.components(separatedBy: "-")
            if bounds.count == 2 {
                if let parsedStart = Int64(bounds[0].trimmingCharacters(in: .whitespaces)), parsedStart >= 0 {
                    start = parsedStart
                    isPartial = true
                }
                if let parsedEnd = Int64(bounds[1].trimmingCharacters(in: .whitespaces)), parsedEnd >= start {
                    end = totalSize > 0 ? min(parsedEnd, totalSize - 1) : parsedEnd
                }
            }
        }

        if totalSize > 0 && start >= totalSize {
            sendSimple(status: "416 Range Not Satisfiable", connection: connection)
            return
        }

        let contentLength = totalSize > 0 ? max(0, end - start + 1) : 0
        var headerLines = [
            isPartial ? "HTTP/1.1 206 Partial Content" : "HTTP/1.1 200 OK",
            "Content-Type: \(reg.mimeType)",
            "Accept-Ranges: bytes",
            "Connection: close",
        ]
        if totalSize > 0 {
            headerLines.append("Content-Length: \(contentLength)")
            if isPartial {
                headerLines.append("Content-Range: bytes \(start)-\(end)/\(totalSize)")
            }
        }
        let headerData = (headerLines.joined(separator: "\r\n") + "\r\n\r\n").data(using: .utf8)!
        connection.send(content: headerData, completion: .contentProcessed { _ in })

        if method == "HEAD" {
            connection.send(content: nil, isComplete: true, completion: .contentProcessed { _ in
                connection.cancel()
            })
            return
        }

        let chunkSize: Int64 = 256 * 1024
        var cursor = start
        var remaining = contentLength

        while totalSize <= 0 || remaining > 0 {
            let want = totalSize > 0 ? min(chunkSize, remaining) : chunkSize
            let ready = await reg.waitForBytes(cursor, min(want, 64 * 1024))
            guard ready, let handle = FileHandle(forReadingAtPath: reg.localPath) else {
                break
            }
            defer { try? handle.close() }
            do {
                try handle.seek(toOffset: UInt64(cursor))
                let chunk = try handle.read(upToCount: Int(want)) ?? Data()
                if chunk.isEmpty { break }
                let sendOK = await sendData(chunk, on: connection)
                if !sendOK { break }
                cursor += Int64(chunk.count)
                if totalSize > 0 {
                    remaining -= Int64(chunk.count)
                }
            } catch {
                break
            }
        }

        connection.send(content: nil, isComplete: true, completion: .contentProcessed { _ in
            connection.cancel()
        })
    }

    private func sendData(_ data: Data, on connection: NWConnection) async -> Bool {
        await withCheckedContinuation { continuation in
            connection.send(content: data, completion: .contentProcessed { error in
                continuation.resume(returning: error == nil)
            })
        }
    }

    private func sendSimple(status: String, connection: NWConnection) {
        let resp = "HTTP/1.1 \(status)\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".data(using: .utf8)!
        connection.send(content: resp, isComplete: true, completion: .contentProcessed { _ in
            connection.cancel()
        })
    }

    private func currentFileSize(path: String) -> Int64 {
        let attrs = try? FileManager.default.attributesOfItem(atPath: path)
        return (attrs?[.size] as? NSNumber)?.int64Value ?? 0
    }
}
#endif
