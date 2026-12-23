import Shared
import SwiftUI

struct HomeView: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    header
                    if session.snapshot.discovery.isLoading {
                        ProgressView("Loading official YouTube music")
                            .tint(VibeTheme.violet)
                            .foregroundStyle(VibeTheme.textSecondary)
                    }
                    if let error = session.snapshot.discovery.error, !error.isEmpty {
                        Text(error)
                            .font(.footnote)
                            .foregroundStyle(VibeTheme.crimson)
                    }
                    section("Quick picks", tracks: Array(session.snapshot.discovery.quickPicks))
                    section("Official music videos", tracks: Array(session.snapshot.discovery.videoPicks.isEmpty ? session.snapshot.featuredTracks : session.snapshot.discovery.videoPicks))
                    if !session.snapshot.discovery.recentlyPlayed.isEmpty {
                        listSection("Recently played", tracks: Array(session.snapshot.discovery.recentlyPlayed))
                    }
                    mixes
                }
                .padding(20)
                .padding(.bottom, 120)
            }
            .background(VibeTheme.backgroundGradient.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text("VibeVault")
                        .font(.headline.weight(.bold))
                        .foregroundStyle(VibeTheme.textPrimary)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        Task { await session.loadHome() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .foregroundStyle(VibeTheme.violet)
                    }
                    .accessibilityLabel("Refresh Home")
                }
            }
            .task {
                await session.loadHome()
            }
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(greeting)
                .font(.largeTitle.weight(.bold))
                .foregroundStyle(VibeTheme.textPrimary)
            Text("Official YouTube music videos, vaulted on this iPhone.")
                .font(.subheadline)
                .foregroundStyle(VibeTheme.textSecondary)
        }
    }

    private var greeting: String {
        let hour = Calendar.current.component(.hour, from: Date())
        switch hour {
        case 5..<12: return "Good morning"
        case 12..<17: return "Good afternoon"
        default: return "Good evening"
        }
    }

    private func section(_ title: String, tracks: [Track]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title)
                .font(.title3.weight(.semibold))
                .foregroundStyle(VibeTheme.textPrimary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(tracks, id: \.id) { track in
                        TrackCardView(track: track) {
                            session.play(track, queue: tracks)
                        }
                    }
                }
            }
        }
    }

    private func listSection(_ title: String, tracks: [Track]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.title3.weight(.semibold))
                .foregroundStyle(VibeTheme.textPrimary)
            ForEach(tracks, id: \.id) { track in
                TrackRowView(
                    track: track,
                    isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                    isLiked: session.store.isLiked(trackId: track.id),
                    onPlay: { session.play(track, queue: tracks) },
                    onLike: { session.toggleLike(track) }
                )
            }
        }
    }

    private var mixes: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Smart mixes")
                .font(.title3.weight(.semibold))
                .foregroundStyle(VibeTheme.textPrimary)
            if session.snapshot.discovery.smartMixes.isEmpty {
                Text("Save tracks to Your Vault to generate mixes from real listening history.")
                    .font(.footnote)
                    .foregroundStyle(VibeTheme.textMuted)
            } else {
                ForEach(Array(session.snapshot.discovery.smartMixes), id: \.id) { mix in
                    Button {
                        if let first = mix.tracks.first {
                            session.play(first, queue: Array(mix.tracks))
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(mix.title)
                                    .font(.headline)
                                    .foregroundStyle(VibeTheme.textPrimary)
                                Text(mix.subtitle)
                                    .font(.caption)
                                    .foregroundStyle(VibeTheme.textSecondary)
                            }
                            Spacer()
                            Image(systemName: "play.fill")
                                .foregroundStyle(VibeTheme.emerald)
                        }
                        .padding(16)
                        .vibeCard()
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}
