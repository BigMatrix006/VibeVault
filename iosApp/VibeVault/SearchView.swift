import Shared
import SwiftUI

struct SearchView: View {
    @ObservedObject var session: SessionStore
    @State private var query: String = ""

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                searchField
                filters
                if session.snapshot.search.isLoading {
                    ProgressView("Searching YouTube")
                        .tint(VibeTheme.violet)
                        .foregroundStyle(VibeTheme.textSecondary)
                }
                if let error = session.snapshot.search.error, !error.isEmpty {
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(VibeTheme.crimson)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                results
            }
            .padding(20)
            .padding(.bottom, 100)
            .background(VibeTheme.backgroundGradient.ignoresSafeArea())
            .navigationTitle("Search")
            .toolbarBackground(VibeTheme.obsidian, for: .navigationBar)
            .toolbarColorScheme(.dark, for: .navigationBar)
        }
        .onAppear {
            query = session.snapshot.search.query
        }
    }

    private var searchField: some View {
        HStack {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(VibeTheme.textMuted)
            TextField("Search songs or paste a YouTube link", text: $query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundStyle(VibeTheme.textPrimary)
                .onSubmit {
                    session.store.setSearchQuery(query: query)
                    Task { await session.runSearch() }
                }
            if !query.isEmpty {
                Button {
                    query = ""
                    session.store.setSearchQuery(query: "")
                    session.store.applySearchResults(results: [], error: nil)
                    session.refresh()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(VibeTheme.textMuted)
                }
                .accessibilityLabel("Clear search")
            }
        }
        .padding(12)
        .background(VibeTheme.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private var filters: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                filterChip("All", .all)
                filterChip("Songs", .songs)
                filterChip("Videos", .videos)
                filterChip("Artists", .artists)
            }
        }
    }

    private func filterChip(_ title: String, _ filter: SearchFilter) -> some View {
        let selected = session.snapshot.search.activeFilter == filter
        return Button {
            session.store.setSearchFilter(filter: filter)
            session.refresh()
        } label: {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(selected ? VibeTheme.violet : VibeTheme.surfaceElevated)
                .foregroundStyle(selected ? Color.white : VibeTheme.textSecondary)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private var results: some View {
        ScrollView {
            LazyVStack(spacing: 8) {
                if session.snapshot.search.results.isEmpty && query.isEmpty {
                    ForEach(FeaturedCatalog.shared.search(query: ""), id: \.id) { track in
                        TrackRowView(
                            track: track,
                            isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                            isLiked: session.store.isLiked(trackId: track.id),
                            onPlay: { session.play(track, queue: Array(FeaturedCatalog.shared.tracks)) },
                            onLike: { session.toggleLike(track) }
                        )
                    }
                } else {
                    ForEach(Array(session.snapshot.search.results), id: \.id) { track in
                        TrackRowView(
                            track: track,
                            isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                            isLiked: session.store.isLiked(trackId: track.id),
                            onPlay: { session.play(track, queue: Array(session.snapshot.search.results)) },
                            onLike: { session.toggleLike(track) }
                        )
                    }
                }
            }
        }
    }
}
