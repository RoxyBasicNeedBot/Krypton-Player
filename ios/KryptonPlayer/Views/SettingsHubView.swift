import SwiftUI

enum SettingsDestination: String, Identifiable, Hashable {
    case player
    case decoder
    case audio
    case subtitle
    case lyrics
    case gestures
    case appearance
    case mediaLibrary
    case general
    case discord
    case watchParty
    case storage
    case stats
    case backup
    case updates
    case about

    var id: String { rawValue }

    var title: String {
        switch self {
        case .player: return "Player"
        case .decoder: return "Decoder"
        case .audio: return "Audio & EQ"
        case .subtitle: return "Subtitles"
        case .lyrics: return "Lyrics Studio"
        case .gestures: return "Gestures"
        case .appearance: return "Appearance"
        case .mediaLibrary: return "Media Library"
        case .general: return "General & APIs"
        case .discord: return "Discord RPC"
        case .watchParty: return "Watch Party"
        case .storage: return "Storage"
        case .stats: return "Watching Stats"
        case .backup: return "Backup & Restore"
        case .updates: return "Updates"
        case .about: return "About"
        }
    }

    var subtitle: String {
        switch self {
        case .player: return "Speed, aspect & resume"
        case .decoder: return "MPVKit, Metal & HDR"
        case .audio: return "Boost & background"
        case .subtitle: return "Style, delay & online"
        case .lyrics: return "LRCLIB synced lyrics"
        case .gestures: return "Double-tap & swipes"
        case .appearance: return "AMOLED & layout"
        case .mediaLibrary: return "Files & sorting"
        case .general: return "Profile & Keychain keys"
        case .discord: return "Live watching status"
        case .watchParty: return "Synced WebSocket rooms"
        case .storage: return "Cache & history"
        case .stats: return "Cinema Pass metrics"
        case .backup: return "JSON export & restore"
        case .updates: return "Release channel"
        case .about: return "Licenses & links"
        }
    }

    var icon: String {
        switch self {
        case .player: return "play.circle"
        case .decoder: return "cpu"
        case .audio: return "waveform"
        case .subtitle: return "captions.bubble"
        case .lyrics: return "music.note.list"
        case .gestures: return "hand.tap"
        case .appearance: return "circle.lefthalf.filled"
        case .mediaLibrary: return "folder"
        case .general: return "slider.horizontal.3"
        case .discord: return "bubble.left.and.bubble.right"
        case .watchParty: return "person.2"
        case .storage: return "internaldrive"
        case .stats: return "chart.bar"
        case .backup: return "arrow.clockwise.icloud"
        case .updates: return "arrow.down.circle"
        case .about: return "info.circle"
        }
    }
}

struct SettingsHubView: View {
    @EnvironmentObject private var store: KryptonStore
    @State private var searchText: String = ""
    @State private var passFlipped: Bool = false

    private let sections: [(String, [SettingsDestination])] = [
        ("Playback", [.player, .decoder, .audio, .subtitle, .lyrics, .gestures]),
        ("Interface & Library", [.appearance, .mediaLibrary, .general]),
        ("Connected", [.discord, .watchParty]),
        ("Data & System", [.storage, .stats, .backup, .updates, .about]),
    ]

    private let columns = [
        GridItem(.flexible(), spacing: KryptonTheme.settingsGridGap),
        GridItem(.flexible(), spacing: KryptonTheme.settingsGridGap),
    ]

    var body: some View {
        NavigationStack {
            ScrollView(.vertical, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    HStack {
                        Text("Settings")
                            .font(.largeTitle.weight(.bold))
                            .foregroundStyle(.white)
                        Spacer()
                        layoutSwitcherPill
                    }

                    if searchText.isEmpty {
                        cinemaMemberIDCard
                        apiHealthBanner
                    }

                    HStack(spacing: 10) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(KryptonTheme.textMuted)
                        TextField("Search settings", text: $searchText)
                            .foregroundStyle(.white)
                            .autocorrectionDisabled()
                        if !searchText.isEmpty {
                            Button { searchText = "" } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(KryptonTheme.textMuted)
                            }
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 44)
                    .kryptonCard(cornerRadius: 16, fill: Color(hex: 0x131313), border: KryptonTheme.settingsCardBorder)

                    ForEach(filteredSections, id: \.0) { sectionTitle, items in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(sectionTitle)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(KryptonTheme.textSection)

                            if store.gridSettingsLayout {
                                LazyVGrid(columns: columns, spacing: KryptonTheme.settingsGridGap) {
                                    ForEach(items) { destination in
                                        NavigationLink(value: destination) {
                                            settingsGridCard(destination)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            } else {
                                VStack(spacing: 8) {
                                    ForEach(items) { destination in
                                        NavigationLink(value: destination) {
                                            settingsListRow(destination)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 118)
            }
            .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
            .navigationDestination(for: SettingsDestination.self) { destination in
                SettingsDetailView(destination: destination)
            }
        }
    }

    private var layoutSwitcherPill: some View {
        HStack(spacing: 2) {
            Button {
                withAnimation(.spring(response: 0.25, dampingFraction: 0.84)) { store.gridSettingsLayout = true }
            } label: {
                Image(systemName: "square.grid.2x2")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(store.gridSettingsLayout ? .white : KryptonTheme.textMuted)
                    .frame(width: 34, height: 28)
                    .background(Capsule().fill(store.gridSettingsLayout ? Color(hex: 0x3E3E42) : .clear))
            }
            Button {
                withAnimation(.spring(response: 0.25, dampingFraction: 0.84)) { store.gridSettingsLayout = false }
            } label: {
                Image(systemName: "list.bullet")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(!store.gridSettingsLayout ? .white : KryptonTheme.textMuted)
                    .frame(width: 34, height: 28)
                    .background(Capsule().fill(!store.gridSettingsLayout ? Color(hex: 0x3E3E42) : .clear))
            }
        }
        .padding(3)
        .background(Capsule().fill(Color(hex: 0x232325)))
    }

    private var cinemaMemberIDCard: some View {
        Button {
            withAnimation(.spring(response: 0.38, dampingFraction: 0.82)) {
                passFlipped.toggle()
            }
        } label: {
            ZStack {
                if !passFlipped {
                    HStack(spacing: 14) {
                        Image("KryptonLogo")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 44, height: 44)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        VStack(alignment: .leading, spacing: 3) {
                            Text("CINEMA MEMBER")
                                .font(.system(size: 9.5, weight: .bold))
                                .tracking(1.3)
                                .foregroundStyle(KryptonTheme.textMuted)
                            Text(store.displayName)
                                .font(.headline.weight(.bold))
                                .foregroundStyle(.white)
                            Text(store.memberBio)
                                .font(.caption)
                                .foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Spacer()
                        Text("TAP")
                            .font(.system(size: 9.5, weight: .bold))
                            .foregroundStyle(KryptonTheme.textMuted)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(Color(hex: 0x222222)))
                    }
                } else {
                    HStack {
                        let mins = Int(store.totalWatchedSeconds / 60)
                        statMini("WATCHED", mins >= 60 ? "\(mins / 60)h \(mins % 60)m" : "\(mins)m")
                        Spacer()
                        statMini("LIBRARY", "\(store.localLibrary.count)")
                        Spacer()
                        statMini("STREAMS", "\(store.streamHistory.count)")
                        Spacer()
                        statMini("ENGINE", "MPV/AV")
                    }
                }
            }
            .padding(18)
            .frame(maxWidth: .infinity)
            .frame(minHeight: 88)
            .kryptonCard(cornerRadius: 22, fill: Color(hex: 0x171717), border: KryptonTheme.settingsCardBorder)
        }
        .buttonStyle(.plain)
    }

    private func statMini(_ label: String, _ value: String) -> some View {
        VStack(spacing: 4) {
            Text(value).font(.headline.monospacedDigit().weight(.bold)).foregroundStyle(.white)
            Text(label).font(.system(size: 9, weight: .bold)).tracking(0.8).foregroundStyle(KryptonTheme.textMuted)
        }
    }

    private var apiHealthBanner: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                statusDotPill("Firebase", active: KryptonConfig.hasBundledFirebase)
                statusDotPill("Gateway", active: KryptonConfig.hasBundledArchAPI)
                statusDotPill("TMDB", active: KryptonConfig.hasBundledTMDB || !store.effectiveTMDBKey.isEmpty)
                statusDotPill("Fanart", active: KryptonConfig.hasBundledFanart || !KryptonConfig.fanartApiKey.isEmpty)
                statusDotPill("OpenSub", active: KryptonConfig.hasBundledOpenSubtitles || !KryptonConfig.openSubtitlesApiKey.isEmpty)
                statusDotPill("Discord", active: KryptonConfig.hasBundledDiscord)
                statusDotPill("Telegram", active: KryptonConfig.hasBundledTelegram || !(KeychainStore.string(for: "krypton_approval_token") ?? "").isEmpty)
            }
        }
    }

    private func statusDotPill(_ label: String, active: Bool) -> some View {
        HStack(spacing: 6) {
            Circle()
                .fill(active ? KryptonTheme.updateBadge : KryptonTheme.textDisabled)
                .frame(width: 6, height: 6)
            Text(label)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(active ? .white : KryptonTheme.textMuted)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x131313), border: KryptonTheme.settingsCardBorder)
    }

    private var filteredSections: [(String, [SettingsDestination])] {
        let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return sections }
        return sections.compactMap { title, items in
            let matches = items.filter {
                $0.title.localizedCaseInsensitiveContains(q) ||
                    $0.subtitle.localizedCaseInsensitiveContains(q)
            }
            return matches.isEmpty ? nil : (title, matches)
        }
    }

    private func settingsGridCard(_ destination: SettingsDestination) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Image(systemName: destination.icon)
                .font(.system(size: 20, weight: .medium))
                .foregroundStyle(.white)
            Spacer()
            VStack(alignment: .leading, spacing: 2) {
                Text(destination.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                Text(destination.subtitle)
                    .font(.system(size: 12))
                    .foregroundStyle(KryptonTheme.textSecondary)
                    .lineLimit(1)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .frame(height: KryptonTheme.settingsCardHeight)
        .kryptonCard(
            cornerRadius: KryptonTheme.settingsCardCornerRadius,
            fill: KryptonTheme.settingsCard,
            border: KryptonTheme.settingsCardBorder
        )
    }

    private func settingsListRow(_ destination: SettingsDestination) -> some View {
        HStack(spacing: 14) {
            Image(systemName: destination.icon)
                .font(.system(size: 17, weight: .medium))
                .foregroundStyle(.white)
                .frame(width: 34, height: 34)
                .background(Circle().fill(Color.white.opacity(0.08)))
            VStack(alignment: .leading, spacing: 2) {
                Text(destination.title).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                Text(destination.subtitle).font(.caption).foregroundStyle(KryptonTheme.textSecondary)
            }
            Spacer()
            Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(KryptonTheme.textMuted)
        }
        .padding(12)
        .kryptonCard(cornerRadius: 16, fill: Color(hex: 0x131313), border: KryptonTheme.settingsCardBorder)
    }
}
