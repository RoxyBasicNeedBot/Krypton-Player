import Foundation

enum ExploreCategory: String, CaseIterable, Identifiable {
    case popularMovies = "Popular Movies"
    case trendingTV = "Your Next Watch"
    case topRatedMovies = "Critically Acclaimed"
    case action = "Action & Adventure"
    case topRatedTV = "Top Rated TV"
    case comedy = "Comedies & Fun"
    case scifi = "Sci-Fi & Supernatural"
    case upcoming = "Worth The Wait"

    var id: String { rawValue }
}

enum BestOfCategory: String, CaseIterable, Identifiable {
    case popularMovies = "Popular Movies"
    case popularSeries = "Popular Series"
    case topRatedMovies = "Top Movies"
    case topRatedSeries = "Top Series"
    case trendingAll = "Trending Now"
    case regionalMovies = "Regional Picks"

    var id: String { rawValue }
}

struct TMDBTitle: Identifiable, Hashable {
    let id: Int
    let title: String
    let overview: String
    let posterPath: String?
    let backdropPath: String?
    let voteAverage: Double
    let releaseDate: String?
    let isTVShow: Bool

    var uniqueKey: String { "\(isTVShow ? "tv" : "movie")_\(id)" }

    var yearText: String {
        guard let releaseDate, releaseDate.count >= 4 else { return "—" }
        return String(releaseDate.prefix(4))
    }

    var ratingText: String {
        voteAverage > 0 ? String(format: "%.1f", voteAverage) : "NR"
    }

    var posterURL: URL? {
        guard let posterPath, !posterPath.isEmpty else { return nil }
        return URL(string: "https://image.tmdb.org/t/p/w342\(posterPath)")
    }

    var backdropURL: URL? {
        guard let backdropPath = backdropPath ?? posterPath, !backdropPath.isEmpty else { return nil }
        return URL(string: "https://image.tmdb.org/t/p/w780\(backdropPath)")
    }
}

struct TMDBPerson: Identifiable, Hashable {
    let id: Int
    let name: String
    let department: String
    let profilePath: String?
    let knownFor: String

    var avatarURL: URL? {
        guard let profilePath, !profilePath.isEmpty else { return nil }
        return URL(string: "https://image.tmdb.org/t/p/w185\(profilePath)")
    }
}

struct TMDBCastMember: Identifiable, Hashable {
    let id: Int
    let name: String
    let character: String
    let profilePath: String?

    var avatarURL: URL? {
        guard let profilePath, !profilePath.isEmpty else { return nil }
        return URL(string: "https://image.tmdb.org/t/p/w185\(profilePath)")
    }
}

struct TMDBTitleDetails {
    let runtimeLabel: String?
    let imdbID: String?
    let genres: [String]
    let cast: [TMDBCastMember]
}

/// TMDB metadata service routing through `KryptonGatewayClient` (`ARCH_API_URL` + `ARCH_CLIENT_KEY`)
/// with automatic direct failover to `api.themoviedb.org/3` using `KryptonConfig.tmdbApiKey`.
actor TMDBService {
    static let shared = TMDBService()
    private let baseURL = "https://api.themoviedb.org/3"

    func isConfigured(fallbackKey: String) -> Bool {
        !KryptonConfig.archApiURL.isEmpty || !resolvedKey(fallbackKey).isEmpty
    }

    func fetchTrendingHero(fallbackKey: String) async throws -> [TMDBTitle] {
        try await fetchList(path: "trending/all/week", query: [:], forceTV: false, fallbackKey: fallbackKey)
    }

    func fetchRail(_ category: ExploreCategory, fallbackKey: String) async throws -> [TMDBTitle] {
        switch category {
        case .popularMovies:
            return try await fetchList(path: "movie/popular", query: [:], forceTV: false, fallbackKey: fallbackKey)
        case .trendingTV:
            return try await fetchList(path: "trending/tv/week", query: [:], forceTV: true, fallbackKey: fallbackKey)
        case .topRatedMovies:
            return try await fetchList(path: "movie/top_rated", query: [:], forceTV: false, fallbackKey: fallbackKey)
        case .action:
            return try await fetchList(path: "discover/movie", query: ["with_genres": "28", "sort_by": "popularity.desc"], forceTV: false, fallbackKey: fallbackKey)
        case .topRatedTV:
            return try await fetchList(path: "tv/top_rated", query: [:], forceTV: true, fallbackKey: fallbackKey)
        case .comedy:
            return try await fetchList(path: "discover/movie", query: ["with_genres": "35", "sort_by": "popularity.desc"], forceTV: false, fallbackKey: fallbackKey)
        case .scifi:
            return try await fetchList(path: "discover/tv", query: ["with_genres": "10765", "sort_by": "popularity.desc"], forceTV: true, fallbackKey: fallbackKey)
        case .upcoming:
            return try await fetchList(path: "movie/upcoming", query: [:], forceTV: false, fallbackKey: fallbackKey)
        }
    }

    func fetchBestOf(_ category: BestOfCategory, region: String, fallbackKey: String) async throws -> [TMDBTitle] {
        switch category {
        case .popularMovies:
            return try await fetchList(path: "movie/popular", query: ["region": region], forceTV: false, fallbackKey: fallbackKey)
        case .popularSeries:
            return try await fetchList(path: "tv/popular", query: [:], forceTV: true, fallbackKey: fallbackKey)
        case .topRatedMovies:
            return try await fetchList(path: "movie/top_rated", query: ["region": region], forceTV: false, fallbackKey: fallbackKey)
        case .topRatedSeries:
            return try await fetchList(path: "tv/top_rated", query: [:], forceTV: true, fallbackKey: fallbackKey)
        case .trendingAll:
            return try await fetchList(path: "trending/all/day", query: [:], forceTV: false, fallbackKey: fallbackKey)
        case .regionalMovies:
            let lang = region.uppercased() == "IN" ? "hi" : "en"
            return try await fetchList(path: "discover/movie", query: ["region": region, "with_original_language": lang, "sort_by": "popularity.desc"], forceTV: false, fallbackKey: fallbackKey)
        }
    }

    func fetchPopularPeople(fallbackKey: String) async throws -> [TMDBPerson] {
        let data = try await requestTMDB(path: "person/popular", query: ["page": "1"], fallbackKey: fallbackKey)
        let decoded = try JSONDecoder().decode(TMDBPersonListDTO.self, from: data)
        var seen = Set<Int>()
        return decoded.results.compactMap { raw in
            guard seen.insert(raw.id).inserted else { return nil }
            let known = (raw.known_for ?? []).compactMap { $0.title ?? $0.name }.prefix(2).joined(separator: ", ")
            return TMDBPerson(
                id: raw.id,
                name: raw.name,
                department: raw.known_for_department ?? "Artist",
                profilePath: raw.profile_path,
                knownFor: known
            )
        }
    }

    func fetchDetails(for title: TMDBTitle, fallbackKey: String) async throws -> TMDBTitleDetails {
        let path = title.isTVShow ? "tv/\(title.id)" : "movie/\(title.id)"
        let data = try await requestTMDB(path: path, query: ["append_to_response": "credits,external_ids"], fallbackKey: fallbackKey)
        let decoded = try JSONDecoder().decode(TMDBDetailResponse.self, from: data)
        let runtimeLabel: String?
        if title.isTVShow, let seasons = decoded.number_of_seasons, seasons > 0 {
            runtimeLabel = "\(seasons) \(seasons == 1 ? "season" : "seasons")"
        } else if let mins = decoded.runtime, mins > 0 {
            runtimeLabel = mins >= 60 ? "\(mins / 60)h \(mins % 60)m" : "\(mins)m"
        } else {
            runtimeLabel = nil
        }
        var seenActors = Set<Int>()
        let uniqueCast = (decoded.credits?.cast ?? [])
            .filter { $0.id != 0 && !$0.name.isEmpty && seenActors.insert($0.id).inserted }
            .prefix(12)
            .map {
                TMDBCastMember(id: $0.id, name: $0.name, character: $0.character ?? "", profilePath: $0.profile_path)
            }
        return TMDBTitleDetails(
            runtimeLabel: runtimeLabel,
            imdbID: decoded.imdb_id ?? decoded.external_ids?.imdb_id,
            genres: (decoded.genres ?? []).map(\.name).prefix(4).map { $0 },
            cast: Array(uniqueCast)
        )
    }

    func searchTitles(query: String, fallbackKey: String) async throws -> [TMDBTitle] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }
        return try await fetchList(path: "search/multi", query: ["query": trimmed, "include_adult": "false"], forceTV: false, fallbackKey: fallbackKey)
    }

    private func fetchList(path: String, query: [String: String], forceTV: Bool, fallbackKey: String) async throws -> [TMDBTitle] {
        var mergedQuery = query
        mergedQuery["language"] = mergedQuery["language"] ?? "en-US"
        mergedQuery["page"] = mergedQuery["page"] ?? "1"
        let data = try await requestTMDB(path: path, query: mergedQuery, fallbackKey: fallbackKey)
        let decoded = try JSONDecoder().decode(TMDBListResponse.self, from: data)
        var seen = Set<String>()
        return decoded.results.compactMap { raw in
            if path == "search/multi", let mt = raw.media_type, mt != "movie" && mt != "tv" {
                return nil
            }
            let isTV = forceTV || raw.media_type == "tv" || (raw.title == nil && raw.name != nil)
            let item = TMDBTitle(
                id: raw.id,
                title: raw.title ?? raw.name ?? "Untitled",
                overview: raw.overview ?? "",
                posterPath: raw.poster_path,
                backdropPath: raw.backdrop_path,
                voteAverage: raw.vote_average ?? 0,
                releaseDate: raw.release_date ?? raw.first_air_date,
                isTVShow: isTV
            )
            return seen.insert(item.uniqueKey).inserted ? item : nil
        }
    }

    private func requestTMDB(path: String, query: [String: String], fallbackKey: String) async throws -> Data {
        let cleanPath = path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        var gwQuery = URLComponents()
        gwQuery.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        let gwPath = "tmdb/\(cleanPath)" + (gwQuery.percentEncodedQuery.map { "?\($0)" } ?? "")

        let key = resolvedKey(fallbackKey)
        var directURL: URL?
        if !key.isEmpty, var comps = URLComponents(string: "\(baseURL)/\(cleanPath)") {
            var qItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
            qItems.append(URLQueryItem(name: "api_key", value: key))
            comps.queryItems = qItems
            directURL = comps.url
        }
        return try await KryptonGatewayClient.shared.getData(gatewayPath: gwPath, directURL: directURL)
    }

    private func resolvedKey(_ fallback: String) -> String {
        let configured = KryptonConfig.tmdbApiKey
        if !configured.isEmpty { return configured }
        return fallback.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

private struct TMDBListResponse: Decodable { let results: [TMDBRawItem] }
private struct TMDBRawItem: Decodable {
    let id: Int
    let media_type: String?
    let title: String?
    let name: String?
    let overview: String?
    let poster_path: String?
    let backdrop_path: String?
    let vote_average: Double?
    let release_date: String?
    let first_air_date: String?
}
private struct TMDBPersonListDTO: Decodable { let results: [TMDBPersonRaw] }
private struct TMDBPersonRaw: Decodable {
    let id: Int
    let name: String
    let known_for_department: String?
    let profile_path: String?
    let known_for: [TMDBKnownFor]?
}
private struct TMDBKnownFor: Decodable {
    let title: String?
    let name: String?
}
private struct TMDBDetailResponse: Decodable {
    let runtime: Int?
    let number_of_seasons: Int?
    let imdb_id: String?
    let external_ids: TMDBExternalIDs?
    let genres: [TMDBGenreDTO]?
    let credits: TMDBCreditsDTO?
}
private struct TMDBExternalIDs: Decodable { let imdb_id: String? }
private struct TMDBGenreDTO: Decodable { let name: String }
private struct TMDBCreditsDTO: Decodable { let cast: [TMDBCastDTO] }
private struct TMDBCastDTO: Decodable {
    let id: Int
    let name: String
    let character: String?
    let profile_path: String?
}
