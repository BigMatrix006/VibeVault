import Shared
import SwiftUI

struct ContentView: View {
    @StateObject private var session = SessionStore()

    var body: some View {
        ZStack(alignment: .bottom) {
            TabView(selection: tabBinding) {
                HomeView(session: session)
                    .tabItem { Label("Home", systemImage: "house.fill") }
                    .tag(0)
                SearchView(session: session)
                    .tabItem { Label("Search", systemImage: "magnifyingglass") }
                    .tag(1)
                LibraryView(session: session)
                    .tabItem { Label("Library", systemImage: "square.stack.fill") }
                    .tag(2)
            }
            .tint(VibeTheme.violet)

            VStack(spacing: 0) {
                MiniPlayerBar(session: session)
                    .padding(.bottom, 52)
            }
        }
        .preferredColorScheme(.dark)
        .sheet(isPresented: nowPlayingPresented) {
            NowPlayingSheet(session: session)
                .presentationDetents([.large])
        }
        .fullScreenCover(isPresented: fullScreenPresented) {
            FullScreenPlayerView(session: session)
        }
        .onAppear {
            session.refresh()
        }
    }

    private var tabBinding: Binding<Int> {
        Binding(
            get: { Int(session.snapshot.selectedTab) },
            set: { session.selectTab($0) }
        )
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
}
