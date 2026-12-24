import Shared
import SwiftUI

struct HomeView: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                header
                topHitsNearYou
                if session.snapshot.discovery.isLoading && session.snapshot.discovery.trendingMusic.isEmpty {
                    loading
                }
                if let error = session.snapshot.discovery.error, !error.isEmpty, session.snapshot.discovery.trendingMusic.isEmpty {
                    errorBanner(error)
                }
                quickPicks
                mixes
                recent
                trending
                heavyRotation
            }
            .padding(.top, 16)
            .padding(.bottom, 240)
        }
        .background(VibeTheme.screenGradient(emeraldAlpha: 0.16).ignoresSafeArea())
        .task { await session.loadHome() }
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text(greeting)
                    .font(VibeType.headlineLarge)
                    .foregroundStyle(VibeTheme.platinumText)
                Text("VibeVault • Your Personal Vibe Sanctuary")
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.emeraldGlow)
            }
            Spacer()
            Button {
                Task { await session.loadHome() }
            } label: {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(VibeTheme.platinumMid)
                    .padding(10)
                    .background(VibeTheme.smokedGlass)
                    .clipShape(Circle())
                    .overlay(Circle().stroke(VibeTheme.brushedPlatinumBorder, lineWidth: 0.75))
            }
            .accessibilityLabel("Refresh discovery")
        }
        .padding(.horizontal, 16)
    }

    private var greeting: String {
        let hour = Calendar.current.component(.hour, from: Date())
        switch hour {
        case 5..<12: return "Good morning"
        case 12...17: return "Good afternoon"
        default: return "Good evening"
        }
    }

    private var loading: some View {
        VStack(spacing: 10) {
            ProgressView().tint(VibeTheme.emerald)
            Text("Opening your Vault & tuning live streams...")
                .font(VibeType.bodyMedium)
                .foregroundStyle(VibeTheme.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
    }

    private func errorBanner(_ error: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Couldn't load live discovery feed")
                .font(VibeType.titleMedium)
                .foregroundStyle(VibeTheme.textPrimary)
            Text(error)
                .font(VibeType.bodyMedium)
                .foregroundStyle(VibeTheme.textSecondary)
            Button("Retry") { Task { await session.loadHome() } }
                .font(VibeType.labelLarge)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(VibeTheme.emerald)
                .foregroundStyle(Color.black)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .padding(16)
        .vibeCard()
        .padding(.horizontal, 16)
    }

    private var quickPicks: some View {
        let tracks = Array(session.snapshot.discovery.quickPicks.prefix(6))
        return Group {
            if !tracks.isEmpty {
                VStack(spacing: 8) {
                    ForEach(Array(stride(from: 0, to: tracks.count, by: 2)), id: \.self) { index in
                        HStack(spacing: 8) {
                            QuickPickTile(
                                track: tracks[index],
                                isCurrent: session.snapshot.playback.currentTrack?.id == tracks[index].id,
                                onPlay: { session.play(tracks[index], queue: tracks) }
                            )
                            if index + 1 < tracks.count {
                                QuickPickTile(
                                    track: tracks[index + 1],
                                    isCurrent: session.snapshot.playback.currentTrack?.id == tracks[index + 1].id,
                                    onPlay: { session.play(tracks[index + 1], queue: tracks) }
                                )
                            } else {
                                Spacer().frame(maxWidth: .infinity)
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
        }
    }

    private var mixes: some View {
        let items = Array(session.snapshot.discovery.smartMixes)
        return Group {
            if !items.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    sectionTitle("Curated for Your Vault")
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(items, id: \.id) { mix in
                                SmartMixCard(mix: mix) {
                                    let tracks = Array(mix.tracks)
                                    if let first = tracks.first {
                                        session.play(first, queue: tracks)
                                    }
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }
            }
        }
    }

    private var topHitsNearYou: some View {
        let tracks = Array(session.snapshot.discovery.trendingMusic.prefix(12))
        return Group {
            if !tracks.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 8) {
                        Text("Top Hits Near You")
                            .font(VibeType.titleLarge)
                            .foregroundStyle(VibeTheme.platinumText)
                            .lineLimit(1)
                        Text(session.regionLabel)
                            .font(VibeType.labelSmall)
                            .foregroundStyle(VibeTheme.emeraldGlow)
                            .lineLimit(1)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(VibeTheme.emerald.opacity(0.16))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(VibeTheme.brushedPlatinumBorder, lineWidth: 0.75)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 16)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(tracks, id: \.id) { track in
                                TrackCardView(
                                    track: track,
                                    isCurrent: session.snapshot.playback.currentTrack?.id == track.id
                                ) {
                                    session.play(track, queue: tracks)
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }
            }
        }
    }

    private var recent: some View {
        rail("Jump Back In", tracks: Array(session.snapshot.discovery.recentlyPlayed))
    }

    private var trending: some View {
        rail("Trending on YouTube", tracks: Array(session.snapshot.discovery.trendingMusic.prefix(12)))
    }

    private var heavyRotation: some View {
        let usingMostPlayed = !session.mostPlayed.isEmpty
        let tracks = usingMostPlayed
            ? Array(session.mostPlayed.prefix(10))
            : Array(session.snapshot.discovery.trendingMusic.dropFirst(6).prefix(10))
        return Group {
            if !tracks.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    sectionTitle(usingMostPlayed ? "Vaulted Heavy Rotation" : "Fresh Vibes to Vault")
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
        }
    }

    private func rail(_ title: String, tracks: [Track]) -> some View {
        Group {
            if !tracks.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    sectionTitle(title)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 12) {
                            ForEach(tracks, id: \.id) { track in
                                TrackCardView(
                                    track: track,
                                    isCurrent: session.snapshot.playback.currentTrack?.id == track.id
                                ) {
                                    session.play(track, queue: tracks)
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }
            }
        }
    }

    private func sectionTitle(_ title: String) -> some View {
        Text(title)
            .font(VibeType.titleLarge)
            .foregroundStyle(VibeTheme.platinumText)
            .padding(.horizontal, 16)
    }
}

private struct SmartMixCard: View {
    let mix: SmartMix
    let onPlay: () -> Void

    var body: some View {
        let accent = mix.id.contains("video") ? VibeTheme.crimson : (mix.id.contains("fresh") || mix.id.contains("discovery") ? VibeTheme.violet : VibeTheme.emerald)
        Button(action: onPlay) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("\(mix.tracks.count) VIBES")
                        .font(VibeType.labelSmall)
                        .foregroundStyle(accent)
                    Spacer()
                    Image(systemName: "play.fill")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Color.black)
                        .frame(width: 32, height: 32)
                        .background(accent)
                        .clipShape(Circle())
                }
                Text(mix.title)
                    .font(VibeType.titleMedium)
                    .foregroundStyle(VibeTheme.textPrimary)
                    .lineLimit(1)
                Text(mix.subtitle)
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.textSecondary)
                    .lineLimit(2)
            }
            .padding(14)
            .frame(width: 190, alignment: .leading)
            .background(
                LinearGradient(colors: [accent.opacity(0.30), VibeTheme.smokedGlass], startPoint: .topLeading, endPoint: .bottomTrailing)
            )
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(accent.opacity(0.35), lineWidth: 0.75)
            )
        }
        .buttonStyle(.plain)
    }
}
