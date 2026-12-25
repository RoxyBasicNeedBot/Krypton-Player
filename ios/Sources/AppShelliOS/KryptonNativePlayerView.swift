#if os(iOS)
import AVFoundation
import AVKit
import SwiftUI

struct KryptonPlayableItem: Identifiable, Hashable {
    let id: UUID
    let title: String
    let url: URL
    let needsSecurityScope: Bool
    let httpHeaders: [String: String]

    init(
        id: UUID = UUID(),
        title: String,
        url: URL,
        needsSecurityScope: Bool = false,
        httpHeaders: [String: String] = [:]
    ) {
        self.id = id
        self.title = title
        self.url = url
        self.needsSecurityScope = needsSecurityScope
        self.httpHeaders = httpHeaders
    }
}

/// Native `AVPlayerViewController` presentation supporting VideoToolbox hardware
/// decoding, PiP, AirPlay, scrubber, ±10s skip, and background audio playback.
struct KryptonNativePlayerSheet: View {
    let item: KryptonPlayableItem
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            KryptonAVPlayerRepresentable(item: item)
                .ignoresSafeArea()
        }
        .preferredColorScheme(.dark)
        .onAppear {
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [.allowAirPlay])
            try? AVAudioSession.sharedInstance().setActive(true)
        }
        .overlay(alignment: .topLeading) {
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 34, height: 34)
                    .background(.ultraThinMaterial, in: Circle())
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.18), lineWidth: 0.75))
            }
            .padding(.leading, 16)
            .padding(.top, 12)
            .accessibilityLabel(Text(verbatim: "Close Player"))
        }
    }
}

private struct KryptonAVPlayerRepresentable: UIViewControllerRepresentable {
    let item: KryptonPlayableItem

    final class Coordinator {
        var didStartScope = false
        var scopedURL: URL?
        var player: AVPlayer?

        deinit {
            player?.pause()
            if didStartScope, let url = scopedURL {
                url.stopAccessingSecurityScopedResource()
            }
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        controller.allowsPictureInPicturePlayback = true
        controller.canStartPictureInPictureAutomaticallyFromInline = true
        controller.showsPlaybackControls = true
        controller.entersFullScreenWhenPlaybackBegins = false
        controller.view.backgroundColor = .black

        if item.needsSecurityScope && item.url.isFileURL {
            context.coordinator.didStartScope = item.url.startAccessingSecurityScopedResource()
            context.coordinator.scopedURL = item.url
        }

        let playerItem: AVPlayerItem
        if !item.url.isFileURL && !item.httpHeaders.isEmpty {
            let asset = AVURLAsset(
                url: item.url,
                options: ["AVURLAssetHTTPHeaderFieldsKey": item.httpHeaders]
            )
            playerItem = AVPlayerItem(asset: asset)
        } else {
            playerItem = AVPlayerItem(url: item.url)
        }
        let player = AVPlayer(playerItem: playerItem)
        context.coordinator.player = player
        controller.player = player
        player.play()
        return controller
    }

    func updateUIViewController(_ uiViewController: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ uiViewController: AVPlayerViewController, coordinator: Coordinator) {
        uiViewController.player?.pause()
        uiViewController.player = nil
        if coordinator.didStartScope, let url = coordinator.scopedURL {
            url.stopAccessingSecurityScopedResource()
            coordinator.didStartScope = false
        }
    }
}
#endif
