import Shared
import SwiftUI

struct MiniPlayerBar: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        if let track = session.snapshot.playback.currentTrack {
            Button {
                session.store.expandPlayer()
                session.refresh()
            } label: {
                HStack(spacing: 12) {
                    ArtworkView(urlString: track.artworkUrl, corner: 8)
                        .frame(width: 48, height: 48)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VibeTheme.textPrimary)
                            .lineLimit(1)
                        Text(track.artist)
                            .font(.caption)
                            .foregroundStyle(VibeTheme.textSecondary)
                            .lineLimit(1)
                    }
                    Spacer()
                    Button {
                        session.store.togglePlayPause()
                        session.refresh()
                    } label: {
                        Image(systemName: session.snapshot.playback.isPlaying ? "pause.fill" : "play.fill")
                            .foregroundStyle(VibeTheme.textPrimary)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                    Button {
                        session.store.skipNext()
                        session.refresh()
                    } label: {
                        Image(systemName: "forward.fill")
                            .foregroundStyle(VibeTheme.textPrimary)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                }
                .padding(10)
                .background(VibeTheme.surfaceElevated.opacity(0.96))
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(VibeTheme.violet.opacity(0.45), lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 12)
        }
    }
}

struct NowPlayingSheet: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        NavigationStack {
            VStack(spacing: 18) {
                playerSurface
                    .frame(maxWidth: .infinity)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .padding(.horizontal, 16)

                if let track = session.snapshot.playback.currentTrack {
                    VStack(spacing: 6) {
                        Text(track.title)
                            .font(.title3.weight(.bold))
                            .foregroundStyle(VibeTheme.textPrimary)
                            .multilineTextAlignment(.center)
                        Text(track.artist)
                            .font(.subheadline)
                            .foregroundStyle(VibeTheme.textSecondary)
                    }
                    .padding(.horizontal, 20)

                    ProgressView(
                        value: Double(session.snapshot.playback.positionMs),
                        total: Double(max(session.snapshot.playback.durationMs, 1))
                    )
                    .tint(VibeTheme.violet)
                    .padding(.horizontal, 24)

                    HStack {
                        Text(formatDuration(session.snapshot.playback.positionMs))
                        Spacer()
                        Text(formatDuration(session.snapshot.playback.durationMs))
                    }
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(VibeTheme.textMuted)
                    .padding(.horizontal, 24)

                    controls(track)
                    queueList
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 12)
            .background(VibeTheme.obsidian.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Minimize") {
                        session.store.collapsePlayer()
                        session.refresh()
                    }
                    .foregroundStyle(VibeTheme.violet)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Full screen") {
                        session.store.enterFullScreen()
                        session.refresh()
                    }
                    .foregroundStyle(VibeTheme.emerald)
                }
            }
        }
    }

    @ViewBuilder
    private var playerSurface: some View {
        if let track = session.snapshot.playback.currentTrack {
            YouTubePlayerView(
                videoId: track.externalId,
                isPlaying: session.snapshot.playback.isPlaying,
                onReady: {
                    session.store.setBuffering(buffering: false)
                    session.refresh()
                },
                onEnded: {
                    session.store.skipNext()
                    session.refresh()
                },
                onError: { message in
                    session.store.setPlaybackError(message: message)
                    session.refresh()
                }
            )
        } else {
            VibeTheme.surfaceCard
        }
    }

    private func controls(_ track: Track) -> some View {
        HStack(spacing: 28) {
            Button {
                session.store.toggleShuffle()
                session.refresh()
            } label: {
                Image(systemName: "shuffle")
                    .foregroundStyle(session.snapshot.playback.shuffleEnabled ? VibeTheme.emerald : VibeTheme.textSecondary)
            }
            Button {
                session.store.skipPrevious()
                session.refresh()
            } label: {
                Image(systemName: "backward.fill")
                    .font(.title2)
                    .foregroundStyle(VibeTheme.textPrimary)
            }
            Button {
                session.store.togglePlayPause()
                session.refresh()
            } label: {
                Image(systemName: session.snapshot.playback.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 54))
                    .foregroundStyle(VibeTheme.emerald)
            }
            Button {
                session.store.skipNext()
                session.refresh()
            } label: {
                Image(systemName: "forward.fill")
                    .font(.title2)
                    .foregroundStyle(VibeTheme.textPrimary)
            }
            Button {
                session.toggleLike(track)
            } label: {
                Image(systemName: session.store.isLiked(trackId: track.id) ? "heart.fill" : "heart")
                    .foregroundStyle(VibeTheme.violet)
            }
        }
        .buttonStyle(.plain)
    }

    private var queueList: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Up next")
                    .font(.headline)
                    .foregroundStyle(VibeTheme.textPrimary)
                Spacer()
                Button(repeatLabel) {
                    session.store.cycleRepeat()
                    session.refresh()
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(VibeTheme.violet)
            }
            .padding(.horizontal, 20)

            ScrollView {
                ForEach(Array(session.snapshot.queue.items), id: \.id) { track in
                    TrackRowView(
                        track: track,
                        isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                        isLiked: session.store.isLiked(trackId: track.id),
                        onPlay: { session.play(track, queue: Array(session.snapshot.queue.items)) },
                        onLike: { session.toggleLike(track) }
                    )
                    .padding(.horizontal, 20)
                }
            }
        }
    }

    private var repeatLabel: String {
        switch session.snapshot.playback.repeatMode {
        case .one: return "Repeat one"
        case .all: return "Repeat all"
        default: return "Repeat off"
        }
    }
}

struct FullScreenPlayerView: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        ZStack(alignment: .top) {
            Color.black.ignoresSafeArea()
            if let track = session.snapshot.playback.currentTrack {
                YouTubePlayerView(
                    videoId: track.externalId,
                    isPlaying: session.snapshot.playback.isPlaying,
                    onReady: {
                        session.store.setBuffering(buffering: false)
                        session.refresh()
                    },
                    onEnded: {
                        session.store.skipNext()
                        session.refresh()
                    },
                    onError: { message in
                        session.store.setPlaybackError(message: message)
                        session.refresh()
                    }
                )
                .ignoresSafeArea()
            }
            HStack {
                Button {
                    session.store.exitFullScreen()
                    session.refresh()
                } label: {
                    Image(systemName: "chevron.down")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(12)
                        .background(.black.opacity(0.45))
                        .clipShape(Circle())
                }
                Spacer()
                if let track = session.snapshot.playback.currentTrack {
                    Text(track.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                }
                Spacer()
                Button {
                    session.store.togglePlayPause()
                    session.refresh()
                } label: {
                    Image(systemName: session.snapshot.playback.isPlaying ? "pause.fill" : "play.fill")
                        .foregroundStyle(.white)
                        .padding(12)
                        .background(.black.opacity(0.45))
                        .clipShape(Circle())
                }
            }
            .padding()
        }
    }
}
