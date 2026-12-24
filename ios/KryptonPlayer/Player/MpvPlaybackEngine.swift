import AVFoundation
import Foundation
import MediaPlayer
import UIKit
#if canImport(Libmpv)
import Libmpv
#endif

/// Unified engine state & controls shared by `MpvPlaybackEngine` (MPVKit + Metal + VideoToolbox)
/// and fallback `AVPlayerPlaybackEngine`.
struct PlaybackTrackInfo: Identifiable, Hashable {
    let id: Int
    let title: String
    let language: String?
    let codec: String?
    let isSelected: Bool
    let isDefault: Bool
    let isExternal: Bool
}

#if canImport(Libmpv)
private final class MpvStateBox: @unchecked Sendable {
    private let lock = NSLock()
    private var ctx: OpaquePointer?
    private var destroying = false

    func setContext(_ ptr: OpaquePointer?) {
        lock.lock()
        ctx = ptr
        lock.unlock()
    }

    func context() -> OpaquePointer? {
        lock.lock()
        defer { lock.unlock() }
        return destroying ? nil : ctx
    }

    func beginDestroy() -> OpaquePointer? {
        lock.lock()
        defer { lock.unlock() }
        guard !destroying else { return nil }
        destroying = true
        let ptr = ctx
        ctx = nil
        return ptr
    }

    func isDestroying() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return destroying
    }
}

@MainActor
final class MpvMetalHostController: UIViewController {
    var metalLayer = KryptonMetalLayer()
    private(set) var mpv: OpaquePointer?
    private let stateBox = MpvStateBox()
    private let eventQueue = DispatchQueue(label: "dev.roxy.kryptonplayer.mpv", qos: .userInitiated)
    private var lastSidBeforeBackground: String?

    var onPropertyDouble: ((String, Double) -> Void)?
    var onPropertyFlag: ((String, Bool) -> Void)?
    var onPropertyString: ((String, String) -> Void)?
    var onFileLoaded: (() -> Void)?
    var onTrackListChanged: (([PlaybackTrackInfo], [PlaybackTrackInfo]) -> Void)?
    var onError: ((String) -> Void)?

    var pendingURL: URL?
    var pendingHeaders: [String: String] = [:]
    var pendingStartPosition: Double = 0
    var pendingRate: Float = 1.0
    var hdrEnabled: Bool = true
    var hardwareDecoding: Bool = true
    var subtitleFontSize: Double = 40
    var subtitleBold: Bool = false
    var subtitleBackground: Bool = true
    var applyEmbeddedStyles: Bool = true
    var preferredSubLang: String = "en"
    var preferredAudioLang: String = ""

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        metalLayer.frame = view.bounds
        metalLayer.contentsScale = UIScreen.main.nativeScale
        metalLayer.framebufferOnly = true
        metalLayer.backgroundColor = UIColor.black.cgColor
        view.layer.addSublayer(metalLayer)

        setupMpv()
        NotificationCenter.default.addObserver(self, selector: #selector(handleEnterBackground), name: UIApplication.didEnterBackgroundNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(handleEnterForeground), name: UIApplication.willEnterForegroundNotification, object: nil)

        if let url = pendingURL {
            load(url: url, headers: pendingHeaders, startPosition: pendingStartPosition, rate: pendingRate)
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        metalLayer.frame = view.bounds
        metalLayer.contentsScale = UIScreen.main.nativeScale
    }

    private func setupMpv() {
        guard let ctx = mpv_create() else {
            onError?("Failed to initialize libmpv context.")
            return
        }
        mpv = ctx
        stateBox.setContext(ctx)

        var layerRef = metalLayer
        withUnsafeMutablePointer(to: &layerRef) { ptr in
            mpv_set_option(ctx, "wid", MPV_FORMAT_INT64, ptr)
        }

        mpv_set_option_string(ctx, "vo", "gpu-next")
        mpv_set_option_string(ctx, "gpu-api", "vulkan")
        mpv_set_option_string(ctx, "gpu-context", "moltenvk")
        mpv_set_option_string(ctx, "hwdec", hardwareDecoding ? "videotoolbox" : "no")
        mpv_set_option_string(ctx, "hwdec-codecs", "all")
        mpv_set_option_string(ctx, "video-rotate", "no")
        mpv_set_option_string(ctx, "keep-open", "no")
        mpv_set_option_string(ctx, "hr-seek", "yes")
        mpv_set_option_string(ctx, "volume-max", "250")
        mpv_set_option_string(ctx, "target-colorspace-hint", hdrEnabled ? "yes" : "no")

        // Subtitle configuration (matching Android defaults + CJK/Unicode safety)
        mpv_set_option_string(ctx, "sub-visibility", "yes")
        mpv_set_option_string(ctx, "subs-match-os-language", "yes")
        mpv_set_option_string(ctx, "subs-fallback", "yes")
        mpv_set_option_string(ctx, "sub-codepage", "auto")
        mpv_set_option_string(ctx, "sub-ass-override", applyEmbeddedStyles ? "no" : "force")
        mpv_set_option_string(ctx, "sub-font-size", String(Int(max(18, min(subtitleFontSize, 96)))))
        mpv_set_option_string(ctx, "sub-bold", subtitleBold ? "yes" : "no")
        mpv_set_option_string(ctx, "sub-border-style", subtitleBackground ? "background-box" : "outline-and-shadow")
        mpv_set_option_string(ctx, "sub-back-color", subtitleBackground ? "#80000000" : "#00000000")
        if !preferredSubLang.isEmpty {
            mpv_set_option_string(ctx, "slang", preferredSubLang)
        }
        if !preferredAudioLang.isEmpty {
            mpv_set_option_string(ctx, "alang", preferredAudioLang)
        }

        guard mpv_initialize(ctx) >= 0 else {
            onError?("libmpv initialization failed.")
            return
        }

        mpv_observe_property(ctx, 0, "time-pos", MPV_FORMAT_DOUBLE)
        mpv_observe_property(ctx, 0, "duration", MPV_FORMAT_DOUBLE)
        mpv_observe_property(ctx, 0, "pause", MPV_FORMAT_FLAG)
        mpv_observe_property(ctx, 0, "paused-for-cache", MPV_FORMAT_FLAG)
        mpv_observe_property(ctx, 0, "speed", MPV_FORMAT_DOUBLE)
        mpv_observe_property(ctx, 0, "video-params/sig-peak", MPV_FORMAT_DOUBLE)
        mpv_observe_property(ctx, 0, "sid", MPV_FORMAT_STRING)
        mpv_observe_property(ctx, 0, "aid", MPV_FORMAT_STRING)

        mpv_set_wakeup_callback(ctx, { userdata in
            guard let userdata else { return }
            let host = Unmanaged<MpvMetalHostController>.fromOpaque(userdata).takeUnretainedValue()
            host.drainEvents()
        }, Unmanaged.passUnretained(self).toOpaque())
    }

    func load(url: URL, headers: [String: String], startPosition: Double, rate: Float) {
        pendingURL = url
        pendingHeaders = headers
        pendingStartPosition = startPosition
        pendingRate = rate
        guard let ctx = mpv else { return }

        if let ua = headers["User-Agent"] ?? headers["user-agent"] {
            mpv_set_property_string(ctx, "user-agent", ua)
        }
        if let ref = headers["Referer"] ?? headers["referer"] {
            mpv_set_property_string(ctx, "referrer", ref)
        }
        let extra = headers
            .filter { k, _ in
                let lower = k.lowercased()
                return lower != "user-agent" && lower != "referer" && lower != "referrer"
            }
            .map { "\($0.key): \($0.value)" }
            .joined(separator: ",")
        mpv_set_property_string(ctx, "http-header-fields", extra)

        var options = ["vid=auto", "sid=auto", "speed=\(max(0.25, min(Double(rate), 4.0)))"]
        if startPosition > 1.0 {
            options.append(String(format: "start=%.2f", startPosition))
        }
        runCommand(["loadfile", url.absoluteString, "replace", "-1", options.joined(separator: ",")])
    }

    func togglePlayPause() {
        let paused = getFlag("pause")
        setFlag("pause", !paused)
    }

    func setPaused(_ paused: Bool) { setFlag("pause", paused) }
    func seek(to seconds: Double) { runCommand(["seek", String(format: "%.2f", max(0, seconds)), "absolute"]) }
    func seek(by delta: Double) { runCommand(["seek", String(format: "%.2f", delta), "relative"]) }
    func setRate(_ rate: Float) { setDouble("speed", Double(max(0.25, min(rate, 4.0)))) }
    func setVolume(_ volume: Double) { setDouble("volume", max(0, min(volume, 250))) }
    func setSubtitleDelay(_ seconds: Double) { setDouble("sub-delay", seconds) }
    func setAspectOverride(_ aspect: String) {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "video-aspect-override", aspect)
    }

    func selectAudioTrack(id: Int?) {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "aid", id.map(String.init) ?? "no")
        refreshTracks()
    }

    func selectSubtitleTrack(id: Int?) {
        guard let ctx = mpv else { return }
        if let id {
            mpv_set_property_string(ctx, "sub-visibility", "yes")
            mpv_set_property_string(ctx, "sid", String(id))
        } else {
            mpv_set_property_string(ctx, "sid", "no")
        }
        refreshTracks()
    }

    func addExternalSubtitle(pathOrURL: String, select: Bool = true) {
        guard let ctx = mpv else { return }
        if select { mpv_set_property_string(ctx, "sub-visibility", "yes") }
        runCommand(["sub-add", pathOrURL, select ? "select" : "auto"])
    }

    func applySubtitleStyle(fontSize: Double, bold: Bool, background: Bool, embeddedStyles: Bool) {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "sub-font-size", String(Int(max(18, min(fontSize, 96)))))
        mpv_set_property_string(ctx, "sub-bold", bold ? "yes" : "no")
        mpv_set_property_string(ctx, "sub-border-style", background ? "background-box" : "outline-and-shadow")
        mpv_set_property_string(ctx, "sub-back-color", background ? "#80000000" : "#00000000")
        mpv_set_property_string(ctx, "sub-ass-override", embeddedStyles ? "no" : "force")
        rekickActiveSubtitleTrack()
    }

    func setHDR(_ enabled: Bool) {
        hdrEnabled = enabled
        metalLayer.wantsExtendedDynamicRangeContent = enabled
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "target-colorspace-hint", enabled ? "yes" : "no")
    }

    func shutdown() {
        NotificationCenter.default.removeObserver(self)
        guard let ctx = stateBox.beginDestroy() else { return }
        mpv = nil
        mpv_set_wakeup_callback(ctx, nil, nil)
        mpv_terminate_destroy(ctx)
    }

    deinit {
        if let ctx = stateBox.beginDestroy() {
            mpv_set_wakeup_callback(ctx, nil, nil)
            mpv_terminate_destroy(ctx)
        }
    }

    @objc private func handleEnterBackground() {
        guard let ctx = mpv else { return }
        lastSidBeforeBackground = getString("sid")
        setFlag("pause", true)
        mpv_set_property_string(ctx, "vid", "no")
    }

    @objc private func handleEnterForeground() {
        guard let ctx = mpv else { return }
        mpv_set_property_string(ctx, "vid", "auto")
        if let sid = lastSidBeforeBackground, sid != "no", !sid.isEmpty {
            mpv_set_property_string(ctx, "sid", "no")
            mpv_set_property_string(ctx, "sub-visibility", "yes")
            mpv_set_property_string(ctx, "sid", sid)
        }
        setFlag("pause", false)
    }

    private func rekickActiveSubtitleTrack() {
        guard let ctx = mpv, let current = getString("sid"), current != "no", !current.isEmpty else { return }
        mpv_set_property_string(ctx, "sid", "no")
        mpv_set_property_string(ctx, "sub-visibility", "yes")
        mpv_set_property_string(ctx, "sid", current)
    }

    private func refreshTracks() {
        guard let ctx = mpv else { return }
        let count = Int(getInt("track-list/count"))
        var audio: [PlaybackTrackInfo] = []
        var subs: [PlaybackTrackInfo] = []
        for idx in 0..<count {
            guard let type = getString("track-list/\(idx)/type") else { continue }
            let id = Int(getInt("track-list/\(idx)/id"))
            let lang = getString("track-list/\(idx)/lang")
            let rawTitle = getString("track-list/\(idx)/title") ?? ""
            let codec = getString("track-list/\(idx)/codec")
            let selected = getFlag("track-list/\(idx)/selected")
            let isDefault = getFlag("track-list/\(idx)/default")
            let isExternal = getFlag("track-list/\(idx)/external")
            let label: String
            if !rawTitle.isEmpty {
                label = (lang?.isEmpty == false && !rawTitle.localizedCaseInsensitiveContains(lang!))
                    ? "\(rawTitle) (\(lang!))"
                    : rawTitle
            } else if let lang, !lang.isEmpty, lang != "und" {
                label = "\(lang.uppercased()) Track #\(id)"
            } else {
                label = "\(type.capitalized) Track #\(id)"
            }
            let info = PlaybackTrackInfo(
                id: id,
                title: label,
                language: lang,
                codec: codec,
                isSelected: selected,
                isDefault: isDefault,
                isExternal: isExternal
            )
            if type == "audio" { audio.append(info) }
            else if type == "sub" { subs.append(info) }
        }
        _ = ctx
        onTrackListChanged?(audio, subs)
    }

    private func drainEvents() {
        let box = stateBox
        eventQueue.async { [weak self] in
            guard let self, let ctx = box.context() else { return }
            while !box.isDestroying() {
                guard let event = mpv_wait_event(ctx, 0), event.pointee.event_id != MPV_EVENT_NONE else {
                    break
                }
                switch event.pointee.event_id {
                case MPV_EVENT_FILE_LOADED:
                    DispatchQueue.main.async {
                        self.rekickActiveSubtitleTrack()
                        self.refreshTracks()
                        self.onFileLoaded?()
                    }
                case MPV_EVENT_PROPERTY_CHANGE:
                    guard let propPtr = event.pointee.data?.assumingMemoryBound(to: mpv_event_property.self) else { continue }
                    let prop = propPtr.pointee
                    let name = String(cString: prop.name)
                    if prop.format == MPV_FORMAT_DOUBLE, let dataPtr = prop.data?.assumingMemoryBound(to: Double.self) {
                        let value = dataPtr.pointee
                        DispatchQueue.main.async { self.onPropertyDouble?(name, value) }
                    } else if prop.format == MPV_FORMAT_FLAG, let dataPtr = prop.data?.assumingMemoryBound(to: Int32.self) {
                        let value = dataPtr.pointee != 0
                        DispatchQueue.main.async { self.onPropertyFlag?(name, value) }
                    } else if prop.format == MPV_FORMAT_STRING, let cPtr = prop.data?.assumingMemoryBound(to: UnsafePointer<CChar>?.self).pointee {
                        let value = String(cString: cPtr)
                        DispatchQueue.main.async {
                            self.onPropertyString?(name, value)
                            if name == "sid" || name == "aid" { self.refreshTracks() }
                        }
                    }
                case MPV_EVENT_END_FILE:
                    if let endPtr = event.pointee.data?.assumingMemoryBound(to: mpv_event_end_file.self),
                       endPtr.pointee.reason == MPV_END_FILE_REASON_ERROR {
                        DispatchQueue.main.async {
                            self.onError?("libmpv failed to decode or reach this stream.")
                        }
                    }
                default:
                    break
                }
            }
        }
    }

    private func runCommand(_ args: [String]) {
        guard let ctx = mpv else { return }
        var cStrings: [UnsafeMutablePointer<CChar>?] = args.map { strdup($0) } + [nil]
        defer { cStrings.forEach { if let p = $0 { free(p) } } }
        cStrings.withUnsafeMutableBufferPointer { buf in
            let ptr = buf.baseAddress!.withMemoryRebound(to: UnsafePointer<CChar>?.self, capacity: buf.count) { $0 }
            mpv_command_async(ctx, 0, ptr)
        }
    }

    private func setFlag(_ name: String, _ value: Bool) {
        guard let ctx = mpv else { return }
        var raw: Int32 = value ? 1 : 0
        mpv_set_property(ctx, name, MPV_FORMAT_FLAG, &raw)
    }

    private func setDouble(_ name: String, _ value: Double) {
        guard let ctx = mpv else { return }
        var raw = value
        mpv_set_property(ctx, name, MPV_FORMAT_DOUBLE, &raw)
    }

    private func getFlag(_ name: String) -> Bool {
        guard let ctx = mpv else { return false }
        var raw: Int32 = 0
        mpv_get_property(ctx, name, MPV_FORMAT_FLAG, &raw)
        return raw != 0
    }

    private func getInt(_ name: String) -> Int64 {
        guard let ctx = mpv else { return 0 }
        var raw: Int64 = 0
        mpv_get_property(ctx, name, MPV_FORMAT_INT64, &raw)
        return raw
    }

    private func getString(_ name: String) -> String? {
        guard let ctx = mpv, let cstr = mpv_get_property_string(ctx, name) else { return nil }
        defer { mpv_free(cstr) }
        return String(cString: cstr)
    }
}
#endif
