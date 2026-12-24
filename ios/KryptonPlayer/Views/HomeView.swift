import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: KryptonStore

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 22) {
                headerRow
                heroCard
                quickActionGrid

                if !store.continueWatching.isEmpty {
                    continueWatchingSection
                }

                librarySection
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 112)
        }
        .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
    }

    private var headerRow: some View {
        HStack(spacing: 12) {
            HStack(spacing: 10) {
                Image("KryptonLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 28, height: 28)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 1) {
                    Text("Krypton")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(.white)
                    Text(store.displayName)
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            }

            Spacer()

            Button {
                store.isShowingStreamSheet = true
            } label: {
                Image(systemName: "link")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }

            Button {
                store.isShowingFileImporter = true
            } label: {
                Image(systemName: "plus")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }
        }
    }

    private var heroCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text(store.lastPlayedItem == nil ? "READY TO WATCH" : "CONTINUE WATCHING")
                    .font(.system(size: 10, weight: .bold))
                    .tracking(1.1)
                    .foregroundStyle(KryptonTheme.textSection)
                Spacer()
                Text("iOS")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(Color.white.opacity(0.12)))
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(store.lastPlayedItem?.title ?? "Pure Black AMOLED Cinema")
                    .font(.title2.weight(.bold))
                    .foregroundStyle(.white)
                    .lineLimit(2)

                Text(
                    store.lastPlayedItem != nil
                        ? "Resume from \(formatShortTime(store.lastPlayedItem?.lastPositionSeconds ?? 0))"
                        : "Import videos from Files or open an HLS / direct stream URL with zero ads."
                )
                .font(.subheadline)
                .foregroundStyle(KryptonTheme.textSecondary)
                .lineLimit(2)
            }

            if let last = store.lastPlayedItem, last.progressFraction > 0 {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule()
                            .fill(Color.white.opacity(0.14))
                            .frame(height: 4)
                        Capsule()
                            .fill(.white)
                            .frame(width: geo.size.width * last.progressFraction, height: 4)
                    }
                }
                .frame(height: 4)
            }

            HStack(spacing: 10) {
                Button {
                    if let last = store.lastPlayedItem {
                        store.play(item: last)
                    } else {
                        store.isShowingFileImporter = true
                    }
                } label: {
                    Label(store.lastPlayedItem != nil ? "Resume" : "Import Video", systemImage: store.lastPlayedItem != nil ? "play.fill" : "folder.badge.plus")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(KryptonTheme.inkOnWhite)
                        .padding(.horizontal, 18)
                        .frame(height: 42)
                        .background(Capsule().fill(.white))
                }

                Button {
                    store.isShowingStreamSheet = true
                } label: {
                    Label("Stream URL", systemImage: "globe")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .frame(height: 42)
                        .kryptonCard(cornerRadius: 21, fill: KryptonTheme.elevatedSurface)
                }
            }
        }
        .padding(20)
        .background(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [KryptonTheme.elevatedSurface, KryptonTheme.settingsCard],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
        )
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1)
        )
    }

    private var quickActionGrid: some View {
        let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
        return LazyVGrid(columns: columns, spacing: 10) {
            quickActionTile(
                icon: "folder",
                title: "Files Library",
                subtitle: "\(store.localLibrary.count) videos"
            ) {
                store.isShowingFileImporter = true
            }

            quickActionTile(
                icon: "antenna.radiowaves.left.and.right",
                title: "Network Stream",
                subtitle: "HLS, MP4 & RTSP"
            ) {
                store.isShowingStreamSheet = true
            }

            quickActionTile(
                icon: "paperplane",
                title: "Telegram Cloud",
                subtitle: "Phase 3 TDLib"
            ) {
                store.showToast("Telegram Cloud arrives in Phase 3 (static TDLib)")
            }

            quickActionTile(
                icon: "safari",
                title: "Explore",
                subtitle: "Movies & TV"
            ) {
                store.selectedTab = .explore
            }
        }
    }

    private func quickActionTile(
        icon: String,
        title: String,
        subtitle: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(.white)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(Color.white.opacity(0.08)))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(subtitle)
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .frame(minHeight: 104, alignment: .topLeading)
            .kryptonCard(
                cornerRadius: KryptonTheme.settingsCardCornerRadius,
                fill: KryptonTheme.settingsCard,
                border: KryptonTheme.settingsCardBorder
            )
        }
        .buttonStyle(.plain)
    }

    private var continueWatchingSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Continue Watching")
                .font(.headline)
                .foregroundStyle(.white)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(store.continueWatching.prefix(10)) { item in
                        Button {
                            store.play(item: item)
                        } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .fill(KryptonTheme.elevatedSurface)
                                        .frame(width: 170, height: 96)
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 20))
                                        .foregroundStyle(.white.opacity(0.85))
                                }
                                Text(item.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                    .frame(width: 170, alignment: .leading)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var librarySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Local Videos")
                    .font(.headline)
                    .foregroundStyle(.white)
                Spacer()
                Button("Refresh") {
                    store.scanDocumentsFolder()
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(KryptonTheme.textSection)
            }

            if store.localLibrary.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "film.stack")
                        .font(.system(size: 26))
                        .foregroundStyle(KryptonTheme.textMuted)
                    Text("No videos imported yet")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                    Text("Tap + to pick videos from Files, or drop files into Krypton Player in the iOS Files app.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(24)
                .kryptonCard(
                    cornerRadius: 20,
                    fill: KryptonTheme.settingsCard,
                    border: KryptonTheme.settingsCardBorder
                )
            } else {
                VStack(spacing: 8) {
                    ForEach(store.localLibrary) { item in
                        Button {
                            store.play(item: item)
                        } label: {
                            HStack(spacing: 12) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .fill(KryptonTheme.elevatedSurface)
                                        .frame(width: 52, height: 40)
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 13))
                                        .foregroundStyle(.white)
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.title)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    Text(item.hostLabel)
                                        .font(.caption)
                                        .foregroundStyle(KryptonTheme.textMuted)
                                }
                                Spacer()
                                if item.durationSeconds > 0 {
                                    Text(formatShortTime(item.durationSeconds))
                                        .font(.caption.monospacedDigit())
                                        .foregroundStyle(KryptonTheme.textSecondary)
                                }
                            }
                            .padding(12)
                            .kryptonCard(
                                cornerRadius: 16,
                                fill: KryptonTheme.settingsCard,
                                border: KryptonTheme.settingsCardBorder
                            )
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button(role: .destructive) {
                                store.removeLibraryItem(item)
                            } label: {
                                Label("Remove from Library", systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
    }

    private func formatShortTime(_ seconds: Double) -> String {
        let total = max(0, Int(seconds))
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}
