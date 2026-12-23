import Shared
import SwiftUI

private enum VaultTab: String, CaseIterable {
    case moodVaults = "Mood Vaults"
    case vaulted = "Vaulted"
    case history = "History"
}

struct LibraryView: View {
    @ObservedObject var session: SessionStore
    @State private var activeTab: VaultTab = .moodVaults
    @State private var showCreateDialog = false
    @State private var newPlaylistName = ""
    @State private var selectedPlaylist: PlaylistSummary?
    @State private var vaultFilterQuery = ""

    var body: some View {
        Group {
            if let selectedPlaylist {
                playlistDetail(selectedPlaylist)
            } else {
                vaultHome
            }
        }
        .background(VibeTheme.screenGradient(emeraldAlpha: 0.14).ignoresSafeArea())
        .alert("New Mood Vault", isPresented: $showCreateDialog) {
            TextField("Midnight Drive, Focus Vault...", text: $newPlaylistName)
            Button("Create") {
                if let error = session.store.createPlaylist(rawName: newPlaylistName) {
                    session.libraryMessage = error
                } else {
                    session.libraryMessage = nil
                    newPlaylistName = ""
                    session.refresh()
                }
            }
            Button("Cancel", role: .cancel) { newPlaylistName = "" }
        }
    }

    private var vaultHome: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Your Vault")
                        .font(VibeType.headlineLarge)
                        .foregroundStyle(VibeTheme.platinumText)
                    Text("Every song & video you treasure, kept safe")
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.textSecondary)
                }
                Spacer()
                Button { showCreateDialog = true } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(VibeTheme.emeraldGlow)
                        .padding(10)
                        .background(VibeTheme.smokedGlass)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(VibeTheme.emerald.opacity(0.5), lineWidth: 0.75))
                }
                .accessibilityLabel("New Mood Vault")
            }
            .padding(.horizontal, 16)
            .padding(.top, 16)

            HStack(spacing: 8) {
                statPill(count: session.snapshot.playlists.count, tab: .moodVaults)
                statPill(count: session.snapshot.likedTracks.count, tab: .vaulted)
                statPill(count: session.snapshot.discovery.recentlyPlayed.count, tab: .history)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            if let message = session.libraryMessage {
                Text(message)
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.crimson)
                    .padding(.horizontal, 16)
            }

            ScrollView {
                switch activeTab {
                case .moodVaults: moodVaults
                case .vaulted: vaultedVibes
                case .history: history
                }
            }
        }
    }

    private func statPill(count: Int, tab: VaultTab) -> some View {
        Button { activeTab = tab } label: {
            VStack(spacing: 2) {
                Text("\(count)")
                    .font(VibeType.titleMedium)
                    .foregroundStyle(activeTab == tab ? VibeTheme.emeraldGlow : VibeTheme.platinumBright)
                Text(tab.rawValue)
                    .font(VibeType.labelSmall)
                    .foregroundStyle(activeTab == tab ? VibeTheme.emeraldGlow : VibeTheme.textSecondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(activeTab == tab ? VibeTheme.emerald.opacity(0.16) : VibeTheme.smokedGlass)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private var moodVaults: some View {
        VStack(alignment: .leading, spacing: 10) {
            if session.snapshot.playlists.isEmpty {
                Text("Collect your favorite YouTube songs and music videos inside curated Mood Vaults.")
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.textSecondary)
                    .padding(16)
            } else {
                ForEach(Array(session.snapshot.playlists), id: \.id) { playlist in
                    Button { selectedPlaylist = playlist } label: {
                        HStack {
                            ArtworkView(urlString: playlist.coverUrl)
                                .frame(width: 52, height: 52)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(playlist.name)
                                    .font(VibeType.titleMedium)
                                    .foregroundStyle(VibeTheme.textPrimary)
                                Text("\(playlist.trackCount) vaulted vibes")
                                    .font(VibeType.bodyMedium)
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
                    .padding(.horizontal, 16)
                }
            }
        }
        .padding(.bottom, 240)
    }

    private var vaultedVibes: some View {
        trackList(
            Array(session.snapshot.likedTracks),
            empty: "Tap the heart on any official video to save it here."
        )
    }

    private var history: some View {
        trackList(
            Array(session.snapshot.discovery.recentlyPlayed),
            empty: "Played YouTube vibes appear here."
        )
    }

    private func trackList(_ tracks: [Track], empty: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if tracks.isEmpty {
                Text(empty)
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.textMuted)
                    .padding(16)
            } else {
                ForEach(tracks, id: \.id) { track in
                    TrackRowView(
                        track: track,
                        isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                        isLiked: session.store.isLiked(trackId: track.id),
                        onPlay: { session.play(track, queue: tracks) },
                        onLike: { session.toggleLike(track) },
                        onAddToPlaylist: { session.trackForPlaylist = track }
                    )
                    .padding(.horizontal, 16)
                }
            }
        }
        .padding(.bottom, 240)
    }

    private func playlistDetail(_ playlist: PlaylistSummary) -> some View {
        let tracks = Array(session.store.playlistTracks(playlistId: playlist.id))
        let filtered = vaultFilterQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? tracks
            : tracks.filter {
                $0.title.localizedCaseInsensitiveContains(vaultFilterQuery) ||
                $0.artist.localizedCaseInsensitiveContains(vaultFilterQuery)
            }
        return VStack(alignment: .leading, spacing: 0) {
            HStack {
                Button {
                    vaultFilterQuery = ""
                    selectedPlaylist = nil
                } label: {
                    Image(systemName: "chevron.left")
                        .foregroundStyle(VibeTheme.platinumBright)
                        .frame(width: 36, height: 36)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(playlist.name)
                        .font(VibeType.headlineMedium)
                        .foregroundStyle(VibeTheme.platinumText)
                        .lineLimit(1)
                    Text("\(tracks.count) vaulted vibes")
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.textSecondary)
                }
                Spacer()
                Button {
                    session.store.deletePlaylist(id: playlist.id)
                    session.refresh()
                    selectedPlaylist = nil
                } label: {
                    Image(systemName: "trash")
                        .foregroundStyle(VibeTheme.crimson)
                }
                .accessibilityLabel("Delete Mood Vault")
                if let first = tracks.first {
                    Button {
                        session.play(first, queue: tracks)
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "play.fill")
                            Text("Play")
                        }
                        .font(VibeType.labelLarge)
                        .foregroundStyle(Color.black)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(VibeTheme.emerald)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }
            }
            .padding(.horizontal, 8)
            .padding(.top, 12)

            if tracks.count >= 4 {
                TextField("Filter \(playlist.name)...", text: $vaultFilterQuery)
                    .padding(12)
                    .background(VibeTheme.smokedGlass)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
            }

            ScrollView {
                if filtered.isEmpty {
                    Text(tracks.isEmpty ? "This vault is empty. Add tracks from Home or Search." : "No vaulted vibes match \"\(vaultFilterQuery)\".")
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.textMuted)
                        .padding(16)
                }
                ForEach(filtered, id: \.id) { track in
                    HStack {
                        TrackRowView(
                            track: track,
                            isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                            isLiked: session.store.isLiked(trackId: track.id),
                            onPlay: { session.play(track, queue: filtered) },
                            onLike: { session.toggleLike(track) }
                        )
                        Button {
                            session.store.removeTrackFromPlaylist(playlistId: playlist.id, trackId: track.id)
                            session.refresh()
                        } label: {
                            Image(systemName: "minus.circle")
                                .foregroundStyle(VibeTheme.textMuted)
                        }
                        .accessibilityLabel("Remove from Mood Vault")
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.bottom, 240)
        }
    }
}

struct AddToPlaylistSheet: View {
    @ObservedObject var session: SessionStore
    let track: Track
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                if session.snapshot.playlists.isEmpty {
                    Text("Create a Mood Vault first, then add this vibe.")
                        .foregroundStyle(VibeTheme.textSecondary)
                        .listRowBackground(VibeTheme.smokedGlass)
                }
                ForEach(Array(session.snapshot.playlists), id: \.id) { playlist in
                    Button {
                        _ = session.store.addTrackToPlaylist(playlistId: playlist.id, track: track)
                        session.refresh()
                        dismiss()
                    } label: {
                        HStack {
                            Text(playlist.name)
                                .foregroundStyle(VibeTheme.textPrimary)
                            Spacer()
                            Text("\(playlist.trackCount)")
                                .foregroundStyle(VibeTheme.textSecondary)
                        }
                    }
                    .listRowBackground(VibeTheme.smokedGlass)
                }
            }
            .scrollContentBackground(.hidden)
            .background(VibeTheme.onyxDeep)
            .navigationTitle("Add to Mood Vault")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                        .foregroundStyle(VibeTheme.platinumMid)
                }
            }
        }
    }
}
