import Shared
import SwiftUI

struct LibraryView: View {
    @ObservedObject var session: SessionStore
    @State private var newVaultName: String = ""
    @State private var selectedPlaylist: PlaylistSummary?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    stats
                    createVault
                    likedSection
                    playlistSection
                }
                .padding(20)
                .padding(.bottom, 120)
            }
            .background(VibeTheme.backgroundGradient.ignoresSafeArea())
            .navigationTitle("Your Vault")
            .toolbarBackground(VibeTheme.obsidian, for: .navigationBar)
            .toolbarColorScheme(.dark, for: .navigationBar)
            .sheet(item: Binding(
                get: { selectedPlaylist.map(PlaylistSheetItem.init) },
                set: { selectedPlaylist = $0?.summary }
            )) { item in
                PlaylistDetailView(session: session, playlist: item.summary)
            }
        }
    }

    private var stats: some View {
        let liked = session.snapshot.likedTracks.count
        let playlists = session.snapshot.playlists.count
        return HStack(spacing: 12) {
            statCard("Saved", value: "\(liked)")
            statCard("Mood Vaults", value: "\(playlists)")
            statCard("Recent", value: "\(session.snapshot.discovery.recentlyPlayed.count)")
        }
    }

    private func statCard(_ title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(value)
                .font(.title2.weight(.bold))
                .foregroundStyle(VibeTheme.textPrimary)
            Text(title)
                .font(.caption)
                .foregroundStyle(VibeTheme.textSecondary)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .vibeCard()
    }

    private var createVault: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Create Mood Vault")
                .font(.headline)
                .foregroundStyle(VibeTheme.textPrimary)
            HStack {
                TextField("Vault name", text: $newVaultName)
                    .foregroundStyle(VibeTheme.textPrimary)
                Button("Save") {
                    if let error = session.store.createPlaylist(rawName: newVaultName) {
                        session.libraryMessage = error
                    } else {
                        session.libraryMessage = "Saved \(newVaultName.trimmingCharacters(in: .whitespacesAndNewlines))"
                        newVaultName = ""
                    }
                    session.refresh()
                }
                .foregroundStyle(VibeTheme.emerald)
            }
            .padding(12)
            .background(VibeTheme.surfaceElevated)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            if let message = session.libraryMessage {
                Text(message)
                    .font(.caption)
                    .foregroundStyle(VibeTheme.textSecondary)
            }
        }
    }

    private var likedSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Liked vibes")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(VibeTheme.textPrimary)
                Spacer()
                if let first = session.snapshot.likedTracks.first {
                    Button("Play all") {
                        session.play(first, queue: Array(session.snapshot.likedTracks))
                    }
                    .foregroundStyle(VibeTheme.emerald)
                }
            }
            if session.snapshot.likedTracks.isEmpty {
                Text("Tap the heart on any official video to save it here.")
                    .font(.footnote)
                    .foregroundStyle(VibeTheme.textMuted)
            } else {
                ForEach(Array(session.snapshot.likedTracks), id: \.id) { track in
                    TrackRowView(
                        track: track,
                        isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                        isLiked: true,
                        onPlay: { session.play(track, queue: Array(session.snapshot.likedTracks)) },
                        onLike: { session.toggleLike(track) }
                    )
                }
            }
        }
    }

    private var playlistSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Mood Vaults")
                .font(.title3.weight(.semibold))
                .foregroundStyle(VibeTheme.textPrimary)
            if session.snapshot.playlists.isEmpty {
                Text("Create a vault, then add tracks from Search or Home.")
                    .font(.footnote)
                    .foregroundStyle(VibeTheme.textMuted)
            } else {
                ForEach(Array(session.snapshot.playlists), id: \.id) { playlist in
                    Button {
                        selectedPlaylist = playlist
                    } label: {
                        HStack {
                            ArtworkView(urlString: playlist.coverUrl)
                                .frame(width: 52, height: 52)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(playlist.name)
                                    .font(.headline)
                                    .foregroundStyle(VibeTheme.textPrimary)
                                Text("\(playlist.trackCount) tracks")
                                    .font(.caption)
                                    .foregroundStyle(VibeTheme.textSecondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .foregroundStyle(VibeTheme.textMuted)
                        }
                        .padding(12)
                        .vibeCard()
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

private struct PlaylistSheetItem: Identifiable {
    let summary: PlaylistSummary
    var id: Int64 { summary.id }
}

struct PlaylistDetailView: View {
    @ObservedObject var session: SessionStore
    let playlist: PlaylistSummary
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            let tracks = Array(session.store.playlistTracks(playlistId: playlist.id))
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if tracks.isEmpty {
                        Text("This vault is empty. Like a track, then add it from Home or Search.")
                            .foregroundStyle(VibeTheme.textMuted)
                    }
                    ForEach(tracks, id: \.id) { track in
                        TrackRowView(
                            track: track,
                            isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                            isLiked: session.store.isLiked(trackId: track.id),
                            onPlay: { session.play(track, queue: tracks) },
                            onLike: { session.toggleLike(track) }
                        )
                    }
                    addLiked
                }
                .padding(20)
            }
            .background(VibeTheme.obsidian.ignoresSafeArea())
            .navigationTitle(playlist.name)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Close") { dismiss() }
                        .foregroundStyle(VibeTheme.violet)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Play") { session.store.playPlaylist(playlistId: playlist.id); session.refresh() }
                        .foregroundStyle(VibeTheme.emerald)
                        .disabled(tracks.isEmpty)
                }
                ToolbarItem(placement: .bottomBar) {
                    Button("Delete vault", role: .destructive) {
                        session.store.deletePlaylist(id: playlist.id)
                        session.refresh()
                        dismiss()
                    }
                }
            }
        }
    }

    private var addLiked: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Add from liked vibes")
                .font(.headline)
                .foregroundStyle(VibeTheme.textPrimary)
            ForEach(Array(session.snapshot.likedTracks), id: \.id) { track in
                Button {
                    _ = session.store.addTrackToPlaylist(playlistId: playlist.id, track: track)
                    session.refresh()
                } label: {
                    HStack {
                        Text(track.title)
                            .foregroundStyle(VibeTheme.textPrimary)
                        Spacer()
                        Image(systemName: "plus.circle.fill")
                            .foregroundStyle(VibeTheme.violet)
                    }
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.top, 12)
    }
}
