import SwiftUI

struct ExploreView: View {
    @EnvironmentObject private var store: KryptonStore
    @State private var selectedCategory: ExploreCategory = .trending
    @State private var items: [TMDBTitle] = []
    @State private var isLoading: Bool = false
    @State private var errorMessage: String?
    @State private var selectedTitle: TMDBTitle?

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 20) {
                headerRow
                categoryPills

                if store.tmdbApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    apiKeyPromptCard
                } else if isLoading {
                    ProgressView()
                        .tint(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 60)
                } else if let errorMessage {
                    VStack(spacing: 12) {
                        Text(errorMessage)
                            .font(.subheadline)
                            .foregroundStyle(KryptonTheme.textSecondary)
                            .multilineTextAlignment(.center)
                        Button("Retry") {
                            Task { await loadCategory() }
                        }
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(KryptonTheme.inkOnWhite)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 10)
                        .background(Capsule().fill(.white))
                    }
                    .frame(maxWidth: .infinity)
                    .padding(24)
                    .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard)
                } else if let hero = items.first {
                    heroSpotlight(hero)
                    rankedListSection(Array(items.dropFirst()))
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 112)
        }
        .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
        .task(id: "\(selectedCategory.rawValue)_\(store.tmdbApiKey)") {
            await loadCategory()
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
                Text("Trending movies, shows & cast")
                    .font(.caption)
                    .foregroundStyle(KryptonTheme.textSecondary)
            }
            Spacer()
            Button {
                Task { await loadCategory() }
            } label: {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 38, height: 38)
                    .kryptonCard(cornerRadius: 19, fill: KryptonTheme.cardSurface)
            }
        }
    }

    private var categoryPills: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(ExploreCategory.allCases) { category in
                    let isSelected = (category == selectedCategory)
                    Button {
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                            selectedCategory = category
                        }
                    } label: {
                        Text(category.rawValue)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(isSelected ? KryptonTheme.inkOnWhite : .white)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(
                                Capsule().fill(isSelected ? Color.white : KryptonTheme.cardSurface)
                            )
                            .overlay(
                                Capsule()
                                    .strokeBorder(isSelected ? .clear : KryptonTheme.hairlineBorder, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var apiKeyPromptCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image(systemName: "sparkles.tv")
                .font(.system(size: 26, weight: .medium))
                .foregroundStyle(.white)
            Text("Connect TMDB for Explore")
                .font(.headline)
                .foregroundStyle(.white)
            Text("Krypton keeps zero hardcoded API keys in source. Add your own free TMDB v3 API key in Settings → General to browse trending movies, TV shows, and cast.")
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

    private func heroSpotlight(_ title: TMDBTitle) -> some View {
        Button {
            selectedTitle = title
        } label: {
            ZStack(alignment: .bottomLeading) {
                AsyncImage(url: title.backdropURL) { image in
                    image.resizable().scaledToFill()
                } placeholder: {
                    Rectangle().fill(KryptonTheme.elevatedSurface)
                }
                .frame(height: 220)
                .frame(maxWidth: .infinity)
                .clipped()

                LinearGradient(
                    colors: [.clear, .black.opacity(0.92)],
                    startPoint: .top,
                    endPoint: .bottom
                )

                VStack(alignment: .leading, spacing: 6) {
                    Text("#1 \(selectedCategory.rawValue.uppercased())")
                        .font(.system(size: 10, weight: .bold))
                        .tracking(1.1)
                        .foregroundStyle(KryptonTheme.textSection)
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
            .overlay(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .strokeBorder(KryptonTheme.hairlineBorder, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    private func rankedListSection(_ rest: [TMDBTitle]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Best Of \(selectedCategory.rawValue)")
                .font(.headline)
                .foregroundStyle(.white)

            ForEach(Array(rest.enumerated()), id: \.element.uniqueKey) { index, title in
                Button {
                    selectedTitle = title
                } label: {
                    HStack(spacing: 12) {
                        Text("\(index + 2)")
                            .font(.headline.monospacedDigit().weight(.bold))
                            .foregroundStyle(KryptonTheme.textMuted)
                            .frame(width: 24)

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
                                .foregroundStyle(KryptonTheme.textSecondary)
                            Text(title.overview)
                                .font(.caption2)
                                .foregroundStyle(KryptonTheme.textMuted)
                                .lineLimit(2)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(12)
                    .kryptonCard(cornerRadius: 18, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func loadCategory() async {
        let key = store.tmdbApiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else {
            items = []
            errorMessage = nil
            return
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            items = try await TMDBService.shared.fetchCategory(selectedCategory, apiKey: key)
        } catch {
            errorMessage = "Could not load \(selectedCategory.rawValue) from TMDB."
        }
    }
}

struct TitleDetailSheet: View {
    let title: TMDBTitle
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss
    @State private var details: TMDBTitleDetails?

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
                        .frame(height: 220)
                        .frame(maxWidth: .infinity)
                        .clipped()

                        LinearGradient(
                            colors: [.clear, KryptonTheme.sheetBackground],
                            startPoint: .top,
                            endPoint: .bottom
                        )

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
                        if let genres = details?.genres, !genres.isEmpty {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(genres, id: \.self) { genre in
                                        Text(genre)
                                            .font(.caption.weight(.medium))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 12)
                                            .padding(.vertical, 6)
                                            .overlay(
                                                Capsule()
                                                    .strokeBorder(Color.white.opacity(0.24), lineWidth: 0.8)
                                            )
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

                        if let cast = details?.cast, !cast.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("FEATURING")
                                    .font(.system(size: 10, weight: .bold))
                                    .tracking(1.1)
                                    .foregroundStyle(KryptonTheme.textSection)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(cast) { member in
                                            VStack(spacing: 6) {
                                                AsyncImage(url: member.avatarURL) { img in
                                                    img.resizable().scaledToFill()
                                                } placeholder: {
                                                    Circle()
                                                        .fill(KryptonTheme.elevatedSurface)
                                                        .overlay(
                                                            Text(String(member.name.prefix(2)).uppercased())
                                                                .font(.caption.weight(.bold))
                                                                .foregroundStyle(.white)
                                                        )
                                                }
                                                .frame(width: 60, height: 60)
                                                .clipShape(Circle())
                                                .overlay(
                                                    Circle().strokeBorder(Color.white.opacity(0.22), lineWidth: 1)
                                                )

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
                    Button("Done") { dismiss() }
                        .foregroundStyle(.white)
                }
            }
            .task {
                details = try? await TMDBService.shared.fetchDetails(for: title, apiKey: store.tmdbApiKey)
            }
        }
    }
}
