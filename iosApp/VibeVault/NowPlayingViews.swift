import Shared
import SwiftUI

struct MiniPlayerBar: View {
    @ObservedObject var session: SessionStore

    var body: some View {
        if let track = session.snapshot.playback.currentTrack {
            HStack(alignment: .center, spacing: 10) {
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
                .frame(width: 204, height: 200)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        SourceBadge()
                        Spacer()
                        Button {
                            session.store.expandPlayer()
                            session.refresh()
                        } label: {
                            Image(systemName: "arrow.up.left.and.arrow.down.right")
                                .foregroundStyle(VibeTheme.textSecondary)
                        }
                        .accessibilityLabel("Expand player")
                    }
                    Button {
                        session.store.expandPlayer()
                        session.refresh()
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(track.title)
                                .font(VibeType.titleMedium)
                                .foregroundStyle(VibeTheme.textPrimary)
                                .lineLimit(3)
                            Text(track.artist)
                                .font(VibeType.bodyMedium)
                                .foregroundStyle(VibeTheme.textSecondary)
                                .lineLimit(2)
                        }
                    }
                    .buttonStyle(.plain)
                    Spacer()
                    HStack {
                        Button {
                            session.store.togglePlayPause()
                            session.refresh()
                        } label: {
                            Image(systemName: session.snapshot.playback.isPlaying ? "pause.fill" : "play.fill")
                                .foregroundStyle(VibeTheme.textPrimary)
                        }
                        Button {
                            session.store.skipNext()
                            session.refresh()
                        } label: {
                            Image(systemName: "forward.fill")
                                .foregroundStyle(VibeTheme.textPrimary)
                        }
                    }
                }
                .frame(height: 200)
            }
            .padding(8)
            .background(
                LinearGradient(
                    colors: [VibeTheme.emerald.opacity(0.22), VibeTheme.surfaceElevated],
                    startPoint: .leading,
                    endPoint: .trailing
                )
            )
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(VibeTheme.emerald.opacity(0.45), lineWidth: 1)
            )
            .padding(.horizontal, 8)
        }
    }
}

struct NowPlayingSheet: View {
    @ObservedObject var session: SessionStore
    @State private var showEq = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                playerSurface
                    .frame(maxWidth: .infinity)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .padding(.horizontal, 16)

                if let track = session.snapshot.playback.currentTrack {
                    VStack(spacing: 6) {
                        SourceBadge()
                        Text(track.title)
                            .font(VibeType.headlineMedium)
                            .foregroundStyle(VibeTheme.platinumText)
                            .multilineTextAlignment(.center)
                        Text(track.artist)
                            .font(VibeType.bodyLarge)
                            .foregroundStyle(VibeTheme.textSecondary)
                    }
                    .padding(.horizontal, 20)

                    ProgressView(
                        value: Double(session.snapshot.playback.positionMs),
                        total: Double(max(session.snapshot.playback.durationMs, 1))
                    )
                    .tint(VibeTheme.emerald)
                    .padding(.horizontal, 24)

                    HStack {
                        Text(formatDuration(session.snapshot.playback.positionMs))
                        Spacer()
                        Text(formatDuration(session.snapshot.playback.durationMs))
                    }
                    .font(VibeType.labelSmall)
                    .foregroundStyle(VibeTheme.textMuted)
                    .padding(.horizontal, 24)

                    controls(track)
                    actionPills
                    queueList
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 12)
            .background(VibeTheme.onyxDeep.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Minimize") {
                        session.store.collapsePlayer()
                        session.refresh()
                    }
                    .foregroundStyle(VibeTheme.platinumMid)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Full screen") {
                        session.store.enterFullScreen()
                        session.refresh()
                    }
                    .foregroundStyle(VibeTheme.emeraldGlow)
                }
            }
            .sheet(isPresented: $showEq) {
                AudioEnhanceSheet(config: $session.eqConfig) {
                    session.persistEq()
                    showEq = false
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
            VibeTheme.smokedGlass
        }
    }

    private func controls(_ track: Track) -> some View {
        HStack(spacing: 28) {
            Button {
                session.store.toggleShuffle()
                session.refresh()
            } label: {
                Image(systemName: "shuffle")
                    .foregroundStyle(session.snapshot.playback.shuffleEnabled ? VibeTheme.emeraldGlow : VibeTheme.textSecondary)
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
                    .foregroundStyle(VibeTheme.emeraldGlow)
            }
        }
        .buttonStyle(.plain)
    }

    private var actionPills: some View {
        HStack(spacing: 8) {
            Button {
                if let track = session.snapshot.playback.currentTrack {
                    session.trackForPlaylist = track
                }
            } label: {
                Text("Save to Vault")
                    .font(VibeType.labelLarge)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VibeTheme.smokedGlass)
                    .foregroundStyle(VibeTheme.platinumMid)
                    .clipShape(Capsule())
            }
            Button { showEq = true } label: {
                Text(session.eqConfig.enabled ? "EQ On" : "Audio EQ")
                    .font(VibeType.labelLarge)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VibeTheme.smokedGlass)
                    .foregroundStyle(VibeTheme.pearlWarm)
                    .clipShape(Capsule())
            }
            Button {
                session.store.cycleRepeat()
                session.refresh()
            } label: {
                Text(repeatLabel)
                    .font(VibeType.labelLarge)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VibeTheme.smokedGlass)
                    .foregroundStyle(VibeTheme.platinumMid)
                    .clipShape(Capsule())
            }
        }
        .buttonStyle(.plain)
    }

    private var queueList: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Up Next")
                .font(VibeType.titleMedium)
                .foregroundStyle(VibeTheme.platinumText)
                .padding(.horizontal, 20)
            ScrollView {
                ForEach(Array(session.snapshot.queue.items), id: \.id) { track in
                    TrackRowView(
                        track: track,
                        isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                        isLiked: session.store.isLiked(trackId: track.id),
                        onPlay: { session.play(track, queue: Array(session.snapshot.queue.items)) },
                        onLike: { session.toggleLike(track) },
                        onAddToPlaylist: { session.trackForPlaylist = track }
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
                        .font(VibeType.titleMedium)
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
