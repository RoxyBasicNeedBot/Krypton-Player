import SwiftUI

private enum SearchFilter: String, CaseIterable, Identifiable {
    case all = "All"
    case local = "Local"
    case streams = "Streams"
    case tmdb = "TMDB"

    var id: String { rawValue }
}

struct SearchView: View {
    @EnvironmentObject private var store: KryptonStore
    @State private var query: String = ""
    @State private var filter: SearchFilter = .all
    @State private var remoteResults: [TMDBTitle] = []
    @State private var trendingSeed: [TMDBTitle] = []
    @State private var isSearchingRemote: Bool = false
    @State private var selectedTitle: TMDBTitle?

    private var filteredLocal: [MediaItem] {
        guard filter == .all || filter == .local else { return [] }
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return store.localLibrary }
        return store.localLibrary.filter { $0.title.localizedCaseInsensitiveContains(q) }
    }

    private var filteredStreams: [StreamHistoryEntry] {
        guard filter == .all || filter == .streams else { return [] }
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return store.streamHistory }
        return store.streamHistory.filter {
            $0.title.localizedCaseInsensitiveContains(q) ||
                $0.urlString.localizedCaseInsensitiveContains(q)
        }
    }

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 16) {
                Text("Search")
                    .font(.largeTitle.weight(.bold))
                    .foregroundStyle(.white)

                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(KryptonTheme.textMuted)
                    TextField("Search videos, streams, or TMDB", text: $query)
                        .foregroundStyle(.white)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.search)
                        .onSubmit {
                            Task { await performRemoteSearch() }
                        }
                    if !query.isEmpty {
                        Button {
                            query = ""
                            remoteResults = []
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(KryptonTheme.textMuted)
                        }
                    }
                }
                .padding(.horizontal, 14)
                .frame(height: 46)
                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.cardSurface)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(SearchFilter.allCases) { tab in
                            let active = (filter == tab)
                            Button {
                                withAnimation(.spring(response: 0.25, dampingFraction: 0.85)) {
                                    filter = tab
                                }
                            } label: {
                                Text(tab.rawValue)
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(active ? KryptonTheme.inkOnWhite : .white)
                                    .padding(.horizontal, 14)
                                    .frame(height: 32)
                                    .background(Capsule().fill(active ? Color.white : KryptonTheme.cardSurface))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if !filteredLocal.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Local Library")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(KryptonTheme.textSection)
                        ForEach(filteredLocal) { item in
                            Button {
                                store.play(item: item)
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: "film")
                                        .foregroundStyle(.white)
                                    Text(item.title)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    Spacer()
                                    Text(item.hostLabel)
                                        .font(.caption)
                                        .foregroundStyle(KryptonTheme.textMuted)
                                }
                                .padding(14)
                                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if !filteredStreams.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Recent Streams")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(KryptonTheme.textSection)
                        ForEach(filteredStreams) { entry in
                            Button {
                                store.playStreamURL(entry.urlString, customTitle: entry.title, headers: entry.headers)
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: "link")
                                        .foregroundStyle(.white)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(entry.title)
                                            .font(.subheadline.weight(.medium))
                                            .foregroundStyle(.white)
                                            .lineLimit(1)
                                        Text(entry.hostLabel)
                                            .font(.caption)
                                            .foregroundStyle(KryptonTheme.textMuted)
                                    }
                                    Spacer()
                                }
                                .padding(14)
                                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if filter == .all || filter == .tmdb {
                    let displayRemote = remoteResults.isEmpty && query.isEmpty ? trendingSeed : remoteResults
                    if isSearchingRemote {
                        ProgressView()
                            .tint(.white)
                            .frame(maxWidth: .infinity)
                            .padding()
                    } else if !displayRemote.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(remoteResults.isEmpty && query.isEmpty ? "Trending on TMDB" : "TMDB Results")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(KryptonTheme.textSection)
                            ForEach(displayRemote, id: \.uniqueKey) { title in
                                Button {
                                    selectedTitle = title
                                } label: {
                                    HStack(spacing: 12) {
                                        AsyncImage(url: title.posterURL) { img in
                                            img.resizable().scaledToFill()
                                        } placeholder: {
                                            Rectangle().fill(KryptonTheme.elevatedSurface)
                                        }
                                        .frame(width: 44, height: 64)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                                        VStack(alignment: .leading, spacing: 3) {
                                            Text(title.title)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(.white)
                                                .lineLimit(1)
                                            Text("\(title.isTVShow ? "TV Series" : "Movie") • \(title.yearText) • ★ \(title.ratingText)")
                                                .font(.caption)
                                                .foregroundStyle(KryptonTheme.textSecondary)
                                        }
                                        Spacer()
                                    }
                                    .padding(10)
                                    .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                if filteredLocal.isEmpty && filteredStreams.isEmpty && remoteResults.isEmpty && !isSearchingRemote {
                    Text(query.isEmpty ? "Import a video or search any movie, show, or stream." : "No matching videos or streams.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 28)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 118)
        }
        .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
        .task(id: store.configRevision) {
            guard store.canUseExplore, trendingSeed.isEmpty else { return }
            trendingSeed = (try? await TMDBService.shared.fetchTrendingHero(fallbackKey: store.effectiveTMDBKey))?.prefix(10).map { $0 } ?? []
        }
        .sheet(item: $selectedTitle) { title in
            TitleDetailSheet(title: title)
        }
    }

    private func performRemoteSearch() async {
        guard store.canUseExplore else {
            store.showToast("Configure Gateway or TMDB key in Settings")
            return
        }
        isSearchingRemote = true
        defer { isSearchingRemote = false }
        if let results = try? await TMDBService.shared.searchTitles(query: query, fallbackKey: store.effectiveTMDBKey) {
            remoteResults = results
        }
    }
}
