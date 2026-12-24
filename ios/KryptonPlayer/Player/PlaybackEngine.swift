import AVFoundation
import Foundation
import MediaPlayer

struct PlaybackSubtitleOption: Identifiable, Hashable {
    let id: String
    let displayName: String
    let languageTag: String?
}

@MainActor
protocol PlaybackEngine: ObservableObject {
    var player: AVPlayer { get }
    var isPlaying: Bool { get }
    var isBuffering: Bool { get }
    var currentTime: Double { get }
    var duration: Double { get }
    var playbackRate: Float { get }
    var errorMessage: String? { get }
    var subtitleOptions: [PlaybackSubtitleOption] { get }
    var selectedSubtitleID: String? { get }

    func load(item: MediaItem, startPosition: Double, defaultRate: Float, backgroundAudio: Bool)
    func togglePlayPause()
    func seek(to seconds: Double)
    func seek(by deltaSeconds: Double)
    func setRate(_ rate: Float)
    func selectSubtitle(id: String?)
    func stop()
}

/// Phase 1 native AVPlayer engine. Designed behind `PlaybackEngine` so Phase 2
/// can drop in `MPVKit` (Metal + VideoToolbox + libass) without changing SwiftUI views.
@MainActor
final class AVPlayerPlaybackEngine: ObservableObject, PlaybackEngine {
    let player = AVPlayer()

    @Published var isPlaying: Bool = false
    @Published var isBuffering: Bool = true
    @Published var currentTime: Double = 0
    @Published var duration: Double = 0
    @Published var playbackRate: Float = 1.0
    @Published var errorMessage: String?
    @Published var subtitleOptions: [PlaybackSubtitleOption] = []
    @Published var selectedSubtitleID: String?

    private var timeObserverToken: Any?
    private var statusObservation: NSKeyValueObservation?
    private var timeControlObservation: NSKeyValueObservation?
    private var securityScopedURL: URL?
    private var activeMediaGroup: AVMediaSelectionGroup?
    private var optionLookup: [String: AVMediaSelectionOption] = [:]

    func load(item: MediaItem, startPosition: Double, defaultRate: Float, backgroundAudio: Bool) {
        stop()
        errorMessage = nil
        isBuffering = true
        playbackRate = max(0.25, min(defaultRate, 4.0))

        guard let url = item.resolvedURL else {
            errorMessage = "Unable to open this media URL."
            isBuffering = false
            return
        }

        if !item.isRemote && url.startAccessingSecurityScopedResource() {
            securityScopedURL = url
        }

        configureAudioSession(backgroundAudio: backgroundAudio)

        let asset: AVURLAsset
        if item.isRemote && !item.httpHeaders.isEmpty {
            asset = AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": item.httpHeaders])
        } else {
            asset = AVURLAsset(url: url)
        }
        let playerItem = AVPlayerItem(asset: asset)
        player.replaceCurrentItem(with: playerItem)
        player.automaticallyWaitsToMinimizeStalling = true

        observe(playerItem: playerItem, asset: asset, startPosition: startPosition, title: item.title)
        player.playImmediately(atRate: playbackRate)
    }

    func togglePlayPause() {
        if isPlaying {
            player.pause()
        } else {
            player.playImmediately(atRate: playbackRate)
        }
    }

    func seek(to seconds: Double) {
        let clamped = max(0, duration > 0 ? min(seconds, duration) : seconds)
        let target = CMTime(seconds: clamped, preferredTimescale: 600)
        player.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            Task { @MainActor in
                self?.currentTime = clamped
            }
        }
    }

    func seek(by deltaSeconds: Double) {
        seek(to: currentTime + deltaSeconds)
    }

    func setRate(_ rate: Float) {
        let clamped = max(0.25, min(rate, 4.0))
        playbackRate = clamped
        if isPlaying {
            player.rate = clamped
        }
    }

    func selectSubtitle(id: String?) {
        guard let item = player.currentItem, let group = activeMediaGroup else { return }
        if let id, let option = optionLookup[id] {
            item.select(option, in: group)
            selectedSubtitleID = id
        } else {
            item.select(nil, in: group)
            selectedSubtitleID = nil
        }
    }

    func stop() {
        player.pause()
        if let token = timeObserverToken {
            player.removeTimeObserver(token)
            timeObserverToken = nil
        }
        statusObservation?.invalidate()
        statusObservation = nil
        timeControlObservation?.invalidate()
        timeControlObservation = nil
        player.replaceCurrentItem(with: nil)
        subtitleOptions = []
        selectedSubtitleID = nil
        optionLookup = [:]
        activeMediaGroup = nil
        isPlaying = false
        isBuffering = false
        currentTime = 0
        duration = 0
        if let scoped = securityScopedURL {
            scoped.stopAccessingSecurityScopedResource()
            securityScopedURL = nil
        }
    }

    private func configureAudioSession(backgroundAudio: Bool) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(
            backgroundAudio ? .playback : .ambient,
            mode: .moviePlayback,
            options: []
        )
        try? session.setActive(true)
    }

    private func observe(playerItem: AVPlayerItem, asset: AVURLAsset, startPosition: Double, title: String) {
        let interval = CMTime(seconds: 0.25, preferredTimescale: 600)
        timeObserverToken = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            let sec = CMTimeGetSeconds(time)
            Task { @MainActor in
                guard let self else { return }
                if sec.isFinite && sec >= 0 {
                    self.currentTime = sec
                }
                if let dur = self.player.currentItem?.duration {
                    let d = CMTimeGetSeconds(dur)
                    if d.isFinite && d > 0 {
                        self.duration = d
                    }
                }
                self.updateNowPlaying(title: title)
            }
        }

        timeControlObservation = player.observe(\.timeControlStatus, options: [.initial, .new]) { [weak self] player, _ in
            Task { @MainActor in
                self?.isPlaying = (player.timeControlStatus == .playing)
                self?.isBuffering = (player.timeControlStatus == .waitingToPlayAtSpecifiedRate)
            }
        }

        statusObservation = playerItem.observe(\.status, options: [.new]) { [weak self] item, _ in
            Task { @MainActor in
                guard let self else { return }
                switch item.status {
                case .readyToPlay:
                    self.isBuffering = false
                    let d = CMTimeGetSeconds(item.duration)
                    if d.isFinite && d > 0 { self.duration = d }
                    if startPosition > 1.0 && (d <= 0 || startPosition < d - 2.0) {
                        self.seek(to: startPosition)
                    }
                    await self.loadSubtitleOptions(from: asset, playerItem: item)
                case .failed:
                    self.isBuffering = false
                    self.errorMessage = item.error?.localizedDescription ?? "Playback failed for this stream."
                default:
                    break
                }
            }
        }
    }

    private func loadSubtitleOptions(from asset: AVURLAsset, playerItem: AVPlayerItem) async {
        guard let group = try? await asset.loadMediaSelectionGroup(for: .legible) else { return }
        activeMediaGroup = group
        var lookup: [String: AVMediaSelectionOption] = [:]
        var options: [PlaybackSubtitleOption] = []
        for (idx, opt) in group.options.enumerated() {
            let optionID = "\(idx)_\(opt.extendedLanguageTag ?? opt.displayName)"
            lookup[optionID] = opt
            options.append(
                PlaybackSubtitleOption(
                    id: optionID,
                    displayName: opt.displayName,
                    languageTag: opt.extendedLanguageTag
                )
            )
        }
        optionLookup = lookup
        subtitleOptions = options
        if let selected = playerItem.currentMediaSelection.selectedMediaOption(in: group) {
            selectedSubtitleID = lookup.first(where: { $0.value == selected })?.key
        }
    }

    private func updateNowPlaying(title: String) {
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: title,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: currentTime,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(playbackRate) : 0.0,
        ]
        if duration > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = duration
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}
