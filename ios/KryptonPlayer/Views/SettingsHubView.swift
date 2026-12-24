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
        case .lyrics: return "Lyrics"
        case .gestures: return "Gestures"
        case .appearance: return "Appearance"
        case .mediaLibrary: return "Media Library"
        case .general: return "General"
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
        case .player: return "Speed, seek & resume"
        case .decoder: return "VideoToolbox & HW"
        case .audio: return "Tracks & background"
        case .subtitle: return "Style & language"
        case .lyrics: return "Synced lyrics studio"
        case .gestures: return "Double-tap & swipes"
        case .appearance: return "AMOLED & font"
        case .mediaLibrary: return "Files & folders"
        case .general: return "Profile & TMDB key"
        case .discord: return "Live watching status"
        case .watchParty: return "Synced rooms"
        case .storage: return "Cache & history"
        case .stats: return "Watch duration"
        case .backup: return "Export & import"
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
                VStack(alignment: .leading, spacing: 20) {
                    Text("Settings")
                        .font(.largeTitle.weight(.bold))
                        .foregroundStyle(.white)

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
                    .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)

                    if searchText.isEmpty && !store.hideSettingsRecommendations {
                        quickSetupCard
                    }

                    ForEach(filteredSections, id: \.0) { sectionTitle, items in
                        VStack(alignment: .leading, spacing: 10) {
                            Text(sectionTitle)
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(KryptonTheme.textSection)

                            LazyVGrid(columns: columns, spacing: KryptonTheme.settingsGridGap) {
                                ForEach(items) { destination in
                                    NavigationLink(value: destination) {
                                        settingsGridCard(destination)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 112)
            }
            .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
            .navigationDestination(for: SettingsDestination.self) { destination in
                SettingsDetailView(destination: destination)
            }
        }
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

    private var quickSetupCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Quick Setup")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(KryptonTheme.textSection)
                Spacer()
                Button("Hide") {
                    withAnimation {
                        store.hideSettingsRecommendations = true
                    }
                }
                .font(.caption.weight(.medium))
                .foregroundStyle(KryptonTheme.textSecondary)
            }

            HStack(spacing: 12) {
                Image(systemName: "sparkles")
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(.white)
                    .frame(width: 36, height: 36)
                    .background(Circle().fill(Color.white.opacity(0.08)))
                VStack(alignment: .leading, spacing: 2) {
                    Text("iOS Phase 1 Build")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                    Text("AVPlayer active now. Add your TMDB key in General to enable Explore.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .kryptonCard(
                cornerRadius: KryptonTheme.settingsCardCornerRadius,
                fill: KryptonTheme.settingsCard,
                border: KryptonTheme.settingsCardBorder
            )
        }
    }

    private func settingsGridCard(_ destination: SettingsDestination) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Image(systemName: destination.icon)
                .font(.system(size: 21, weight: .medium))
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
}
