import Shared
import SwiftUI

private enum VaultTab: String, CaseIterable, Hashable {
    case moodVaults = "Mood Vaults"
    case vaulted = "Vaulted Vibes"
    case history = "History"
}

struct LibraryView: View {
    @ObservedObject var session: SessionStore
    @State private var activeTab: VaultTab = .moodVaults
    @State private var showCreateDialog = false
    @State private var newPlaylistName = ""
    @State private var selectedPlaylist: PlaylistSummary?
    @State private var vaultFilterQuery = ""
    @State private var vaultedFilterQuery = ""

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

            vaultTabChips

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

    private var vaultTabChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(VaultTab.allCases, id: \.self) { tab in
                    Button { activeTab = tab } label: {
                        Text(tab.rawValue)
                            .font(VibeType.labelLarge)
                            .foregroundStyle(activeTab == tab ? Color.black : VibeTheme.platinumMid)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(activeTab == tab ? VibeTheme.emerald : VibeTheme.smokedGlass)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(tab.rawValue)
                    .accessibilityAddTraits(activeTab == tab ? AccessibilityTraits.isSelected : AccessibilityTraits())
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 8)
        }
    }

    private var moodVaults: some View {
        VStack(alignment: .leading, spacing: 10) {
            vaultedVibesHero
            if session.snapshot.playlists.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Create your first Mood Vault")
                        .font(VibeType.titleMedium)
                        .foregroundStyle(VibeTheme.platinumBright)
                    Text("Collect your favorite YouTube songs and music videos inside curated Mood Vaults.")
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.textSecondary)
                    Button { showCreateDialog = true } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "plus")
                            Text("New Mood Vault")
                        }
                        .font(VibeType.labelLarge)
                        .foregroundStyle(Color.black)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(VibeTheme.emerald)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(18)
                .background(VibeTheme.smokedGlass)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(VibeTheme.platinumSlate.opacity(0.3), lineWidth: 0.75)
                )
                .padding(.horizontal, 16)
            } else {
                ForEach(Array(session.snapshot.playlists), id: \.id) { playlist in
                    HStack(spacing: 8) {
                        Button { selectedPlaylist = playlist } label: {
                            HStack {
                                ArtworkView(urlString: playlist.coverUrl)
                                    .frame(width: 52, height: 52)
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(playlist.name)
                                        .font(VibeType.titleMedium)
                                        .foregroundStyle(VibeTheme.textPrimary)
                                    Text("\(playlist.trackCount) \(playlist.trackCount == 1 ? "vibe" : "vibes")")
                                        .font(VibeType.bodyMedium)
                                        .foregroundStyle(VibeTheme.textSecondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .foregroundStyle(VibeTheme.textMuted)
                            }
                        }
                        .buttonStyle(.plain)
                        Button {
                            session.store.deletePlaylist(id: playlist.id)
                            session.refresh()
                        } label: {
                            Image(systemName: "trash")
                                .foregroundStyle(VibeTheme.textMuted)
                                .frame(width: 36, height: 36)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Delete Mood Vault")
                    }
                    .padding(12)
                    .vibeCard()
                    .padding(.horizontal, 16)
                }
            }
        }
        .padding(.bottom, 240)
    }

    private var vaultedVibesHero: some View {
        Button { activeTab = .vaulted } label: {
            HStack(spacing: 14) {
                Image(systemName: "heart.fill")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(Color.black)
                    .frame(width: 54, height: 54)
                    .background(VibeTheme.emerald)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                VStack(alignment: .leading, spacing: 4) {
                    Text("Vaulted Vibes")
                        .font(VibeType.titleLarge)
                        .foregroundStyle(VibeTheme.motherOfPearlText)
                    Text("\(session.snapshot.likedTracks.count) treasured YouTube songs & music videos")
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.textSecondary)
                }
                Spacer(minLength: 0)
            }
            .padding(14)
            .background(
                LinearGradient(
                    colors: [VibeTheme.emerald.opacity(0.34), VibeTheme.smokedGlass, VibeTheme.violet.opacity(0.28)],
                    startPoint: .leading,
                    endPoint: .trailing
                )
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .padding(.horizontal, 16)
        }
        .buttonStyle(.plain)
    }

    private var vaultedVibes: some View {
        let liked = Array(session.snapshot.likedTracks)
        let query = vaultedFilterQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let filtered = query.isEmpty
            ? liked
            : liked.filter {
                $0.title.localizedCaseInsensitiveContains(query) ||
                $0.artist.localizedCaseInsensitiveContains(query)
            }
        return VStack(alignment: .leading, spacing: 8) {
            if !liked.isEmpty {
                HStack(spacing: 10) {
                    Button {
                        let queue = filtered.isEmpty ? liked : filtered
                        if let first = queue.first {
                            session.play(first, queue: queue)
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "play.fill")
                            Text("Play Vault")
                        }
                        .font(VibeType.labelLarge)
                        .foregroundStyle(Color.black)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(VibeTheme.emerald)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    Button {
                        let shuffled = liked.shuffled()
                        if let first = shuffled.first {
                            session.play(first, queue: shuffled)
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "shuffle")
                            Text("Shuffle")
                        }
                        .font(VibeType.labelLarge)
                        .foregroundStyle(VibeTheme.platinumBright)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(VibeTheme.smokedGlass)
                        .overlay(
                            Capsule().stroke(VibeTheme.platinumSlate.opacity(0.45), lineWidth: 0.75)
                        )
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
                .padding(.top, 4)

                if liked.count >= 4 {
                    TextField("Filter Vaulted Vibes...", text: $vaultedFilterQuery)
                        .padding(12)
                        .background(VibeTheme.smokedGlass)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .padding(.horizontal, 16)
                }
            }

            if filtered.isEmpty {
                Text(liked.isEmpty
                     ? "Tap the heart on any song or music video to keep it safe in your Vault."
                     : "No Vaulted Vibes match \"\(vaultedFilterQuery)\".")
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.textMuted)
                    .padding(16)
            } else {
                ForEach(filtered, id: \.id) { track in
                    TrackRowView(
                        track: track,
                        isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                        isLiked: session.store.isLiked(trackId: track.id),
                        onPlay: { session.play(track, queue: filtered) },
                        onLike: { session.toggleLike(track) },
                        onAddToPlaylist: { session.trackForPlaylist = track }
                    )
                    .padding(.horizontal, 16)
                }
            }
        }
        .padding(.bottom, 240)
    }

    private var history: some View {
        trackList(
            Array(session.snapshot.discovery.recentlyPlayed),
            empty: "Your recently played YouTube vibes will appear here."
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
                    Text(tracks.isEmpty ? "This Mood Vault is ready for your vibes. Tap + on any YouTube track to vault it here." : "No vibes in \(playlist.name) match \"\(vaultFilterQuery)\".")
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
