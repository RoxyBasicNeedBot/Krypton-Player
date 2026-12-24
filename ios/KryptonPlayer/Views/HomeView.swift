import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: KryptonStore
    @State private var heroIndex: Int = 0
    @State private var showSummonSheet: Bool = false
    @State private var showRollSheet: Bool = false
    @State private var showRewrapSheet: Bool = false

    private let gridColumns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10),
    ]

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 20) {
                headerRow
                heroCarousel
                quickActionGrid

                if !store.continueWatching.isEmpty {
                    continueWatchingSection
                }

                librarySection
            }
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .padding(.bottom, 118)
        }
        .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
        .sheet(isPresented: $showSummonSheet) {
            SummonQuickPickSheet()
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showRollSheet) {
            GachaRollSheet()
                .presentationDetents([.medium])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showRewrapSheet) {
            Rewrap2026Sheet()
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
    }

    private var headerRow: some View {
        HStack(spacing: 10) {
            HStack(spacing: 10) {
                Image("KryptonLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 30, height: 30)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 1) {
                    Text("Krypton")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(.white)
                    Text(store.displayName)
                        .font(.caption2)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            }

            Spacer()

            Button {
                store.isShowingStreamSheet = true
            } label: {
                Image(systemName: "link")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }
            .accessibilityLabel("Network Stream")

            Button {
                store.isShowingTelegramSheet = true
            } label: {
                Image(systemName: "paperplane.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }
            .accessibilityLabel("Telegram Cloud")

            Button {
                store.selectedTab = .settings
            } label: {
                Circle()
                    .fill(KryptonTheme.elevatedSurface)
                    .frame(width: 38, height: 38)
                    .overlay(
                        Text(initials(for: store.displayName))
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.white)
                    )
                    .overlay(Circle().strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1))
            }
            .accessibilityLabel("Profile and Settings")
        }
    }

    private var heroCarousel: some View {
        VStack(spacing: 10) {
            TabView(selection: $heroIndex) {
                continueHeroCard.tag(0)
                summonHeroCard.tag(1)
                rollHeroCard.tag(2)
                rewrapHeroCard.tag(3)
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 196)

            HStack(spacing: 6) {
                ForEach(0..<4, id: \.self) { idx in
                    Capsule()
                        .fill(idx == heroIndex ? Color.white : Color.white.opacity(0.22))
                        .frame(width: idx == heroIndex ? 20 : 6, height: 5)
                        .animation(.spring(response: 0.28, dampingFraction: 0.8), value: heroIndex)
                }
            }
        }
    }

    private var continueHeroCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text(store.lastPlayedItem == nil ? "READY TO WATCH" : "CONTINUE WATCHING")
                    .font(.system(size: 10, weight: .bold))
                    .tracking(1.1)
                    .foregroundStyle(KryptonTheme.textSection)
                Spacer()
                Text("OLED")
                    .font(.system(size: 9.5, weight: .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(Color.white.opacity(0.12)))
            }

            VStack(alignment: .leading, spacing: 5) {
                Text(store.lastPlayedItem?.title ?? "Pure Black Cinema")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(.white)
                    .lineLimit(2)

                Text(
                    store.lastPlayedItem != nil
                        ? "Resume from \(formatShortTime(store.lastPlayedItem?.lastPositionSeconds ?? 0))"
                        : "Play local MKV/MP4 files, Telegram Cloud streams, or 40+ web hosts with zero ads."
                )
                .font(.caption)
                .foregroundStyle(KryptonTheme.textSecondary)
                .lineLimit(2)
            }

            if let last = store.lastPlayedItem, last.progressFraction > 0 {
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color.white.opacity(0.14)).frame(height: 4)
                        Capsule().fill(.white).frame(width: geo.size.width * last.progressFraction, height: 4)
                    }
                }
                .frame(height: 4)
            }

            Spacer(minLength: 0)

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
                        .frame(height: 40)
                        .background(Capsule().fill(.white))
                }

                Button {
                    store.isShowingStreamSheet = true
                } label: {
                    Label("Stream URL", systemImage: "globe")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 15)
                        .frame(height: 40)
                        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.elevatedSurface)
                }
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .fill(LinearGradient(colors: [KryptonTheme.elevatedSurface, KryptonTheme.settingsCard], startPoint: .topLeading, endPoint: .bottomTrailing))
        )
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1))
    }

    private var summonHeroCard: some View {
        heroPromoCard(
            badge: "SUMMON",
            badgeTint: KryptonTheme.textSilver,
            title: "Can't decide what to watch?",
            subtitle: "Instant smart picks from your library and saved streams based on watch progress.",
            ctaTitle: "Open Summon",
            ctaIcon: "sparkles",
            gradient: [Color(hex: 0x26262D), Color(hex: 0x131317)]
        ) {
            showSummonSheet = true
        }
    }

    private var rollHeroCard: some View {
        heroPromoCard(
            badge: "GACHA ROLL",
            badgeTint: Color(hex: 0xF5E27A),
            title: "Spin the Reel",
            subtitle: "Roll through your local videos and streams and jump straight into playback.",
            ctaTitle: "Roll Now",
            ctaIcon: "dice.fill",
            gradient: [Color(hex: 0x3A3522), Color(hex: 0x16140E)]
        ) {
            showRollSheet = true
        }
    }

    private var rewrapHeroCard: some View {
        heroPromoCard(
            badge: "2026 REWRAP",
            badgeTint: Color(hex: 0x7DD3FC),
            title: "Your Year in Cinema",
            subtitle: "Minutes watched, completed titles, top hosts, and your Cinema Pass card.",
            ctaTitle: "Open Rewrap",
            ctaIcon: "film.stack",
            gradient: [Color(hex: 0x282F37), Color(hex: 0x101317)]
        ) {
            showRewrapSheet = true
        }
    }

    private func heroPromoCard(
        badge: String,
        badgeTint: Color,
        title: String,
        subtitle: String,
        ctaTitle: String,
        ctaIcon: String,
        gradient: [Color],
        action: @escaping () -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(badge)
                .font(.system(size: 10, weight: .bold))
                .tracking(1.1)
                .foregroundStyle(badgeTint)
                .padding(.horizontal, 9)
                .padding(.vertical, 4)
                .background(Capsule().fill(badgeTint.opacity(0.14)))

            Text(title)
                .font(.title3.weight(.bold))
                .foregroundStyle(.white)
                .lineLimit(1)

            Text(subtitle)
                .font(.caption)
                .foregroundStyle(KryptonTheme.textSecondary)
                .lineLimit(2)

            Spacer(minLength: 0)

            Button(action: action) {
                Label(ctaTitle, systemImage: ctaIcon)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 18)
                    .frame(height: 40)
                    .background(Capsule().fill(.white))
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .fill(LinearGradient(colors: gradient, startPoint: .topLeading, endPoint: .bottomTrailing))
        )
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1))
    }

    private var quickActionGrid: some View {
        LazyVGrid(columns: gridColumns, spacing: 10) {
            quickActionTile(icon: "folder", title: "Import Files", subtitle: "\(store.localLibrary.count) videos") {
                store.isShowingFileImporter = true
            }
            quickActionTile(icon: "antenna.radiowaves.left.and.right", title: "Network Stream", subtitle: "40+ hosts & HLS") {
                store.isShowingStreamSheet = true
            }
            quickActionTile(icon: "paperplane", title: "Telegram Cloud", subtitle: KryptonConfig.hasBundledArchAPI || KryptonConfig.hasBundledTelegram ? "Connected ready" : "Bot / TDLib") {
                store.isShowingTelegramSheet = true
            }
            quickActionTile(icon: "safari", title: "Explore", subtitle: "Best Of & Highlights") {
                store.selectedTab = .explore
            }
        }
    }

    private func quickActionTile(icon: String, title: String, subtitle: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 17, weight: .medium))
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
            .frame(minHeight: 100, alignment: .topLeading)
            .kryptonCard(cornerRadius: KryptonTheme.settingsCardCornerRadius, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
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
                                ZStack(alignment: .bottomLeading) {
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .fill(KryptonTheme.elevatedSurface)
                                        .frame(width: 176, height: 100)
                                    Image(systemName: "play.fill")
                                        .font(.system(size: 20))
                                        .foregroundStyle(.white.opacity(0.88))
                                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    if item.progressFraction > 0 {
                                        GeometryReader { geo in
                                            ZStack(alignment: .leading) {
                                                Rectangle().fill(Color.white.opacity(0.20)).frame(height: 3)
                                                Rectangle().fill(.white).frame(width: geo.size.width * item.progressFraction, height: 3)
                                            }
                                            .frame(maxHeight: .infinity, alignment: .bottom)
                                        }
                                        .frame(width: 176, height: 100)
                                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                    }
                                }
                                Text(item.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                    .frame(width: 176, alignment: .leading)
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
            HStack(spacing: 10) {
                Text("Local Videos")
                    .font(.headline)
                    .foregroundStyle(.white)
                Spacer()
                Menu {
                    ForEach(LibrarySortOrder.allCases) { order in
                        Button {
                            store.librarySortOrder = order
                        } label: {
                            if store.librarySortOrder == order {
                                Label(order.rawValue, systemImage: "checkmark")
                            } else {
                                Text(order.rawValue)
                            }
                        }
                    }
                } label: {
                    Image(systemName: "arrow.up.arrow.down")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(KryptonTheme.textSection)
                        .frame(width: 32, height: 32)
                        .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard)
                }

                Button {
                    withAnimation(.spring(response: 0.25, dampingFraction: 0.85)) {
                        store.libraryGridView.toggle()
                    }
                } label: {
                    Image(systemName: store.libraryGridView ? "list.bullet" : "square.grid.2x2")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(KryptonTheme.textSection)
                        .frame(width: 32, height: 32)
                        .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard)
                }

                Button {
                    store.scanDocumentsFolder()
                    store.showToast("Library refreshed")
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(KryptonTheme.textSection)
                        .frame(width: 32, height: 32)
                        .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard)
                }
            }

            if store.localLibrary.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "film.stack")
                        .font(.system(size: 28))
                        .foregroundStyle(KryptonTheme.textMuted)
                    Text("No videos imported yet")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                    Text("Import videos from Files or drop MKV / MP4 / MOV files into Krypton Player inside the iOS Files app.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .multilineTextAlignment(.center)
                    Button("Import Video") {
                        store.isShowingFileImporter = true
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(.white))
                    .padding(.top, 4)
                }
                .frame(maxWidth: .infinity)
                .padding(24)
                .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
            } else if store.libraryGridView {
                LazyVGrid(columns: gridColumns, spacing: 10) {
                    ForEach(store.sortedLocalLibrary) { item in
                        Button {
                            store.play(item: item)
                        } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .fill(KryptonTheme.elevatedSurface)
                                        .frame(height: 98)
                                    Image(systemName: "play.circle.fill")
                                        .font(.system(size: 28))
                                        .foregroundStyle(.white.opacity(0.85))
                                }
                                Text(item.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                Text(item.durationSeconds > 0 ? formatShortTime(item.durationSeconds) : item.hostLabel)
                                    .font(.caption2)
                                    .foregroundStyle(KryptonTheme.textMuted)
                            }
                            .padding(10)
                            .kryptonCard(cornerRadius: 18, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button(role: .destructive) { store.removeLibraryItem(item) } label: {
                                Label("Remove from Library", systemImage: "trash")
                            }
                        }
                    }
                }
            } else {
                VStack(spacing: 8) {
                    ForEach(store.sortedLocalLibrary) { item in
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
                            .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button(role: .destructive) { store.removeLibraryItem(item) } label: {
                                Label("Remove from Library", systemImage: "trash")
                            }
                        }
                    }
                }
            }
        }
    }

    private func initials(for name: String) -> String {
        let parts = name.split(separator: " ").prefix(2)
        let letters = parts.compactMap { $0.first }.map(String.init).joined().uppercased()
        return letters.isEmpty ? "KP" : letters
    }

    private func formatShortTime(_ seconds: Double) -> String {
        let total = max(0, Int(seconds))
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}

private struct SummonQuickPickSheet: View {
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss

    private var picks: [MediaItem] {
        let combined = store.localLibrary + store.streamHistory.map {
            MediaItem(title: $0.title, urlString: $0.urlString, isRemote: true, hostLabel: $0.hostLabel, httpHeaders: $0.headers)
        }
        return Array(combined.prefix(6))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Summon picks videos from your library and recent streams so you spend zero time scrolling.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)

                    if picks.isEmpty {
                        Button("Import First Video") {
                            dismiss()
                            store.isShowingFileImporter = true
                        }
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(KryptonTheme.inkOnWhite)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(Capsule().fill(.white))
                    } else {
                        ForEach(picks) { item in
                            Button {
                                dismiss()
                                store.play(item: item)
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: item.isRemote ? "globe" : "film")
                                        .foregroundStyle(.white)
                                        .frame(width: 36, height: 36)
                                        .background(Circle().fill(Color.white.opacity(0.08)))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.title).font(.subheadline.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                                        Text(item.hostLabel).font(.caption).foregroundStyle(KryptonTheme.textMuted)
                                    }
                                    Spacer()
                                    Image(systemName: "play.fill").font(.caption).foregroundStyle(.white)
                                }
                                .padding(12)
                                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(18)
            }
            .background(KryptonTheme.sheetBackground.ignoresSafeArea())
            .navigationTitle("Summon")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }.foregroundStyle(.white)
                }
            }
        }
    }
}

private struct GachaRollSheet: View {
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss
    @State private var isRolling: Bool = false
    @State private var currentPick: MediaItem?
    @State private var rouletteTitle: String = "Tap Roll to pick a video"

    private var pool: [MediaItem] {
        store.localLibrary + store.streamHistory.map {
            MediaItem(title: $0.title, urlString: $0.urlString, isRemote: true, hostLabel: $0.hostLabel, httpHeaders: $0.headers)
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 22) {
                Spacer()
                VStack(spacing: 10) {
                    Image(systemName: "dice.fill")
                        .font(.system(size: 38))
                        .foregroundStyle(Color(hex: 0xF5E27A))
                        .rotationEffect(.degrees(isRolling ? 360 : 0))
                        .animation(isRolling ? .linear(duration: 0.45).repeatForever(autoreverses: false) : .default, value: isRolling)

                    Text(rouletteTitle)
                        .font(.title3.weight(.bold))
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .padding(.horizontal, 18)

                    if let pick = currentPick {
                        Text(pick.hostLabel)
                            .font(.caption)
                            .foregroundStyle(KryptonTheme.textSecondary)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .kryptonCard(cornerRadius: 22, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)

                HStack(spacing: 12) {
                    Button {
                        Task { await spin() }
                    } label: {
                        Text(isRolling ? "Rolling..." : "Roll")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .kryptonCard(cornerRadius: 24, fill: KryptonTheme.elevatedSurface)
                    }
                    .disabled(isRolling || pool.isEmpty)

                    if let pick = currentPick {
                        Button {
                            dismiss()
                            store.play(item: pick)
                        } label: {
                            Label("Play Now", systemImage: "play.fill")
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(KryptonTheme.inkOnWhite)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .background(Capsule().fill(.white))
                        }
                    }
                }
                Spacer()
            }
            .padding(20)
            .background(KryptonTheme.sheetBackground.ignoresSafeArea())
            .navigationTitle("Gacha Roll")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Close") { dismiss() }.foregroundStyle(.white)
                }
            }
            .onAppear {
                if pool.isEmpty {
                    rouletteTitle = "Add a local video or stream first"
                }
            }
        }
    }

    private func spin() async {
        let candidates = pool
        guard !candidates.isEmpty else { return }
        isRolling = true
        currentPick = nil
        for step in 0..<10 {
            rouletteTitle = candidates[step % candidates.count].title
            let delay = UInt64(60_000_000 + step * 18_000_000)
            try? await Task.sleep(nanoseconds: delay)
        }
        let chosen = candidates.randomElement()!
        rouletteTitle = chosen.title
        currentPick = chosen
        isRolling = false
    }
}

private struct Rewrap2026Sheet: View {
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss

    private var watchHoursText: String {
        let mins = Int(store.totalWatchedSeconds / 60)
        if mins >= 60 { return "\(mins / 60)h \(mins % 60)m" }
        return "\(mins)m"
    }

    private var topHost: String {
        let counts = Dictionary(grouping: store.streamHistory, by: \.hostLabel).mapValues(\.count)
        return counts.max(by: { $0.value < $1.value })?.key ?? "Local Library"
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("2026 REWRAP")
                            .font(.system(size: 11, weight: .bold))
                            .tracking(1.6)
                            .foregroundStyle(Color(hex: 0x7DD3FC))
                        Text(store.displayName)
                            .font(.largeTitle.weight(.bold))
                            .foregroundStyle(.white)
                        Text("Your OLED Cinema recap — computed locally on device with zero tracking.")
                            .font(.subheadline)
                            .foregroundStyle(KryptonTheme.textSecondary)
                    }
                    .padding(22)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        RoundedRectangle(cornerRadius: 24, style: .continuous)
                            .fill(LinearGradient(colors: [Color(hex: 0x282F37), Color(hex: 0x111316)], startPoint: .topLeading, endPoint: .bottomTrailing))
                    )
                    .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1))

                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                        statCard("WATCH TIME", watchHoursText)
                        statCard("COMPLETED", "\(store.videosCompletedCount)")
                        statCard("LIBRARY", "\(store.localLibrary.count)")
                        statCard("TOP HOST", topHost)
                    }

                    if !store.customInterests.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("YOUR GENRE VIBE")
                                .font(.system(size: 10, weight: .bold))
                                .tracking(1.1)
                                .foregroundStyle(KryptonTheme.textSection)
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(store.customInterests, id: \.self) { tag in
                                        Text(tag)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 6)
                                            .background(Capsule().fill(Color.white.opacity(0.10)))
                                    }
                                }
                            }
                        }
                        .padding(16)
                        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                    }
                }
                .padding(18)
            }
            .background(KryptonTheme.pureBlack.ignoresSafeArea())
            .navigationTitle("2026 Rewrap")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }.foregroundStyle(.white)
                }
            }
        }
    }

    private func statCard(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label)
                .font(.system(size: 10, weight: .bold))
                .tracking(1.0)
                .foregroundStyle(KryptonTheme.textMuted)
            Text(value)
                .font(.title2.weight(.bold))
                .foregroundStyle(.white)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
    }
}
