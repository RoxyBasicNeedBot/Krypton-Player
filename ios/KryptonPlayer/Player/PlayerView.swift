import AVKit
import MediaPlayer
import SwiftUI
#if canImport(Libmpv)
import Libmpv
#endif

private enum QuickToolsSection: String, CaseIterable, Identifiable {
    case playback = "Playback"
    case audio = "Audio"
    case subtitles = "Subtitles"
    case lyrics = "Lyrics"
    case party = "Party"

    var id: String { rawValue }
}

@MainActor
final class PlayerSessionController: ObservableObject {
    @Published var isPlaying: Bool = false
    @Published var isBuffering: Bool = true
    @Published var currentTime: Double = 0
    @Published var duration: Double = 0
    @Published var playbackRate: Float = 1.0
    @Published var errorMessage: String?
    @Published var isHDRContent: Bool = false
    @Published var audioTracks: [PlaybackTrackInfo] = []
    @Published var subtitleTracks: [PlaybackTrackInfo] = []
    @Published var selectedAudioID: Int?
    @Published var selectedSubtitleID: Int?

    #if canImport(Libmpv)
    let mpvHost = MpvMetalHostController()
    let usesLibmpv = true
    #else
    let usesLibmpv = false
    #endif

    let avEngine = AVPlayerPlaybackEngine()
    private var avMirrorTask: Task<Void, Never>?

    var activeBackendName: String {
        usesLibmpv ? "MPVKit + Metal (VideoToolbox)" : "AVPlayer (Native)"
    }

    func load(item: MediaItem, store: KryptonStore) {
        let startPos = store.resumePlayback ? item.lastPositionSeconds : 0
        playbackRate = Float(store.defaultPlaybackSpeed)
        errorMessage = nil
        isBuffering = true

        #if canImport(Libmpv)
        guard let url = item.resolvedURL else {
            errorMessage = "Unable to open this media URL."
            isBuffering = false
            return
        }
        mpvHost.hardwareDecoding = store.hardwareDecoding
        mpvHost.hdrEnabled = store.hdrEnabled
        mpvHost.subtitleFontSize = store.subtitleTextSize
        mpvHost.subtitleBold = store.subtitleBold
        mpvHost.subtitleBackground = store.subtitleBackground
        mpvHost.applyEmbeddedStyles = store.applyEmbeddedStyles
        mpvHost.preferredSubLang = store.preferredSubtitleLanguage
        mpvHost.preferredAudioLang = store.preferredAudioLanguage

        mpvHost.onPropertyDouble = { [weak self] name, value in
            guard let self else { return }
            switch name {
            case "time-pos":
                if value.isFinite && value >= 0 { self.currentTime = value }
            case "duration":
                if value.isFinite && value > 0 { self.duration = value }
            case "speed":
                self.playbackRate = Float(value)
            case "video-params/sig-peak":
                self.isHDRContent = value > 1.2
            default:
                break
            }
        }
        mpvHost.onPropertyFlag = { [weak self] name, value in
            guard let self else { return }
            switch name {
            case "pause":
                self.isPlaying = !value
            case "paused-for-cache":
                self.isBuffering = value
            default:
                break
            }
        }
        mpvHost.onFileLoaded = { [weak self] in
            self?.isBuffering = false
            self?.isPlaying = true
            self?.mpvHost.setSubtitleDelay(store.subtitleDelaySeconds)
            self?.mpvHost.setAspectOverride(store.aspectRatioPreset.mpvValue)
            self?.mpvHost.setVolume(store.audioBoostPercent)
        }
        mpvHost.onTrackListChanged = { [weak self] audio, subs in
            guard let self else { return }
            self.audioTracks = audio
            self.subtitleTracks = subs
            self.selectedAudioID = audio.first(where: \.isSelected)?.id
            self.selectedSubtitleID = subs.first(where: \.isSelected)?.id
        }
        mpvHost.onError = { [weak self] message in
            self?.isBuffering = false
            self?.errorMessage = message
        }

        try? AVAudioSession.sharedInstance().setCategory(store.backgroundAudio ? .playback : .ambient, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        mpvHost.load(url: url, headers: item.httpHeaders, startPosition: startPos, rate: playbackRate)
        #else
        avEngine.load(item: item, startPosition: startPos, defaultRate: playbackRate, backgroundAudio: store.backgroundAudio)
        avMirrorTask?.cancel()
        avMirrorTask = Task { @MainActor [weak self] in
            while !Task.isCancelled, let self {
                self.isPlaying = self.avEngine.isPlaying
                self.isBuffering = self.avEngine.isBuffering
                self.currentTime = self.avEngine.currentTime
                self.duration = self.avEngine.duration
                self.playbackRate = self.avEngine.playbackRate
                self.errorMessage = self.avEngine.errorMessage
                self.subtitleTracks = self.avEngine.subtitleOptions.enumerated().map { idx, opt in
                    PlaybackTrackInfo(
                        id: idx + 1,
                        title: opt.displayName,
                        language: opt.languageTag,
                        codec: nil,
                        isSelected: self.avEngine.selectedSubtitleID == opt.id,
                        isDefault: false,
                        isExternal: false
                    )
                }
                self.selectedSubtitleID = self.subtitleTracks.first(where: \.isSelected)?.id
                try? await Task.sleep(nanoseconds: 250_000_000)
            }
        }
        #endif
    }

    func togglePlayPause() {
        #if canImport(Libmpv)
        mpvHost.togglePlayPause()
        #else
        avEngine.togglePlayPause()
        #endif
    }

    func seek(to seconds: Double) {
        #if canImport(Libmpv)
        mpvHost.seek(to: seconds)
        currentTime = max(0, seconds)
        #else
        avEngine.seek(to: seconds)
        #endif
    }

    func seek(by delta: Double) {
        #if canImport(Libmpv)
        mpvHost.seek(by: delta)
        #else
        avEngine.seek(by: delta)
        #endif
    }

    func setRate(_ rate: Float) {
        playbackRate = rate
        #if canImport(Libmpv)
        mpvHost.setRate(rate)
        #else
        avEngine.setRate(rate)
        #endif
    }

    func setAspect(_ preset: AspectRatioPreset) {
        #if canImport(Libmpv)
        mpvHost.setAspectOverride(preset.mpvValue)
        #endif
    }

    func setHDR(_ enabled: Bool) {
        #if canImport(Libmpv)
        mpvHost.setHDR(enabled)
        #endif
    }

    func setVolumePercent(_ percent: Double) {
        #if canImport(Libmpv)
        mpvHost.setVolume(percent)
        #else
        avEngine.player.volume = Float(max(0, min(percent / 100.0, 1.0)))
        #endif
    }

    func setSubtitleDelay(_ delay: Double) {
        #if canImport(Libmpv)
        mpvHost.setSubtitleDelay(delay)
        #endif
    }

    func applySubtitleStyle(store: KryptonStore) {
        #if canImport(Libmpv)
        mpvHost.applySubtitleStyle(
            fontSize: store.subtitleTextSize,
            bold: store.subtitleBold,
            background: store.subtitleBackground,
            embeddedStyles: store.applyEmbeddedStyles
        )
        #endif
    }

    func selectAudio(id: Int?) {
        selectedAudioID = id
        #if canImport(Libmpv)
        mpvHost.selectAudioTrack(id: id)
        #endif
    }

    func selectSubtitle(id: Int?) {
        selectedSubtitleID = id
        #if canImport(Libmpv)
        mpvHost.selectSubtitleTrack(id: id)
        #else
        if let id, id > 0, id <= avEngine.subtitleOptions.count {
            avEngine.selectSubtitle(id: avEngine.subtitleOptions[id - 1].id)
        } else {
            avEngine.selectSubtitle(id: nil)
        }
        #endif
    }

    func loadExternalSubtitle(localURL: URL) {
        #if canImport(Libmpv)
        mpvHost.addExternalSubtitle(pathOrURL: localURL.path, select: true)
        #endif
    }

    func shutdown() {
        avMirrorTask?.cancel()
        avMirrorTask = nil
        #if canImport(Libmpv)
        mpvHost.shutdown()
        #else
        avEngine.stop()
        #endif
    }
}

struct PlayerView: View {
    let item: MediaItem
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss
    @StateObject private var session = PlayerSessionController()
    @StateObject private var watchParty = WatchPartyClient.shared

    @State private var showControls: Bool = true
    @State private var isScrubbing: Bool = false
    @State private var scrubPosition: Double = 0
    @State private var showQuickTools: Bool = false
    @State private var activeToolsTab: QuickToolsSection = .playback
    @State private var hideTask: Task<Void, Never>?
    @State private var sessionStart: Date = Date()
    @State private var seekHudText: String?
    @State private var dragHudText: String?
    @State private var dragStartBrightness: CGFloat?
    @State private var dragStartVolume: Double?
    @State private var showLyricsOverlay: Bool = false
    @State private var lyricLines: [LyricLine] = []
    @State private var lyricQuery: String = ""
    @State private var onlineSubResults: [OnlineSubtitleItem] = []
    @State private var subSearchQuery: String = ""
    @State private var isSearchingSubs: Bool = false
    @State private var partyRoomInput: String = ""
    @State private var partyChatInput: String = ""

    private let speeds: [Float] = [0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5, 3.0]

    var body: some View {
        ZStack {
            KryptonTheme.pureBlack.ignoresSafeArea()

            #if canImport(Libmpv)
            MpvPlayerSurface(controller: session.mpvHost)
                .ignoresSafeArea()
            #else
            AVPlayerSurface(player: session.avEngine.player, preset: store.aspectRatioPreset)
                .ignoresSafeArea()
            #endif

            gestureLayer

            if showLyricsOverlay, let activeLine = currentLyricLine {
                VStack {
                    Spacer()
                    Text(activeLine.text)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                        .background(Capsule().fill(Color.black.opacity(0.68)))
                        .padding(.bottom, showControls ? 110 : 38)
                }
                .allowsHitTesting(false)
            }

            if let seekHudText {
                Text(seekHudText)
                    .font(.headline.monospacedDigit().weight(.bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(Capsule().fill(KryptonTheme.surface1.opacity(0.88)))
                    .allowsHitTesting(false)
            }

            if let dragHudText {
                Text(dragHudText)
                    .font(.subheadline.monospacedDigit().weight(.semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(Capsule().fill(KryptonTheme.surface1.opacity(0.88)))
                    .allowsHitTesting(false)
            }

            if session.isBuffering && session.errorMessage == nil {
                ProgressView()
                    .progressViewStyle(.circular)
                    .tint(.white)
                    .scaleEffect(1.3)
            }

            if let errorMessage = session.errorMessage {
                errorStateView(errorMessage)
            }

            if showControls && session.errorMessage == nil {
                controlsOverlay
                    .transition(.opacity)
            }
        }
        .statusBarHidden(true)
        .onAppear {
            if store.keepScreenAwake {
                UIApplication.shared.isIdleTimerDisabled = true
            }
            sessionStart = Date()
            lyricQuery = item.title
            subSearchQuery = item.title
            session.load(item: item, store: store)
            scheduleAutoHide()
        }
        .onDisappear {
            hideTask?.cancel()
            UIApplication.shared.isIdleTimerDisabled = false
            store.updateProgress(
                for: item.id,
                positionSeconds: session.currentTime,
                durationSeconds: session.duration
            )
            store.addWatchedTime(Date().timeIntervalSince(sessionStart))
            session.shutdown()
        }
        .sheet(isPresented: $showQuickTools) {
            quickToolsSheet
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
    }

    private var currentLyricLine: LyricLine? {
        guard !lyricLines.isEmpty else { return nil }
        return lyricLines.last(where: { $0.timeSeconds <= session.currentTime }) ?? lyricLines.first
    }

    private var gestureLayer: some View {
        GeometryReader { geo in
            HStack(spacing: 0) {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture(count: 2) {
                        guard store.doubleTapSeekEnabled else { return }
                        session.seek(by: -store.seekIncrementSeconds)
                        flashSeekHud("-\(Int(store.seekIncrementSeconds))s")
                        scheduleAutoHide()
                    }
                    .onTapGesture(count: 1) {
                        toggleControls()
                    }
                    .gesture(
                        DragGesture(minimumDistance: 24)
                            .onChanged { value in
                                guard store.brightnessSwipeGesture, abs(value.translation.height) > abs(value.translation.width) else { return }
                                if dragStartBrightness == nil {
                                    dragStartBrightness = UIScreen.main.brightness
                                }
                                let base = dragStartBrightness ?? UIScreen.main.brightness
                                let delta = CGFloat(-value.translation.height / max(geo.size.height * 0.7, 1))
                                let next = max(0.05, min(1.0, base + delta))
                                UIScreen.main.brightness = next
                                dragHudText = "Brightness \(Int(next * 100))%"
                            }
                            .onEnded { _ in
                                dragStartBrightness = nil
                                dragHudText = nil
                            }
                    )

                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture(count: 2) {
                        guard store.doubleTapSeekEnabled else { return }
                        session.seek(by: store.seekIncrementSeconds)
                        flashSeekHud("+\(Int(store.seekIncrementSeconds))s")
                        scheduleAutoHide()
                    }
                    .onTapGesture(count: 1) {
                        toggleControls()
                    }
                    .gesture(
                        DragGesture(minimumDistance: 24)
                            .onChanged { value in
                                guard store.volumeSwipeGesture, abs(value.translation.height) > abs(value.translation.width) else { return }
                                if dragStartVolume == nil {
                                    dragStartVolume = store.audioBoostPercent
                                }
                                let maxVol = session.usesLibmpv ? 200.0 : 100.0
                                let base = dragStartVolume ?? store.audioBoostPercent
                                let delta = Double(-value.translation.height / max(geo.size.height * 0.7, 1)) * maxVol
                                let next = max(0, min(maxVol, base + delta))
                                store.audioBoostPercent = next
                                session.setVolumePercent(next)
                                dragHudText = "Volume \(Int(next))%"
                            }
                            .onEnded { _ in
                                dragStartVolume = nil
                                dragHudText = nil
                            }
                    )
            }
        }
        .ignoresSafeArea()
    }

    private func errorStateView(_ message: String) -> some View {
        VStack(spacing: 14) {
            Image(systemName: "exclamationmark.triangle")
                .font(.system(size: 30, weight: .semibold))
                .foregroundStyle(KryptonTheme.destructiveAccent)
            Text("Cannot play this video")
                .font(.headline)
                .foregroundStyle(.white)
            Text(message)
                .font(.subheadline)
                .foregroundStyle(KryptonTheme.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)
            Text("Active engine: \(session.activeBackendName)")
                .font(.caption)
                .foregroundStyle(KryptonTheme.textMuted)
            Button("Close") { dismiss() }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(KryptonTheme.inkOnWhite)
                .padding(.horizontal, 24)
                .padding(.vertical, 10)
                .background(Capsule().fill(.white))
        }
    }

    private var controlsOverlay: some View {
        ZStack {
            LinearGradient(
                colors: [.black.opacity(0.72), .clear, .black.opacity(0.82)],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()
            .allowsHitTesting(false)

            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.down")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Circle().fill(KryptonTheme.surface1.opacity(0.82)))
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(item.title)
                                .font(.headline)
                                .foregroundStyle(.white)
                                .lineLimit(1)
                            if session.isHDRContent {
                                Text("HDR")
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(KryptonTheme.inkOnWhite)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(Capsule().fill(Color(hex: 0xF5C518)))
                            }
                        }
                        Text("\(item.hostLabel) • \(session.usesLibmpv ? "MPV Metal" : "AVPlayer")")
                            .font(.caption2)
                            .foregroundStyle(KryptonTheme.textSecondary)
                    }
                    Spacer()

                    Button {
                        activeToolsTab = .subtitles
                        showQuickTools = true
                    } label: {
                        Image(systemName: "captions.bubble")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(KryptonTheme.surface1.opacity(0.82)))
                    }

                    Button {
                        activeToolsTab = .playback
                        showQuickTools = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(KryptonTheme.surface1.opacity(0.82)))
                    }
                }
                .padding(.horizontal, 18)
                .padding(.top, 16)

                Spacer()

                HStack(spacing: 38) {
                    if store.showSeekButtons {
                        Button {
                            session.seek(by: -store.seekIncrementSeconds)
                            flashSeekHud("-\(Int(store.seekIncrementSeconds))s")
                            scheduleAutoHide()
                        } label: {
                            Image(systemName: "gobackward.10")
                                .font(.system(size: 28, weight: .medium))
                                .foregroundStyle(.white)
                                .frame(width: 56, height: 56)
                                .background(Circle().fill(Color.black.opacity(0.45)))
                        }
                    }

                    Button {
                        session.togglePlayPause()
                        if watchParty.isConnected {
                            watchParty.sendSync(action: session.isPlaying ? "pause" : "play", positionSeconds: session.currentTime)
                        }
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: session.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 32, weight: .bold))
                            .foregroundStyle(KryptonTheme.inkOnWhite)
                            .frame(width: 72, height: 72)
                            .background(Circle().fill(.white))
                    }

                    if store.showSeekButtons {
                        Button {
                            session.seek(by: store.seekIncrementSeconds)
                            flashSeekHud("+\(Int(store.seekIncrementSeconds))s")
                            scheduleAutoHide()
                        } label: {
                            Image(systemName: "goforward.10")
                                .font(.system(size: 28, weight: .medium))
                                .foregroundStyle(.white)
                                .frame(width: 56, height: 56)
                                .background(Circle().fill(Color.black.opacity(0.45)))
                        }
                    }
                }

                Spacer()

                VStack(spacing: 6) {
                    Slider(
                        value: Binding(
                            get: { isScrubbing ? scrubPosition : session.currentTime },
                            set: { newVal in scrubPosition = newVal }
                        ),
                        in: 0...max(session.duration, 1),
                        onEditingChanged: { editing in
                            isScrubbing = editing
                            if editing {
                                hideTask?.cancel()
                            } else {
                                session.seek(to: scrubPosition)
                                if watchParty.isConnected {
                                    watchParty.sendSync(action: "seek", positionSeconds: scrubPosition)
                                }
                                scheduleAutoHide()
                            }
                        }
                    )
                    .tint(.white)

                    HStack {
                        Text(formatTime(isScrubbing ? scrubPosition : session.currentTime))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.white)
                        Spacer()
                        Button {
                            activeToolsTab = .playback
                            showQuickTools = true
                        } label: {
                            Text(String(format: "%.2gx • %@", session.playbackRate, store.aspectRatioPreset.rawValue))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(KryptonTheme.textSilver)
                        }
                        Spacer()
                        Button { store.showRemainingTime.toggle() } label: {
                            Text(
                                store.showRemainingTime
                                    ? "-\(formatTime(max(0, session.duration - (isScrubbing ? scrubPosition : session.currentTime))))"
                                    : formatTime(session.duration)
                            )
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(KryptonTheme.textSecondary)
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 22)
            }
        }
    }

    private var quickToolsSheet: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(QuickToolsSection.allCases) { section in
                            let active = (activeToolsTab == section)
                            Button {
                                withAnimation(.spring(response: 0.25, dampingFraction: 0.85)) {
                                    activeToolsTab = section
                                }
                            } label: {
                                Text(section.rawValue)
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(active ? KryptonTheme.inkOnWhite : KryptonTheme.textSilver)
                                    .padding(.horizontal, 14)
                                    .frame(height: 34)
                                    .background(Capsule().fill(active ? Color.white : KryptonTheme.controlSurface))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                }

                ScrollView(.vertical, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 16) {
                        switch activeToolsTab {
                        case .playback: playbackToolsContent
                        case .audio: audioToolsContent
                        case .subtitles: subtitleToolsContent
                        case .lyrics: lyricsToolsContent
                        case .party: partyToolsContent
                        }
                    }
                    .padding(16)
                }
            }
            .background(KryptonTheme.sheetBackground.ignoresSafeArea())
            .navigationTitle("Quick Tools")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showQuickTools = false }.foregroundStyle(.white)
                }
            }
        }
    }

    private var playbackToolsContent: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("SPEED").font(.system(size: 10, weight: .bold)).tracking(1.1).foregroundStyle(KryptonTheme.textSection)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 62), spacing: 8)], spacing: 8) {
                    ForEach(speeds, id: \.self) { rate in
                        let active = abs(session.playbackRate - rate) < 0.01
                        Button {
                            session.setRate(rate)
                        } label: {
                            Text(String(format: "%.2gx", rate))
                                .font(.caption.weight(.bold))
                                .foregroundStyle(active ? KryptonTheme.inkOnWhite : .white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 36)
                                .background(Capsule().fill(active ? Color.white : KryptonTheme.controlSurface))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(14)
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)

            VStack(alignment: .leading, spacing: 10) {
                Text("ASPECT RATIO").font(.system(size: 10, weight: .bold)).tracking(1.1).foregroundStyle(KryptonTheme.textSection)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 74), spacing: 8)], spacing: 8) {
                    ForEach(AspectRatioPreset.allCases) { preset in
                        let active = (store.aspectRatioPreset == preset)
                        Button {
                            store.aspectRatioPreset = preset
                            session.setAspect(preset)
                        } label: {
                            Text(preset.rawValue)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(active ? KryptonTheme.inkOnWhite : .white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 34)
                                .background(Capsule().fill(active ? Color.white : KryptonTheme.controlSurface))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(14)
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)

            VStack(spacing: 0) {
                Toggle("HDR / EDR Metal Tone-Map", isOn: Binding(
                    get: { store.hdrEnabled },
                    set: { newVal in
                        store.hdrEnabled = newVal
                        session.setHDR(newVal)
                    }
                ))
                .tint(.white)
                .foregroundStyle(.white)
                .padding(14)
                Divider().background(Color.white.opacity(0.08))
                HStack {
                    Text("Engine").foregroundStyle(KryptonTheme.textSilver)
                    Spacer()
                    Text(session.activeBackendName).font(.caption).foregroundStyle(KryptonTheme.textMuted)
                }
                .padding(14)
            }
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)
        }
    }

    private var audioToolsContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Volume Boost")
                        .foregroundStyle(.white)
                    Spacer()
                    Text("\(Int(store.audioBoostPercent))%")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(KryptonTheme.textSilver)
                }
                Slider(value: Binding(
                    get: { store.audioBoostPercent },
                    set: { val in
                        store.audioBoostPercent = val
                        session.setVolumePercent(val)
                    }
                ), in: 0...(session.usesLibmpv ? 200 : 100), step: 5)
                .tint(.white)
            }
            .padding(14)
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)

            Text("AUDIO TRACKS").font(.system(size: 10, weight: .bold)).tracking(1.1).foregroundStyle(KryptonTheme.textSection)
            if session.audioTracks.isEmpty {
                Text("Default audio track active.")
                    .font(.subheadline)
                    .foregroundStyle(KryptonTheme.textSecondary)
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)
            } else {
                ForEach(session.audioTracks) { track in
                    Button { session.selectAudio(id: track.id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(track.title).foregroundStyle(.white).font(.subheadline.weight(.medium))
                                if let codec = track.codec {
                                    Text(codec.uppercased()).font(.caption2).foregroundStyle(KryptonTheme.textMuted)
                                }
                            }
                            Spacer()
                            if track.id == session.selectedAudioID {
                                Image(systemName: "checkmark").foregroundStyle(.white)
                            }
                        }
                        .padding(14)
                        .kryptonCard(cornerRadius: 16, fill: KryptonTheme.surface1)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var subtitleToolsContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(spacing: 8) {
                Button { session.selectSubtitle(id: nil) } label: {
                    HStack {
                        Text("Off").foregroundStyle(.white)
                        Spacer()
                        if session.selectedSubtitleID == nil { Image(systemName: "checkmark").foregroundStyle(.white) }
                    }
                    .padding(12)
                    .kryptonCard(cornerRadius: 14, fill: KryptonTheme.surface1)
                }
                .buttonStyle(.plain)

                ForEach(session.subtitleTracks) { track in
                    Button { session.selectSubtitle(id: track.id) } label: {
                        HStack {
                            Text(track.title).foregroundStyle(.white).lineLimit(1)
                            Spacer()
                            if track.id == session.selectedSubtitleID { Image(systemName: "checkmark").foregroundStyle(.white) }
                        }
                        .padding(12)
                        .kryptonCard(cornerRadius: 14, fill: KryptonTheme.surface1)
                    }
                    .buttonStyle(.plain)
                }
            }

            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("Subtitle Delay").foregroundStyle(.white)
                    Spacer()
                    Text(String(format: "%+.1fs", store.subtitleDelaySeconds)).font(.caption.monospacedDigit()).foregroundStyle(KryptonTheme.textSilver)
                }
                Slider(value: Binding(
                    get: { store.subtitleDelaySeconds },
                    set: { val in
                        store.subtitleDelaySeconds = val
                        session.setSubtitleDelay(val)
                    }
                ), in: -5...5, step: 0.1)
                .tint(.white)

                HStack {
                    Text("Text Size").foregroundStyle(.white)
                    Spacer()
                    Text("\(Int(store.subtitleTextSize))").font(.caption.monospacedDigit()).foregroundStyle(KryptonTheme.textSilver)
                }
                Slider(value: Binding(
                    get: { store.subtitleTextSize },
                    set: { val in
                        store.subtitleTextSize = val
                        session.applySubtitleStyle(store: store)
                    }
                ), in: 20...64, step: 2)
                .tint(.white)
            }
            .padding(14)
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)

            VStack(alignment: .leading, spacing: 10) {
                Text("ONLINE SUBTITLES").font(.system(size: 10, weight: .bold)).tracking(1.1).foregroundStyle(KryptonTheme.textSection)
                HStack(spacing: 8) {
                    TextField("Movie or episode title", text: $subSearchQuery)
                        .foregroundStyle(.white)
                        .padding(11)
                        .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
                    Button(isSearchingSubs ? "..." : "Search") {
                        Task { await searchAndShowSubtitles() }
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(.white))
                }
                ForEach(onlineSubResults.prefix(8)) { sub in
                    Button {
                        Task {
                            if let localURL = try? await SubtitleService.shared.downloadToCache(sub) {
                                session.loadExternalSubtitle(localURL: localURL)
                                store.showToast("Loaded \(sub.language.uppercased()) subtitle")
                                showQuickTools = false
                            } else {
                                store.showToast("Download failed")
                            }
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(sub.title).font(.caption.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                                Text("\(sub.source) • \(sub.language.uppercased())").font(.caption2).foregroundStyle(KryptonTheme.textMuted)
                            }
                            Spacer()
                            Image(systemName: "arrow.down.circle").foregroundStyle(.white)
                        }
                        .padding(11)
                        .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(14)
            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.surface1)
        }
    }

    private var lyricsToolsContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            Toggle("Show synced overlay", isOn: $showLyricsOverlay)
                .tint(.white)
                .foregroundStyle(.white)
                .padding(14)
                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.surface1)

            HStack(spacing: 8) {
                TextField("Track title", text: $lyricQuery)
                    .foregroundStyle(.white)
                    .padding(11)
                    .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
                Button("Fetch") {
                    Task {
                        lyricLines = (try? await LyricsService.shared.searchSyncedLyrics(trackTitle: lyricQuery)) ?? []
                        if !lyricLines.isEmpty { showLyricsOverlay = true }
                        else { store.showToast("No lyrics found on LRCLIB") }
                    }
                }
                .font(.caption.weight(.bold))
                .foregroundStyle(KryptonTheme.inkOnWhite)
                .padding(.horizontal, 14)
                .frame(height: 40)
                .background(Capsule().fill(.white))
            }

            ForEach(lyricLines.prefix(40)) { line in
                Text(line.text)
                    .font(.subheadline)
                    .foregroundStyle(currentLyricLine?.id == line.id ? .white : KryptonTheme.textMuted)
                    .padding(.vertical, 2)
            }
        }
    }

    private var partyToolsContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                TextField("Room ID", text: $partyRoomInput)
                    .foregroundStyle(.white)
                    .padding(11)
                    .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
                Button(watchParty.isConnected ? "Leave" : "Join") {
                    if watchParty.isConnected {
                        watchParty.disconnect()
                    } else {
                        let token = KeychainStore.string(for: "krypton_approval_token") ?? ""
                        watchParty.connect(roomID: partyRoomInput, token: token)
                    }
                }
                .font(.caption.weight(.bold))
                .foregroundStyle(KryptonTheme.inkOnWhite)
                .padding(.horizontal, 14)
                .frame(height: 40)
                .background(Capsule().fill(.white))
            }

            if let status = watchParty.statusMessage {
                Text(status).font(.caption).foregroundStyle(KryptonTheme.textSecondary)
            }

            ForEach(watchParty.messages) { msg in
                VStack(alignment: .leading, spacing: 2) {
                    Text(msg.sender).font(.caption2.weight(.bold)).foregroundStyle(KryptonTheme.textSilver)
                    Text(msg.text).font(.subheadline).foregroundStyle(.white)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
            }

            if watchParty.isConnected {
                HStack(spacing: 8) {
                    TextField("Message room...", text: $partyChatInput)
                        .foregroundStyle(.white)
                        .padding(11)
                        .kryptonCard(cornerRadius: 12, fill: KryptonTheme.controlSurface)
                    Button("Send") {
                        let clean = partyChatInput.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !clean.isEmpty else { return }
                        watchParty.sendChat(clean, sender: store.displayName)
                        partyChatInput = ""
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(.white))
                }
            }
        }
    }

    private func toggleControls() {
        withAnimation(.easeInOut(duration: 0.18)) {
            showControls.toggle()
        }
        if showControls { scheduleAutoHide() }
    }

    private func flashSeekHud(_ text: String) {
        seekHudText = text
        Task {
            try? await Task.sleep(nanoseconds: 750_000_000)
            if seekHudText == text { seekHudText = nil }
        }
    }

    private func searchAndShowSubtitles() async {
        isSearchingSubs = true
        defer { isSearchingSubs = false }
        onlineSubResults = await SubtitleService.shared.search(
            query: subSearchQuery,
            language: store.preferredSubtitleLanguage
        )
        if onlineSubResults.isEmpty {
            store.showToast("No online subtitles matched")
        }
    }

    private func scheduleAutoHide() {
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled, !isScrubbing, !showQuickTools, session.isPlaying else { return }
            withAnimation(.easeInOut(duration: 0.2)) {
                showControls = false
            }
        }
    }

    private func formatTime(_ seconds: Double) -> String {
        guard seconds.isFinite && seconds >= 0 else { return "0:00" }
        let total = Int(seconds)
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}

#if canImport(Libmpv)
private struct MpvPlayerSurface: UIViewControllerRepresentable {
    let controller: MpvMetalHostController

    func makeUIViewController(context: Context) -> MpvMetalHostController {
        controller
    }

    func updateUIViewController(_ uiViewController: MpvMetalHostController, context: Context) {}
}
#endif

private struct AVPlayerSurface: UIViewControllerRepresentable {
    let player: AVPlayer
    let preset: AspectRatioPreset

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.player = player
        vc.showsPlaybackControls = false
        vc.videoGravity = gravity(for: preset)
        vc.view.backgroundColor = .black
        return vc
    }

    func updateUIViewController(_ uiViewController: AVPlayerViewController, context: Context) {
        if uiViewController.player !== player {
            uiViewController.player = player
        }
        uiViewController.videoGravity = gravity(for: preset)
    }

    private func gravity(for preset: AspectRatioPreset) -> AVLayerVideoGravity {
        switch preset {
        case .fill: return .resizeAspectFill
        case .stretch: return .resize
        default: return .resizeAspect
        }
    }
}
