import Combine
import Foundation
import Shared

@MainActor
final class SessionStore: ObservableObject {
    let store: VibeVaultStore
    @Published private(set) var snapshot: VibeVaultSnapshot
    @Published var libraryMessage: String?
    @Published var trackForPlaylist: Track?
    @Published var eqConfig = AudioEnhanceConfig()

    private let defaultsKey = "vibevault.ios.library.json"
    private let eqKey = "vibevault.ios.eq.json"
    private let youtube = YouTubeClient()

    init(store: VibeVaultStore = VibeVaultStore()) {
        self.store = store
        self.snapshot = store.snapshot()
        if let saved = UserDefaults.standard.string(forKey: defaultsKey) {
            store.importLibraryJson(raw: saved)
            self.snapshot = store.snapshot()
        }
        loadEq()
    }

    func persistEq() {
        let payload: [String: Any] = [
            "enabled": eqConfig.enabled,
            "preset": eqConfig.preset.rawValue,
            "bands": eqConfig.bandLevelsDb,
            "bass": eqConfig.bassBoostStrength,
            "loudness": eqConfig.loudnessGainDb
        ]
        UserDefaults.standard.set(payload, forKey: eqKey)
    }

    private func loadEq() {
        guard let payload = UserDefaults.standard.dictionary(forKey: eqKey) else { return }
        var config = AudioEnhanceConfig()
        config.enabled = payload["enabled"] as? Bool ?? false
        if let raw = payload["preset"] as? String, let preset = AudioEnhancePreset(rawValue: raw) {
            config.preset = preset
        }
        if let bands = payload["bands"] as? [Double] {
            config.bandLevelsDb = bands
        }
        config.bassBoostStrength = payload["bass"] as? Double ?? 0.25
        config.loudnessGainDb = payload["loudness"] as? Double ?? 0
        config.clamp()
        eqConfig = config
    }

    func refresh() {
        snapshot = store.snapshot()
        persist()
    }

    func persist() {
        UserDefaults.standard.set(store.exportLibraryJson(), forKey: defaultsKey)
    }

    func selectTab(_ index: Int) {
        store.selectTab(index: Int32(index))
        refresh()
    }

    func play(_ track: Track, queue: [Track]) {
        store.play(track: track, contextQueue: queue)
        refresh()
        Task { await youtube.hydrateDuration(for: track, session: self) }
    }

    func toggleLike(_ track: Track) {
        store.toggleLike(track: track)
        refresh()
    }

    func loadHome() async {
        store.setDiscoveryLoading(loading: true, error: nil)
        refresh()
        do {
            let trending = try await youtube.trending()
            if trending.isEmpty {
                store.setFeatured(tracks: FeaturedCatalog.shared.tracks)
            } else {
                store.applyTrending(tracks: trending)
            }
        } catch {
            store.setFeatured(tracks: FeaturedCatalog.shared.tracks)
            store.setDiscoveryLoading(loading: false, error: error.localizedDescription)
        }
        refresh()
    }

    func runSearch() async {
        let query = snapshot.search.query.trimmingCharacters(in: .whitespacesAndNewlines)
        store.setSearchQuery(query: query)
        guard !query.isEmpty else {
            store.applySearchResults(results: [], error: nil)
            refresh()
            return
        }

        if let videoId = YoutubeLinkParser.shared.videoId(raw: query) {
            store.setSearchLoading(loading: true)
            refresh()
            do {
                let track = try await youtube.resolve(videoId: videoId)
                store.applySearchResults(results: [track], error: nil)
            } catch {
                store.applySearchResults(results: store.searchLocal(query: query), error: error.localizedDescription)
            }
            refresh()
            return
        }

        store.setSearchLoading(loading: true)
        refresh()
        do {
            let remote = try await youtube.search(query: query)
            let local = store.searchLocal(query: query)
            let merged = uniqueTracks(remote + local)
            store.applySearchResults(results: merged, error: merged.isEmpty ? "No YouTube music videos matched that search." : nil)
        } catch {
            let local = store.searchLocal(query: query)
            store.applySearchResults(
                results: local,
                error: local.isEmpty ? error.localizedDescription : nil
            )
        }
        refresh()
    }

    private func uniqueTracks(_ tracks: [Track]) -> [Track] {
        var seen = Set<String>()
        return tracks.filter { seen.insert($0.id).inserted }
    }
}

enum YouTubeClientError: LocalizedError {
    case invalidResponse
    case missingVideo

    var errorDescription: String? {
        switch self {
        case .invalidResponse:
            return "YouTube returned an unexpected response."
        case .missingVideo:
            return "That YouTube video could not be resolved."
        }
    }
}

struct YouTubeClient {
    private let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 20
        return URLSession(configuration: config)
    }()

    private var apiKey: String {
        (Bundle.main.object(forInfoDictionaryKey: "YOUTUBE_API_KEY") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    func trending() async throws -> [Track] {
        guard !apiKey.isEmpty else { return [] }
        var components = URLComponents(string: "https://www.googleapis.com/youtube/v3/videos")!
        components.queryItems = [
            URLQueryItem(name: "part", value: "snippet,contentDetails,status"),
            URLQueryItem(name: "chart", value: "mostPopular"),
            URLQueryItem(name: "videoCategoryId", value: "10"),
            URLQueryItem(name: "regionCode", value: "US"),
            URLQueryItem(name: "maxResults", value: "20"),
            URLQueryItem(name: "key", value: apiKey)
        ]
        let body = try await get(components.url!)
        return YoutubeApiParser.shared.parseTrending(body: body)
    }

    func search(query: String) async throws -> [Track] {
        guard !apiKey.isEmpty else {
            return FeaturedCatalog.shared.search(query: query)
        }
        var components = URLComponents(string: "https://www.googleapis.com/youtube/v3/search")!
        components.queryItems = [
            URLQueryItem(name: "part", value: "snippet"),
            URLQueryItem(name: "type", value: "video"),
            URLQueryItem(name: "videoCategoryId", value: "10"),
            URLQueryItem(name: "videoEmbeddable", value: "true"),
            URLQueryItem(name: "maxResults", value: "20"),
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "key", value: apiKey)
        ]
        let body = try await get(components.url!)
        let tracks = YoutubeApiParser.shared.parseSearch(body: body)
        return try await hydrate(tracks)
    }

    func resolve(videoId: String) async throws -> Track {
        if !apiKey.isEmpty {
            var components = URLComponents(string: "https://www.googleapis.com/youtube/v3/videos")!
            components.queryItems = [
                URLQueryItem(name: "part", value: "snippet,contentDetails,status"),
                URLQueryItem(name: "id", value: videoId),
                URLQueryItem(name: "key", value: apiKey)
            ]
            let body = try await get(components.url!)
            if let track = YoutubeApiParser.shared.parseVideoDetails(body: body)[videoId] {
                return track
            }
        }
        guard let oembed = YoutubeLinkParser.shared.oEmbedUrl(videoId: videoId),
              let url = URL(string: oembed) else {
            throw YouTubeClientError.missingVideo
        }
        let body = try await get(url)
        guard let track = YoutubeApiParser.shared.parseOEmbed(body: body, videoId: videoId) else {
            throw YouTubeClientError.missingVideo
        }
        return track
    }

    func hydrateDuration(for track: Track, session: SessionStore) async {
        guard track.durationMs == 0, let resolved = try? await resolve(videoId: track.externalId) else { return }
        await MainActor.run {
            session.store.setProgress(positionMs: session.snapshot.playback.positionMs, durationMs: resolved.durationMs)
            session.refresh()
        }
    }

    private func hydrate(_ tracks: [Track]) async throws -> [Track] {
        let ids = tracks.map(\.externalId)
        guard !ids.isEmpty, !apiKey.isEmpty else { return tracks }
        var components = URLComponents(string: "https://www.googleapis.com/youtube/v3/videos")!
        components.queryItems = [
            URLQueryItem(name: "part", value: "snippet,contentDetails,status"),
            URLQueryItem(name: "id", value: ids.joined(separator: ",")),
            URLQueryItem(name: "key", value: apiKey)
        ]
        let body = try await get(components.url!)
        let details = YoutubeApiParser.shared.parseVideoDetails(body: body)
        return YoutubeApiParser.shared.applyDurations(tracks: tracks, details: details)
    }

    private func get(_ url: URL) async throws -> String {
        let (data, response) = try await session.data(from: url)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw YouTubeClientError.invalidResponse
        }
        guard let body = String(data: data, encoding: .utf8) else {
            throw YouTubeClientError.invalidResponse
        }
        return body
    }
}
