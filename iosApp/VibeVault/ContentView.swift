import Shared
import SwiftUI

struct ContentView: View {
    @StateObject private var session = SessionStore()

    var body: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch Int(session.snapshot.selectedTab) {
                case 1: SearchView(session: session)
                case 2: LibraryView(session: session)
                default: HomeView(session: session)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            if session.snapshot.playerDisplayMode == .mini {
                VStack(spacing: 0) {
                    MiniPlayerBar(session: session)
                    vaultTabBar
                }
            }
        }
        .background(VibeTheme.onyxDeep.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .sheet(isPresented: nowPlayingPresented) {
            NowPlayingSheet(session: session)
                .presentationDetents([.large])
        }
        .fullScreenCover(isPresented: fullScreenPresented) {
            FullScreenPlayerView(session: session)
        }
        .sheet(item: playlistTrackBinding) { item in
            AddToPlaylistSheet(session: session, track: item.track)
        }
        .onAppear { session.refresh() }
        .onChange(of: session.eqConfig) { _, _ in
            session.persistEq()
        }
    }

    private var vaultTabBar: some View {
        VStack(spacing: 0) {
            Rectangle()
                .fill(VibeTheme.brushedPlatinumBorder)
                .frame(height: 0.75)
            HStack {
                tabButton(index: 0, title: "Home", systemImage: "house.fill")
                tabButton(index: 1, title: "Search", systemImage: "magnifyingglass")
                tabButton(index: 2, title: "Vault", systemImage: "lock.fill")
            }
            .padding(.top, 8)
            .padding(.bottom, 10)
            .background(VibeTheme.onyxMid)
        }
    }

    private func tabButton(index: Int, title: String, systemImage: String) -> some View {
        let selected = Int(session.snapshot.selectedTab) == index
        return Button {
            session.selectTab(index)
        } label: {
            VStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.system(size: 18, weight: .semibold))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 4)
                    .background(selected ? VibeTheme.emerald.opacity(0.16) : Color.clear)
                    .clipShape(Capsule())
                Text(title)
                    .font(VibeType.labelSmall)
            }
            .foregroundStyle(selected ? VibeTheme.emeraldGlow : VibeTheme.textSecondary)
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }

    private var nowPlayingPresented: Binding<Bool> {
        Binding(
            get: { session.snapshot.playerDisplayMode == .nowPlaying },
            set: { presented in
                if !presented {
                    session.store.collapsePlayer()
                    session.refresh()
                }
            }
        )
    }

    private var fullScreenPresented: Binding<Bool> {
        Binding(
            get: { session.snapshot.playerDisplayMode == .fullscreenVideo },
            set: { presented in
                if !presented {
                    session.store.exitFullScreen()
                    session.refresh()
                }
            }
        )
    }

    private var playlistTrackBinding: Binding<PlaylistTrackItem?> {
        Binding(
            get: { session.trackForPlaylist.map(PlaylistTrackItem.init) },
            set: { session.trackForPlaylist = $0?.track }
        )
    }
}

private struct PlaylistTrackItem: Identifiable {
    let track: Track
    var id: String { track.id }
}
