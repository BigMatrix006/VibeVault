import SwiftUI
import Shared

@main
struct VibeVaultApp: App {
    var body: some Scene {
        WindowGroup {
            VaultHomeView()
        }
    }
}

struct VaultHomeView: View {
    @State private var playlistName: String = "Night Drive"
    @State private var validationMessage: String = ""
    @State private var statsSummary: String = ""

    private let vaultTracks: [Track] = VaultHomeView.sampleVaultTracks()
    private let playlists: [PlaylistSummary] = [
        PlaylistSummary(id: 1, name: "Night Drive", description: "Late highway mixes", coverUrl: nil, trackCount: 2, updatedAt: 1_735_000_000_000),
        PlaylistSummary(id: 2, name: "Focus Vault", description: "Deep work instrumentals", coverUrl: nil, trackCount: 1, updatedAt: 1_735_000_100_000)
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("VibeVault")
                        .font(.largeTitle.weight(.bold))
                    Text("Shared Kotlin Multiplatform vault intelligence running on iOS.")
                        .font(.body)
                        .foregroundStyle(.secondary)

                    statsCard
                    playlistCard
                    trackList
                }
                .padding(20)
            }
            .background(Color.black.ignoresSafeArea())
            .foregroundStyle(.white)
            .navigationBarTitleDisplayMode(.inline)
            .onAppear(perform: refreshStats)
        }
    }

    private var statsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Vault stats")
                .font(.headline)
            Text(statsSummary)
                .font(.body.monospacedDigit())
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(red: 0.10, green: 0.11, blue: 0.14))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var playlistCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Mood Vault name")
                .font(.headline)
            TextField("Vault name", text: $playlistName)
                .textFieldStyle(.roundedBorder)
                .foregroundStyle(.black)
                .onChange(of: playlistName) { _ in
                    validatePlaylistName()
                }
            Text(validationMessage)
                .font(.subheadline)
                .foregroundStyle(validationMessage.hasPrefix("Ready") ? Color.green : Color.orange)
            Button("Validate playlist name") {
                validatePlaylistName()
            }
            .buttonStyle(.borderedProminent)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(red: 0.10, green: 0.11, blue: 0.14))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .onAppear(perform: validatePlaylistName)
    }

    private var trackList: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Vault tracks")
                .font(.headline)
            ForEach(Array(vaultTracks.enumerated()), id: \.offset) { _, track in
                VStack(alignment: .leading, spacing: 4) {
                    Text(track.title)
                        .font(.body.weight(.semibold))
                    Text("\(track.artist) • \(track.genre ?? "Unknown genre")")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    private func refreshStats() {
        let stats = VaultStatsCalculator.shared.compute(
            vaultTracks: vaultTracks,
            playlists: playlists,
            topArtistLimit: 5,
            topGenreLimit: 5
        )
        let topArtist = stats.topArtists.first?.artist ?? "None"
        let topGenre = stats.topGenres.first?.genre ?? "None"
        statsSummary = """
        Vibes: \(stats.totalVibes)
        Liked: \(stats.likedVibes)
        Playlists: \(stats.playlistCount)
        Plays: \(stats.totalPlays)
        Top artist: \(topArtist)
        Top genre: \(topGenre)
        """
    }

    private func validatePlaylistName() {
        let result = PlaylistQueueCoordinator.shared.validatePlaylistName(rawName: playlistName)
        if let valid = result as? PlaylistQueueCoordinator.ValidationResultValid {
            validationMessage = "Ready to save “\(valid.sanitizedName)”"
        } else if let invalid = result as? PlaylistQueueCoordinator.ValidationResultInvalid {
            validationMessage = invalid.reason
        } else {
            validationMessage = "Unable to validate this vault name"
        }
    }

    private static func sampleVaultTracks() -> [Track] {
        [
            makeTrack(id: "dQw4w9WgXcQ", title: "Never Gonna Give You Up", artist: "Rick Astley", genre: "Pop", liked: true, plays: 12),
            makeTrack(id: "kJQP7kiw5Fk", title: "Despacito", artist: "Luis Fonsi", genre: "Pop", liked: true, plays: 8),
            makeTrack(id: "fJ9rUzIMcZQ", title: "Bohemian Rhapsody", artist: "Queen", genre: "Rock", liked: false, plays: 5),
            makeTrack(id: "9bZkp7q19f0", title: "Gangnam Style", artist: "PSY", genre: "Pop", liked: true, plays: 3)
        ]
    }

    private static func makeTrack(
        id: String,
        title: String,
        artist: String,
        genre: String,
        liked: Bool,
        plays: Int32
    ) -> Track {
        Track(
            id: Track.companion.canonicalId(externalId: id),
            source: TrackSource.youtube,
            externalId: id,
            title: title,
            artist: artist,
            album: nil,
            durationMs: 213_000,
            artworkUrl: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg",
            hasVideo: true,
            dominantColorArgb: nil,
            isLiked: liked,
            playCount: plays,
            lastPlayedAt: KotlinLong(value: 1_735_000_000_000),
            genre: genre
        )
    }
}
