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
                    seekGeneration: session.playerSeekGeneration,
                    seekPositionMs: session.playerSeekMs,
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
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(Color.black)
                                .frame(width: 36, height: 36)
                                .background(VibeTheme.emerald)
                                .clipShape(Circle())
                        }
                        .accessibilityLabel(session.snapshot.playback.isPlaying ? "Pause" : "Play")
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
    @State private var showUpNext = false
    @State private var isScrubbing = false
    @State private var scrubPositionMs: Double = 0

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                nowPlayingHeader
                playerSurface
                    .frame(maxWidth: .infinity)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .padding(.horizontal, 16)

                if let track = session.snapshot.playback.currentTrack {
                    HStack(alignment: .center, spacing: 12) {
                        VStack(spacing: 6) {
                            Text(track.title)
                                .font(VibeType.headlineMedium)
                                .foregroundStyle(VibeTheme.platinumText)
                                .multilineTextAlignment(.center)
                            Text(track.artist)
                                .font(VibeType.bodyLarge)
                                .foregroundStyle(VibeTheme.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        Button {
                            session.toggleLike(track)
                        } label: {
                            Image(systemName: session.store.isLiked(trackId: track.id) ? "heart.fill" : "heart")
                                .font(.title3)
                                .foregroundStyle(VibeTheme.emeraldGlow)
                                .frame(width: 36, height: 36)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(session.store.isLiked(trackId: track.id) ? "Remove from Vault" : "Save to Vault")
                    }
                    .padding(.horizontal, 20)

                    seekSlider
                    controls
                    actionPills
                }
                Spacer(minLength: 0)
            }
            .padding(.top, 12)
            .background(VibeTheme.onyxDeep.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
            .sheet(isPresented: $showEq) {
                AudioEnhanceSheet(config: $session.eqConfig) {
                    session.persistEq()
                    showEq = false
                }
            }
            .sheet(isPresented: $showUpNext) {
                UpNextSheet(session: session)
            }
        }
    }

    private var nowPlayingHeader: some View {
        HStack {
            Button {
                session.store.collapsePlayer()
                session.refresh()
            } label: {
                Image(systemName: "chevron.down")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(VibeTheme.textPrimary)
                    .frame(width: 36, height: 36)
            }
            .accessibilityLabel("Minimize")
            Spacer()
            VStack(spacing: 4) {
                Text("NOW PLAYING")
                    .font(VibeType.labelSmall)
                    .foregroundStyle(VibeTheme.textSecondary)
                SourceBadge()
            }
            Spacer()
            Button("Full screen") {
                session.store.enterFullScreen()
                session.refresh()
            }
            .font(VibeType.labelLarge)
            .foregroundStyle(VibeTheme.emeraldGlow)
        }
        .padding(.horizontal, 16)
    }

    private var displayedPositionMs: Int64 {
        if isScrubbing {
            return Int64(scrubPositionMs.rounded())
        }
        return session.snapshot.playback.positionMs
    }

    private var seekSlider: some View {
        VStack(spacing: 6) {
            Slider(
                value: Binding(
                    get: {
                        isScrubbing ? scrubPositionMs : Double(session.snapshot.playback.positionMs)
                    },
                    set: { newValue in
                        scrubPositionMs = newValue
                        isScrubbing = true
                    }
                ),
                in: 0...Double(max(session.snapshot.playback.durationMs, 1)),
                onEditingChanged: { editing in
                    if editing {
                        if !isScrubbing {
                            scrubPositionMs = Double(session.snapshot.playback.positionMs)
                        }
                        isScrubbing = true
                    } else {
                        session.seekTo(ms: Int64(scrubPositionMs.rounded()))
                        isScrubbing = false
                    }
                }
            )
            .tint(VibeTheme.emerald)
            .padding(.horizontal, 24)

            HStack {
                Text(formatDuration(displayedPositionMs))
                Spacer()
                Text(formatDuration(session.snapshot.playback.durationMs))
            }
            .font(VibeType.labelSmall)
            .foregroundStyle(VibeTheme.textMuted)
            .padding(.horizontal, 24)
        }
    }

    @ViewBuilder
    private var playerSurface: some View {
        if let track = session.snapshot.playback.currentTrack {
            YouTubePlayerView(
                videoId: track.externalId,
                isPlaying: session.snapshot.playback.isPlaying,
                seekGeneration: session.playerSeekGeneration,
                seekPositionMs: session.playerSeekMs,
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

    private var controls: some View {
        HStack(spacing: 28) {
            Button {
                session.store.toggleShuffle()
                session.refresh()
            } label: {
                Image(systemName: "shuffle")
                    .foregroundStyle(session.snapshot.playback.shuffleEnabled ? VibeTheme.emeraldGlow : VibeTheme.textSecondary)
            }
            .accessibilityLabel("Shuffle")
            Button {
                session.store.skipPrevious()
                session.refresh()
            } label: {
                Image(systemName: "backward.fill")
                    .font(.title2)
                    .foregroundStyle(VibeTheme.textPrimary)
            }
            .accessibilityLabel("Previous")
            Button {
                session.store.togglePlayPause()
                session.refresh()
            } label: {
                Image(systemName: session.snapshot.playback.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 54))
                    .foregroundStyle(VibeTheme.emerald)
            }
            .accessibilityLabel(session.snapshot.playback.isPlaying ? "Pause" : "Play")
            Button {
                session.store.skipNext()
                session.refresh()
            } label: {
                Image(systemName: "forward.fill")
                    .font(.title2)
                    .foregroundStyle(VibeTheme.textPrimary)
            }
            .accessibilityLabel("Next")
            Button {
                session.store.cycleRepeat()
                session.refresh()
            } label: {
                Image(systemName: session.snapshot.playback.repeatMode == .one ? "repeat.1" : "repeat")
                    .foregroundStyle(session.snapshot.playback.repeatMode != .off ? VibeTheme.emeraldGlow : VibeTheme.textSecondary)
            }
            .accessibilityLabel("Repeat")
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
            Button { showUpNext = true } label: {
                Text("Up Next")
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
}

private struct UpNextSheet: View {
    @ObservedObject var session: SessionStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    if session.snapshot.queue.items.isEmpty {
                        Text("Your Up Next queue is empty. Play a vibe from Home, Search, or Your Vault.")
                            .font(VibeType.bodyMedium)
                            .foregroundStyle(VibeTheme.textSecondary)
                            .padding(20)
                    } else {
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
                .padding(.vertical, 12)
            }
            .background(VibeTheme.onyxDeep.ignoresSafeArea())
            .navigationTitle("Up Next")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                        .foregroundStyle(VibeTheme.platinumMid)
                }
            }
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
                    seekGeneration: session.playerSeekGeneration,
                    seekPositionMs: session.playerSeekMs,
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
