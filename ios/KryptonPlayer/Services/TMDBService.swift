import Foundation

enum ExploreCategory: String, CaseIterable, Identifiable {
    case trending = "Trending"
    case movies = "Movies"
    case tvShows = "TV Shows"
    case topRated = "Top Rated"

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
    let genres: [String]
    let cast: [TMDBCastMember]
}

actor TMDBService {
    static let shared = TMDBService()
    private let baseURL = "https://api.themoviedb.org/3"

    func fetchCategory(_ category: ExploreCategory, apiKey: String) async throws -> [TMDBTitle] {
        let trimmed = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }

        let path: String
        let forceTV: Bool
        switch category {
        case .trending:
            path = "/trending/all/week"
            forceTV = false
        case .movies:
            path = "/movie/popular"
            forceTV = false
        case .tvShows:
            path = "/tv/popular"
            forceTV = true
        case .topRated:
            path = "/movie/top_rated"
            forceTV = false
        }

        var components = URLComponents(string: baseURL + path)!
        components.queryItems = [
            URLQueryItem(name: "api_key", value: trimmed),
            URLQueryItem(name: "language", value: "en-US"),
            URLQueryItem(name: "page", value: "1"),
        ]
        guard let url = components.url else { return [] }

        let (data, response) = try await URLSession.shared.data(from: url)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        let decoded = try JSONDecoder().decode(TMDBListResponse.self, from: data)
        var seen = Set<String>()
        return decoded.results.compactMap { raw in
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

    func fetchDetails(for title: TMDBTitle, apiKey: String) async throws -> TMDBTitleDetails {
        let trimmed = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            return TMDBTitleDetails(runtimeLabel: nil, genres: [], cast: [])
        }
        let path = title.isTVShow ? "/tv/\(title.id)" : "/movie/\(title.id)"
        var components = URLComponents(string: baseURL + path)!
        components.queryItems = [
            URLQueryItem(name: "api_key", value: trimmed),
            URLQueryItem(name: "append_to_response", value: "credits"),
        ]
        guard let url = components.url else {
            return TMDBTitleDetails(runtimeLabel: nil, genres: [], cast: [])
        }
        let (data, response) = try await URLSession.shared.data(from: url)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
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
            .prefix(10)
            .map {
                TMDBCastMember(
                    id: $0.id,
                    name: $0.name,
                    character: $0.character ?? "",
                    profilePath: $0.profile_path
                )
            }
        return TMDBTitleDetails(
            runtimeLabel: runtimeLabel,
            genres: (decoded.genres ?? []).map(\.name).prefix(4).map { $0 },
            cast: Array(uniqueCast)
        )
    }

    func searchTitles(query: String, apiKey: String) async throws -> [TMDBTitle] {
        let trimmedKey = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedKey.isEmpty, !trimmedQuery.isEmpty else { return [] }

        var components = URLComponents(string: baseURL + "/search/multi")!
        components.queryItems = [
            URLQueryItem(name: "api_key", value: trimmedKey),
            URLQueryItem(name: "query", value: trimmedQuery),
            URLQueryItem(name: "include_adult", value: "false"),
        ]
        guard let url = components.url else { return [] }
        let (data, response) = try await URLSession.shared.data(from: url)
        guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        let decoded = try JSONDecoder().decode(TMDBListResponse.self, from: data)
        var seen = Set<String>()
        return decoded.results.compactMap { raw in
            guard raw.media_type == "movie" || raw.media_type == "tv" else { return nil }
            let isTV = raw.media_type == "tv"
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
}

private struct TMDBListResponse: Decodable {
    let results: [TMDBRawItem]
}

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

private struct TMDBDetailResponse: Decodable {
    let runtime: Int?
    let number_of_seasons: Int?
    let genres: [TMDBGenreDTO]?
    let credits: TMDBCreditsDTO?
}

private struct TMDBGenreDTO: Decodable {
    let name: String
}

private struct TMDBCreditsDTO: Decodable {
    let cast: [TMDBCastDTO]
}

private struct TMDBCastDTO: Decodable {
    let id: Int
    let name: String
    let character: String?
    let profile_path: String?
}
