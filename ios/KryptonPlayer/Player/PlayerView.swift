import AVKit
import SwiftUI

struct PlayerView: View {
    let item: MediaItem
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss
    @StateObject private var engine = AVPlayerPlaybackEngine()

    @State private var showControls: Bool = true
    @State private var isScrubbing: Bool = false
    @State private var scrubPosition: Double = 0
    @State private var showSpeedSheet: Bool = false
    @State private var showSubtitlesSheet: Bool = false
    @State private var hideTask: Task<Void, Never>?
    @State private var sessionStart: Date = Date()

    private let speeds: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5, 3.0]

    var body: some View {
        ZStack {
            KryptonTheme.pureBlack.ignoresSafeArea()

            AVPlayerSurface(player: engine.player)
                .ignoresSafeArea()
                .contentShape(Rectangle())
                .onTapGesture {
                    withAnimation(.easeInOut(duration: 0.18)) {
                        showControls.toggle()
                    }
                    if showControls { scheduleAutoHide() }
                }

            if engine.isBuffering && engine.errorMessage == nil {
                ProgressView()
                    .progressViewStyle(.circular)
                    .tint(.white)
                    .scaleEffect(1.3)
            }

            if let errorMessage = engine.errorMessage {
                VStack(spacing: 14) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.system(size: 30, weight: .semibold))
                        .foregroundStyle(KryptonTheme.destructiveAccent)
                    Text("Cannot play this video")
                        .font(.headline)
                        .foregroundStyle(.white)
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                    Text("AVPlayer handles MP4, MOV, M4V, and HLS. Full MKV / ASS / Dolby support arrives with MPVKit in Phase 2.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textMuted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                    Button("Close") { dismiss() }
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(KryptonTheme.inkOnWhite)
                        .padding(.horizontal, 24)
                        .padding(.vertical, 10)
                        .background(Capsule().fill(.white))
                }
            }

            if showControls && engine.errorMessage == nil {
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
            let startPos = store.resumePlayback ? item.lastPositionSeconds : 0
            engine.load(
                item: item,
                startPosition: startPos,
                defaultRate: Float(store.defaultPlaybackSpeed),
                backgroundAudio: store.backgroundAudio
            )
            scheduleAutoHide()
        }
        .onDisappear {
            hideTask?.cancel()
            UIApplication.shared.isIdleTimerDisabled = false
            store.updateProgress(
                for: item.id,
                positionSeconds: engine.currentTime,
                durationSeconds: engine.duration
            )
            store.addWatchedTime(Date().timeIntervalSince(sessionStart))
            engine.stop()
        }
        .sheet(isPresented: $showSpeedSheet) {
            speedSheet
                .presentationDetents([.height(280)])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showSubtitlesSheet) {
            subtitleSheet
                .presentationDetents([.medium])
                .presentationDragIndicator(.visible)
        }
    }

    private var controlsOverlay: some View {
        ZStack {
            LinearGradient(
                colors: [.black.opacity(0.68), .clear, .black.opacity(0.76)],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()
            .allowsHitTesting(false)

            VStack(spacing: 0) {
                // Top bar
                HStack(spacing: 12) {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.down")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Circle().fill(KryptonTheme.chromeBase.opacity(0.72)))
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.title)
                            .font(.headline)
                            .foregroundStyle(.white)
                            .lineLimit(1)
                        Text(item.hostLabel)
                            .font(.caption)
                            .foregroundStyle(KryptonTheme.textSecondary)
                    }
                    Spacer()
                    Button { showSubtitlesSheet = true } label: {
                        Image(systemName: "captions.bubble")
                            .font(.system(size: 17, weight: .medium))
                            .foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Circle().fill(KryptonTheme.chromeBase.opacity(0.72)))
                    }
                    Button { showSpeedSheet = true } label: {
                        Text(String(format: "%.2gx", engine.playbackRate))
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(height: 36)
                            .background(Capsule().fill(KryptonTheme.chromeBase.opacity(0.72)))
                    }
                }
                .padding(.horizontal, 18)
                .padding(.top, 16)

                Spacer()

                // Center playback controls
                HStack(spacing: 38) {
                    if store.showSeekButtons {
                        Button {
                            engine.seek(by: -store.seekIncrementSeconds)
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
                        engine.togglePlayPause()
                        scheduleAutoHide()
                    } label: {
                        Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 32, weight: .bold))
                            .foregroundStyle(KryptonTheme.inkOnWhite)
                            .frame(width: 72, height: 72)
                            .background(Circle().fill(.white))
                    }

                    if store.showSeekButtons {
                        Button {
                            engine.seek(by: store.seekIncrementSeconds)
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

                // Bottom seekbar
                VStack(spacing: 6) {
                    Slider(
                        value: Binding(
                            get: { isScrubbing ? scrubPosition : engine.currentTime },
                            set: { newVal in
                                scrubPosition = newVal
                            }
                        ),
                        in: 0...max(engine.duration, 1),
                        onEditingChanged: { editing in
                            isScrubbing = editing
                            if editing {
                                hideTask?.cancel()
                            } else {
                                engine.seek(to: scrubPosition)
                                scheduleAutoHide()
                            }
                        }
                    )
                    .tint(.white)

                    HStack {
                        Text(formatTime(isScrubbing ? scrubPosition : engine.currentTime))
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.white)
                        Spacer()
                        Button {
                            store.showRemainingTime.toggle()
                        } label: {
                            Text(
                                store.showRemainingTime
                                    ? "-\(formatTime(max(0, engine.duration - (isScrubbing ? scrubPosition : engine.currentTime))))"
                                    : formatTime(engine.duration)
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

    private var speedSheet: some View {
        NavigationStack {
            List {
                ForEach(speeds, id: \.self) { rate in
                    Button {
                        engine.setRate(rate)
                        showSpeedSheet = false
                    } label: {
                        HStack {
                            Text(String(format: "%.2gx", rate))
                                .foregroundStyle(.white)
                            Spacer()
                            if abs(engine.playbackRate - rate) < 0.01 {
                                Image(systemName: "checkmark")
                                    .foregroundStyle(.white)
                            }
                        }
                    }
                    .listRowBackground(KryptonTheme.cardSurface)
                }
            }
            .scrollContentBackground(.hidden)
            .background(KryptonTheme.sheetBackground)
            .navigationTitle("Playback Speed")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private var subtitleSheet: some View {
        NavigationStack {
            List {
                Button {
                    engine.selectSubtitle(id: nil)
                    showSubtitlesSheet = false
                } label: {
                    HStack {
                        Text("Off")
                            .foregroundStyle(.white)
                        Spacer()
                        if engine.selectedSubtitleID == nil {
                            Image(systemName: "checkmark").foregroundStyle(.white)
                        }
                    }
                }
                .listRowBackground(KryptonTheme.cardSurface)

                if engine.subtitleOptions.isEmpty {
                    Text("No embedded subtitle tracks detected.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .listRowBackground(KryptonTheme.sheetBackground)
                } else {
                    ForEach(engine.subtitleOptions) { opt in
                        Button {
                            engine.selectSubtitle(id: opt.id)
                            showSubtitlesSheet = false
                        } label: {
                            HStack {
                                Text(opt.displayName)
                                    .foregroundStyle(.white)
                                Spacer()
                                if engine.selectedSubtitleID == opt.id {
                                    Image(systemName: "checkmark").foregroundStyle(.white)
                                }
                            }
                        }
                        .listRowBackground(KryptonTheme.cardSurface)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(KryptonTheme.sheetBackground)
            .navigationTitle("Subtitles")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private func scheduleAutoHide() {
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled, !isScrubbing, engine.isPlaying else { return }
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
        if h > 0 {
            return String(format: "%d:%02d:%02d", h, m, s)
        }
        return String(format: "%d:%02d", m, s)
    }
}

private struct AVPlayerSurface: UIViewControllerRepresentable {
    let player: AVPlayer

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.player = player
        vc.showsPlaybackControls = false
        vc.videoGravity = .resizeAspect
        vc.view.backgroundColor = .black
        return vc
    }

    func updateUIViewController(_ uiViewController: AVPlayerViewController, context: Context) {
        if uiViewController.player !== player {
            uiViewController.player = player
        }
    }
}
