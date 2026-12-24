import SwiftUI

private enum ExploreSubTab: String, CaseIterable, Identifiable {
    case explore = "Explore"
    case highlights = "Highlights"
    case bestOf = "Best Of"

    var id: String { rawValue }
}

private let imdbGold = Color(hex: 0xF5C518)
private let bestOfCoral = Color(hex: 0xFF8A6C)
private let highlightsSky = Color(hex: 0x7DD3FC)

struct ExploreView: View {
    @EnvironmentObject private var store: KryptonStore
    @State private var subTab: ExploreSubTab = .explore
    @State private var heroItems: [TMDBTitle] = []
    @State private var rails: [ExploreCategory: [TMDBTitle]] = [:]
    @State private var people: [TMDBPerson] = []
    @State private var bestOfCategory: BestOfCategory = .popularMovies
    @State private var bestOfItems: [TMDBTitle] = []
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?
    @State private var selectedTitle: TMDBTitle?
    @State private var newInterest: String = ""

    private let interestPresets = ["Sci-Fi", "Thriller", "Anime", "Cyberpunk", "Noir", "Comedy", "Drama", "Documentary", "Horror", "Action"]

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 20) {
                headerRow
                subNavPill

                if !store.canUseExplore {
                    apiKeyPromptCard
                } else {
                    switch subTab {
                    case .explore:
                        exploreContent
                    case .highlights:
                        highlightsContent
                    case .bestOf:
                        bestOfContent
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 118)
        }
        .background((subTab == .highlights ? Color(hex: 0x07080A) : KryptonTheme.appBackground(pureBlack: store.pureBlackTheme)).ignoresSafeArea())
        .task(id: "\(store.configRevision)_\(store.tmdbApiKey)") {
            await loadExploreFeed()
        }
        .task(id: "\(bestOfCategory.rawValue)_\(store.tmdbRegion)_\(store.configRevision)") {
            await loadBestOf()
        }
        .sheet(item: $selectedTitle) { title in
            TitleDetailSheet(title: title)
        }
    }

    private var headerRow: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("Explore")
                    .font(.largeTitle.weight(.bold))
                    .foregroundStyle(.white)
                Text(KryptonConfig.hasBundledArchAPI ? "Powered by Arch Gateway" : "Movies, shows, highlights & cast")
                    .font(.caption)
                    .foregroundStyle(KryptonTheme.textSecondary)
            }
            Spacer()
            Button {
                Task {
                    await loadExploreFeed()
                    await loadBestOf()
                }
            } label: {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }
        }
    }

    private var subNavPill: some View {
        HStack(spacing: 4) {
            ForEach(ExploreSubTab.allCases) { tab in
                let active = (subTab == tab)
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        subTab = tab
                    }
                } label: {
                    Text(tab.rawValue)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(active ? KryptonTheme.inkOnWhite : KryptonTheme.textSecondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 36)
                        .background(Capsule().fill(active ? Color.white : Color.clear))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(4)
        .kryptonCard(cornerRadius: 22, fill: KryptonTheme.cardSurface)
    }

    // MARK: Explore Tab

    private var exploreContent: some View {
        VStack(alignment: .leading, spacing: 22) {
            if isLoading && heroItems.isEmpty {
                ProgressView().tint(.white).frame(maxWidth: .infinity).padding(.vertical, 60)
            } else if let errorMessage, heroItems.isEmpty {
                errorRetryCard(errorMessage) { Task { await loadExploreFeed() } }
            } else {
                if let hero = heroItems.first {
                    heroBillboard(hero)
                }

                if !people.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Popular Artists")
                            .font(.headline)
                            .foregroundStyle(.white)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(people.prefix(16)) { person in
                                    VStack(spacing: 6) {
                                        AsyncImage(url: person.avatarURL) { img in
                                            img.resizable().scaledToFill()
                                        } placeholder: {
                                            Circle().fill(KryptonTheme.elevatedSurface)
                                                .overlay(Text(String(person.name.prefix(2)).uppercased()).font(.caption.weight(.bold)).foregroundStyle(.white))
                                        }
                                        .frame(width: 62, height: 62)
                                        .clipShape(Circle())
                                        .overlay(Circle().strokeBorder(Color.white.opacity(0.20), lineWidth: 1))
                                        Text(person.name)
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(.white)
                                            .lineLimit(1)
                                            .frame(width: 72)
                                    }
                                }
                            }
                        }
                    }
                }

                ForEach(ExploreCategory.allCases) { category in
                    if let list = rails[category], !list.isEmpty {
                        posterRail(title: category.rawValue, items: list)
                    }
                }
            }
        }
    }

    // MARK: Highlights Tab

    private var highlightsContent: some View {
        VStack(alignment: .leading, spacing: 20) {
            if !store.dismissHighlightsIntro {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text("HIGHLIGHTS")
                            .font(.system(size: 10, weight: .bold))
                            .tracking(1.3)
                            .foregroundStyle(highlightsSky)
                        Spacer()
                        Button("Dismiss") {
                            withAnimation { store.dismissHighlightsIntro = true }
                        }
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(KryptonTheme.textMuted)
                    }
                    Text("Curated picks tuned to your genres and favorite artists.")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                }
                .padding(16)
                .kryptonCard(cornerRadius: 20, fill: Color(hex: 0x101319), border: highlightsSky.opacity(0.22))
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Interest Studio")
                    .font(.headline)
                    .foregroundStyle(.white)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(Set(interestPresets + store.customInterests)).sorted(), id: \.self) { tag in
                            let selected = store.customInterests.contains { $0.caseInsensitiveCompare(tag) == .orderedSame }
                            Button {
                                store.toggleInterest(tag)
                            } label: {
                                Text(tag)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(selected ? KryptonTheme.inkOnWhite : .white)
                                    .padding(.horizontal, 12)
                                    .frame(height: 32)
                                    .background(Capsule().fill(selected ? highlightsSky : KryptonTheme.settingsCard))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                HStack(spacing: 8) {
                    TextField("Add custom genre or topic", text: $newInterest)
                        .foregroundStyle(.white)
                        .padding(11)
                        .kryptonCard(cornerRadius: 12, fill: KryptonTheme.settingsCard)
                    Button("Add") {
                        store.toggleInterest(newInterest)
                        newInterest = ""
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(Capsule().fill(.white))
                }
            }

            if !people.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 12) {
                        ForEach(people.prefix(12)) { person in
                            VStack(spacing: 6) {
                                AsyncImage(url: person.avatarURL) { img in
                                    img.resizable().scaledToFill()
                                } placeholder: {
                                    Circle().fill(KryptonTheme.elevatedSurface)
                                }
                                .frame(width: 58, height: 58)
                                .clipShape(Circle())
                                .padding(2)
                                .overlay(Circle().strokeBorder(LinearGradient(colors: [highlightsSky, Color.white.opacity(0.4)], startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 1.5))
                                Text(person.name.split(separator: " ").first.map(String.init) ?? person.name)
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(KryptonTheme.textSilver)
                                    .lineLimit(1)
                            }
                        }
                    }
                }
            }

            ForEach(Array(heroItems.prefix(8).enumerated()), id: \.element.uniqueKey) { idx, title in
                Button {
                    selectedTitle = title
                } label: {
                    VStack(alignment: .leading, spacing: 10) {
                        AsyncImage(url: title.backdropURL) { img in
                            img.resizable().scaledToFill()
                        } placeholder: {
                            Rectangle().fill(KryptonTheme.elevatedSurface)
                        }
                        .frame(height: idx % 2 == 0 ? 185 : 150)
                        .frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

                        Text(title.title)
                            .font(.headline)
                            .foregroundStyle(.white)
                            .lineLimit(1)
                        Text(title.overview)
                            .font(.caption)
                            .foregroundStyle(KryptonTheme.textSecondary)
                            .lineLimit(2)
                        HStack(spacing: 8) {
                            Text(title.isTVShow ? "SERIES" : "FILM")
                                .font(.system(size: 9.5, weight: .bold))
                                .foregroundStyle(highlightsSky)
                            Text("• \(title.yearText) • ★ \(title.ratingText)")
                                .font(.caption2)
                                .foregroundStyle(KryptonTheme.textMuted)
                        }
                    }
                    .padding(12)
                    .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: Best Of Tab

    private var bestOfContent: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Image(systemName: "trophy.fill")
                        .foregroundStyle(imdbGold)
                    Text("BEST OF CINEMA")
                        .font(.system(size: 11, weight: .bold))
                        .tracking(1.3)
                        .foregroundStyle(imdbGold)
                }
                Text(bestOfCategory.rawValue)
                    .font(.title2.weight(.bold))
                    .foregroundStyle(.white)
            }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(LinearGradient(colors: [imdbGold.opacity(0.18), bestOfCoral.opacity(0.10), KryptonTheme.settingsCard], startPoint: .topLeading, endPoint: .bottomTrailing))
            )
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(imdbGold.opacity(0.28), lineWidth: 1))

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(BestOfCategory.allCases) { category in
                        let active = (bestOfCategory == category)
                        Button {
                            withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                                bestOfCategory = category
                            }
                        } label: {
                            Text(category.rawValue)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(active ? KryptonTheme.inkOnWhite : .white)
                                .padding(.horizontal, 14)
                                .frame(height: 34)
                                .background(Capsule().fill(active ? imdbGold : KryptonTheme.settingsCard))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if bestOfItems.isEmpty {
                ProgressView().tint(imdbGold).frame(maxWidth: .infinity).padding(.vertical, 48)
            } else {
                ForEach(Array(bestOfItems.enumerated()), id: \.element.uniqueKey) { idx, title in
                    let rankColor = idx == 0 ? imdbGold : (idx == 1 ? bestOfCoral : (idx == 2 ? highlightsSky : KryptonTheme.textMuted))
                    Button {
                        selectedTitle = title
                    } label: {
                        HStack(spacing: 12) {
                            Text("#\(idx + 1)")
                                .font(.headline.monospacedDigit().weight(.bold))
                                .foregroundStyle(rankColor)
                                .frame(width: 34)

                            AsyncImage(url: title.posterURL) { img in
                                img.resizable().scaledToFill()
                            } placeholder: {
                                Rectangle().fill(KryptonTheme.elevatedSurface)
                            }
                            .frame(width: 56, height: 82)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                            VStack(alignment: .leading, spacing: 4) {
                                Text(title.title)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(2)
                                Text("\(title.isTVShow ? "TV Series" : "Movie") • \(title.yearText) • ★ \(title.ratingText)")
                                    .font(.caption)
                                    .foregroundStyle(idx == 0 ? imdbGold : KryptonTheme.textSecondary)
                                Text(title.overview)
                                    .font(.caption2)
                                    .foregroundStyle(KryptonTheme.textMuted)
                                    .lineLimit(2)
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .kryptonCard(cornerRadius: 18, fill: KryptonTheme.settingsCard, border: idx == 0 ? imdbGold.opacity(0.32) : KryptonTheme.settingsCardBorder)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: Shared Components

    private func heroBillboard(_ title: TMDBTitle) -> some View {
        Button {
            selectedTitle = title
        } label: {
            ZStack(alignment: .bottomLeading) {
                AsyncImage(url: title.backdropURL) { image in
                    image.resizable().scaledToFill()
                } placeholder: {
                    Rectangle().fill(KryptonTheme.elevatedSurface)
                }
                .frame(height: 230)
                .frame(maxWidth: .infinity)
                .clipped()

                LinearGradient(colors: [.clear, .black.opacity(0.94)], startPoint: .top, endPoint: .bottom)

                VStack(alignment: .leading, spacing: 6) {
                    Text("#1 TRENDING NOW")
                        .font(.system(size: 10, weight: .bold))
                        .tracking(1.1)
                        .foregroundStyle(imdbGold)
                    Text(title.title)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(.white)
                        .lineLimit(2)
                    Text("\(title.isTVShow ? "TV Series" : "Movie") • \(title.yearText) • ★ \(title.ratingText)")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(KryptonTheme.textSilver)
                }
                .padding(18)
            }
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func posterRail(title: String, items: [TMDBTitle]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title)
                .font(.headline)
                .foregroundStyle(.white)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(items.prefix(15), id: \.uniqueKey) { item in
                        Button {
                            selectedTitle = item
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                AsyncImage(url: item.posterURL) { img in
                                    img.resizable().scaledToFill()
                                } placeholder: {
                                    RoundedRectangle(cornerRadius: 12, style: .continuous).fill(KryptonTheme.elevatedSurface)
                                }
                                .frame(width: 112, height: 164)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                Text(item.title)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                    .frame(width: 112, alignment: .leading)
                                Text("★ \(item.ratingText) • \(item.yearText)")
                                    .font(.caption2)
                                    .foregroundStyle(KryptonTheme.textMuted)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var apiKeyPromptCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image(systemName: "sparkles.tv")
                .font(.system(size: 26, weight: .medium))
                .foregroundStyle(.white)
            Text("Connect Gateway or TMDB")
                .font(.headline)
                .foregroundStyle(.white)
            Text("Add your free TMDB v3 API key in Settings → General, or build via GitHub Actions with ARCH_API_URL / TMDB_API_KEY secrets.")
                .font(.subheadline)
                .foregroundStyle(KryptonTheme.textSecondary)
            Button {
                store.selectedTab = .settings
            } label: {
                Text("Open Settings")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(KryptonTheme.inkOnWhite)
                    .padding(.horizontal, 18)
                    .frame(height: 40)
                    .background(Capsule().fill(.white))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(20)
        .kryptonCard(cornerRadius: 22, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
    }

    private func errorRetryCard(_ msg: String, action: @escaping () -> Void) -> some View {
        VStack(spacing: 12) {
            Text(msg).font(.subheadline).foregroundStyle(KryptonTheme.textSecondary).multilineTextAlignment(.center)
            Button("Retry", action: action)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(KryptonTheme.inkOnWhite)
                .padding(.horizontal, 20)
                .padding(.vertical, 10)
                .background(Capsule().fill(.white))
        }
        .frame(maxWidth: .infinity)
        .padding(24)
        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard)
    }

    private func loadExploreFeed() async {
        guard store.canUseExplore else { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        let key = store.effectiveTMDBKey
        do {
            async let hero = TMDBService.shared.fetchTrendingHero(fallbackKey: key)
            async let artists = TMDBService.shared.fetchPopularPeople(fallbackKey: key)
            let fetchedHero = try await hero
            heroItems = fetchedHero
            people = (try? await artists) ?? []
            for category in ExploreCategory.allCases {
                if let list = try? await TMDBService.shared.fetchRail(category, fallbackKey: key) {
                    rails[category] = list
                }
            }
        } catch {
            errorMessage = "Could not load Explore feed. Check Gateway or TMDB key."
        }
    }

    private func loadBestOf() async {
        guard store.canUseExplore else { return }
        bestOfItems = (try? await TMDBService.shared.fetchBestOf(bestOfCategory, region: store.tmdbRegion, fallbackKey: store.effectiveTMDBKey)) ?? []
    }
}

struct TitleDetailSheet: View {
    let title: TMDBTitle
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss
    @State private var details: TMDBTitleDetails?
    @State private var onlineSubs: [OnlineSubtitleItem] = []
    @State private var isLoadingSubs: Bool = false

    var body: some View {
        NavigationStack {
            ScrollView(.vertical, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    ZStack(alignment: .bottomLeading) {
                        AsyncImage(url: title.backdropURL) { img in
                            img.resizable().scaledToFill()
                        } placeholder: {
                            Rectangle().fill(KryptonTheme.elevatedSurface)
                        }
                        .frame(height: 225)
                        .frame(maxWidth: .infinity)
                        .clipped()

                        LinearGradient(colors: [.clear, KryptonTheme.sheetBackground], startPoint: .top, endPoint: .bottom)

                        VStack(alignment: .leading, spacing: 4) {
                            Text(title.title)
                                .font(.title2.weight(.bold))
                                .foregroundStyle(.white)
                            let metaParts = [
                                title.isTVShow ? "TV Series" : "Movie",
                                title.yearText,
                                details?.runtimeLabel,
                                "★ \(title.ratingText)",
                            ].compactMap { $0 }
                            Text(metaParts.joined(separator: " • "))
                                .font(.caption.weight(.medium))
                                .foregroundStyle(KryptonTheme.textSilver)
                        }
                        .padding(16)
                    }

                    VStack(alignment: .leading, spacing: 16) {
                        HStack(spacing: 10) {
                            if let imdbID = details?.imdbID, let imdbURL = URL(string: "https://www.imdb.com/title/\(imdbID)/") {
                                Link(destination: imdbURL) {
                                    Label("IMDb", systemImage: "arrow.up.right.square")
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(KryptonTheme.inkOnWhite)
                                        .padding(.horizontal, 14)
                                        .frame(height: 36)
                                        .background(Capsule().fill(imdbGold))
                                }
                            }
                            Button {
                                Task { await searchOnlineSubs() }
                            } label: {
                                Label(isLoadingSubs ? "Searching..." : "Subtitles", systemImage: "captions.bubble")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 14)
                                    .frame(height: 36)
                                    .kryptonCard(cornerRadius: 18, fill: KryptonTheme.cardSurface)
                            }
                            ShareLink(item: "\(title.title) (\(title.yearText)) — ★ \(title.ratingText)") {
                                Label("Share", systemImage: "square.and.arrow.up")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 14)
                                    .frame(height: 36)
                                    .kryptonCard(cornerRadius: 18, fill: KryptonTheme.cardSurface)
                            }
                        }

                        if let genres = details?.genres, !genres.isEmpty {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(genres, id: \.self) { genre in
                                        Text(genre)
                                            .font(.caption.weight(.medium))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 6)
                                            .overlay(Capsule().strokeBorder(Color.white.opacity(0.24), lineWidth: 0.8))
                                    }
                                }
                            }
                        }

                        if !title.overview.isEmpty {
                            Text(title.overview)
                                .font(.subheadline)
                                .foregroundStyle(KryptonTheme.textSilver)
                                .lineSpacing(3)
                        }

                        if !onlineSubs.isEmpty {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("ONLINE SUBTITLES")
                                    .font(.system(size: 10, weight: .bold))
                                    .tracking(1.1)
                                    .foregroundStyle(KryptonTheme.textSection)
                                ForEach(onlineSubs.prefix(6)) { sub in
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(sub.title).font(.caption.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                                            Text("\(sub.source) • \(sub.language.uppercased())").font(.caption2).foregroundStyle(KryptonTheme.textMuted)
                                        }
                                        Spacer()
                                    }
                                    .padding(10)
                                    .kryptonCard(cornerRadius: 12, fill: KryptonTheme.settingsCard)
                                }
                            }
                        }

                        if let cast = details?.cast, !cast.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("FEATURING")
                                    .font(.system(size: 10, weight: .bold))
                                    .tracking(1.1)
                                    .foregroundStyle(KryptonTheme.textSection)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(Array(cast.enumerated()), id: \.element.id) { _, member in
                                            VStack(spacing: 6) {
                                                AsyncImage(url: member.avatarURL) { img in
                                                    img.resizable().scaledToFill()
                                                } placeholder: {
                                                    Circle().fill(KryptonTheme.elevatedSurface)
                                                        .overlay(Text(String(member.name.prefix(2)).uppercased()).font(.caption.weight(.bold)).foregroundStyle(.white))
                                                }
                                                .frame(width: 60, height: 60)
                                                .clipShape(Circle())
                                                .overlay(Circle().strokeBorder(Color.white.opacity(0.22), lineWidth: 1))
                                                Text(member.name)
                                                    .font(.caption2.weight(.semibold))
                                                    .foregroundStyle(.white)
                                                    .lineLimit(2)
                                                    .multilineTextAlignment(.center)
                                                    .frame(width: 72)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 24)
                }
            }
            .background(KryptonTheme.sheetBackground.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }.foregroundStyle(.white)
                }
            }
            .task {
                details = try? await TMDBService.shared.fetchDetails(for: title, fallbackKey: store.effectiveTMDBKey)
            }
        }
    }

    private func searchOnlineSubs() async {
        isLoadingSubs = true
        defer { isLoadingSubs = false }
        onlineSubs = await SubtitleService.shared.search(
            query: title.title,
            language: store.preferredSubtitleLanguage,
            imdbID: details?.imdbID
        )
        if onlineSubs.isEmpty {
            store.showToast("No online subtitles found")
        }
    }
}
