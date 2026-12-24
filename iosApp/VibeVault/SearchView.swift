import Shared
import SwiftUI

private struct VibeDiscoveryCard: Identifiable {
    let title: String
    let subtitle: String
    let query: String
    let accent: Color
    var id: String { title }
}

private let curatedVibeCards: [VibeDiscoveryCard] = [
    VibeDiscoveryCard(title: "Late Night Drive", subtitle: "Moody synth & R&B", query: "late night drive music video", accent: VibeTheme.emerald),
    VibeDiscoveryCard(title: "Lofi Sanctuary", subtitle: "Warm study & focus beats", query: "lofi hip hop beats", accent: VibeTheme.violet),
    VibeDiscoveryCard(title: "Official Videos", subtitle: "4K premieres & hits", query: "official music video 2026", accent: VibeTheme.crimson),
    VibeDiscoveryCard(title: "Hip Hop & Trap", subtitle: "Heavy bass & flows", query: "hip hop official music video", accent: VibeTheme.platinumMid),
    VibeDiscoveryCard(title: "Synthwave Neon", subtitle: "Retrowave & dark electro", query: "synthwave darkwave mix", accent: VibeTheme.pearlMist),
    VibeDiscoveryCard(title: "Chill House", subtitle: "Deep melodic grooves", query: "chill deep house mix", accent: VibeTheme.emeraldGlow)
]

struct SearchView: View {
    @ObservedObject var session: SessionStore
    @State private var query: String = ""
    @State private var searchTask: Task<Void, Never>?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            header
            searchField
            filters
            suggestions
            errorRow
            content
        }
        .background(VibeTheme.screenGradient(emeraldAlpha: 0.13).ignoresSafeArea())
        .onAppear { query = session.snapshot.search.query }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("Search")
                .font(VibeType.headlineLarge)
                .foregroundStyle(VibeTheme.platinumText)
            Text("Explore YouTube songs, videos, or paste any link")
                .font(VibeType.bodyMedium)
                .foregroundStyle(VibeTheme.textSecondary)
        }
        .padding(.horizontal, 16)
        .padding(.top, 16)
    }

    private var searchField: some View {
        HStack {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(VibeTheme.platinumMid)
            TextField("Songs, artists, or youtube.com link...", text: $query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundStyle(VibeTheme.platinumBright)
                .onChange(of: query) { _, newValue in
                    scheduleSearch(newValue)
                }
            if !query.isEmpty {
                Button {
                    query = ""
                    session.store.setSearchQuery(query: "")
                    session.store.applySearchResults(results: [], error: nil)
                    session.refresh()
                } label: {
                    Image(systemName: "xmark")
                        .foregroundStyle(VibeTheme.textSecondary)
                }
                .accessibilityLabel("Clear")
            }
        }
        .padding(12)
        .background(VibeTheme.smokedGlass)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(query.isEmpty ? VibeTheme.platinumSlate.opacity(0.35) : VibeTheme.emeraldGlow, lineWidth: 1)
        )
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }

    private var filters: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                filterChip("All", .all)
                filterChip("Songs", .songs)
                filterChip("Music Videos", .videos)
                filterChip("Artists", .artists)
            }
            .padding(.horizontal, 16)
        }
    }

    private func filterChip(_ title: String, _ filter: SearchFilter) -> some View {
        let selected = session.snapshot.search.activeFilter == filter
        return Button {
            session.store.setSearchFilter(filter: filter)
            session.refresh()
        } label: {
            Text(title)
                .font(VibeType.labelLarge)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(selected ? VibeTheme.emerald : VibeTheme.smokedGlass)
                .foregroundStyle(selected ? Color.black : VibeTheme.platinumMid)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private var suggestions: some View {
        let items = Array(session.snapshot.search.suggestions)
        return Group {
            if !items.isEmpty && !query.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(items, id: \.self) { suggestion in
                            Button {
                                query = suggestion
                                scheduleSearch(suggestion)
                            } label: {
                                Text(suggestion)
                                    .font(VibeType.labelSmall)
                                    .foregroundStyle(VibeTheme.pearlWarm)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 6)
                                    .background(VibeTheme.smokedGlass)
                                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                                            .stroke(VibeTheme.brushedPlatinumBorder, lineWidth: 0.75)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 6)
                }
            }
        }
    }

    private var errorRow: some View {
        Group {
            if let error = session.snapshot.search.error, !error.isEmpty {
                HStack {
                    Text(error)
                        .font(VibeType.bodyMedium)
                        .foregroundStyle(VibeTheme.crimson)
                    Spacer()
                    Button("Retry") { scheduleSearch(query) }
                        .font(VibeType.labelLarge)
                        .foregroundStyle(VibeTheme.emeraldGlow)
                }
                .padding(12)
                .vibeCard()
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
            }
        }
    }

    @ViewBuilder
    private var content: some View {
        if session.snapshot.search.isLoading {
            searchSkeleton
        } else if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            exploreVibes
        } else if session.snapshot.search.results.isEmpty {
            emptyResults
        } else {
            results
        }
    }

    private var exploreVibes: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Explore Vibes")
                    .font(VibeType.titleMedium)
                    .foregroundStyle(VibeTheme.platinumText)
                ForEach(Array(stride(from: 0, to: curatedVibeCards.count, by: 2)), id: \.self) { index in
                    HStack(spacing: 10) {
                        vibeCard(curatedVibeCards[index])
                        if index + 1 < curatedVibeCards.count {
                            vibeCard(curatedVibeCards[index + 1])
                        }
                    }
                }
            }
            .padding(16)
            .padding(.bottom, 240)
        }
    }

    private func vibeCard(_ card: VibeDiscoveryCard) -> some View {
        Button {
            query = card.query
            scheduleSearch(card.query)
        } label: {
            VStack(alignment: .leading) {
                Text(card.title)
                    .font(VibeType.titleMedium)
                    .foregroundStyle(VibeTheme.motherOfPearlText)
                    .lineLimit(1)
                Spacer()
                Text(card.subtitle)
                    .font(VibeType.labelSmall)
                    .foregroundStyle(VibeTheme.textSecondary)
                    .lineLimit(1)
            }
            .padding(12)
            .frame(maxWidth: .infinity, minHeight: 82, alignment: .leading)
            .background(
                LinearGradient(colors: [card.accent.opacity(0.24), VibeTheme.smokedGlass], startPoint: .topLeading, endPoint: .bottomTrailing)
            )
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(VibeTheme.motherOfPearlText, lineWidth: 0.85)
            )
        }
        .buttonStyle(.plain)
    }

    private var emptyResults: some View {
        VStack(spacing: 8) {
            Text("No results for \"\(query)\"")
                .font(VibeType.titleMedium)
                .foregroundStyle(VibeTheme.platinumBright)
            Text("Try another keyword, switch filter chips, or paste a direct YouTube link.")
                .font(VibeType.bodyMedium)
                .foregroundStyle(VibeTheme.textSecondary)
                .multilineTextAlignment(.center)
        }
        .padding(20)
        .vibeCard()
        .padding(.horizontal, 24)
        .padding(.top, 48)
        .frame(maxWidth: .infinity)
    }

    private var results: some View {
        let tracks = Array(session.snapshot.search.results)
        return VStack(spacing: 0) {
            HStack {
                Text("\(tracks.count) YouTube vibes")
                    .font(VibeType.labelLarge)
                    .foregroundStyle(VibeTheme.platinumMid)
                Spacer()
                Button {
                    if let first = tracks.first {
                        session.play(first, queue: tracks)
                    }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "play.fill")
                        Text("Play All")
                    }
                    .font(VibeType.labelLarge)
                    .foregroundStyle(Color.black)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(VibeTheme.emerald)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 6)

            ScrollView {
                LazyVStack(spacing: 8) {
                    ForEach(tracks, id: \.id) { track in
                        TrackRowView(
                            track: track,
                            isCurrent: session.snapshot.playback.currentTrack?.id == track.id,
                            isLiked: session.store.isLiked(trackId: track.id),
                            onPlay: { session.play(track, queue: tracks) },
                            onLike: { session.toggleLike(track) },
                            onAddToPlaylist: { session.trackForPlaylist = track }
                        )
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 240)
            }
        }
    }

    private var searchSkeleton: some View {
        VStack(spacing: 10) {
            ForEach(0..<5, id: \.self) { _ in
                HStack(spacing: 12) {
                    RoundedRectangle(cornerRadius: 10).fill(VibeTheme.surfaceElevated).frame(width: 52, height: 52)
                    VStack(alignment: .leading, spacing: 6) {
                        RoundedRectangle(cornerRadius: 6).fill(VibeTheme.surfaceElevated).frame(height: 14)
                        RoundedRectangle(cornerRadius: 6).fill(VibeTheme.surfaceElevated.opacity(0.7)).frame(width: 120, height: 11)
                    }
                }
                .padding(10)
                .background(VibeTheme.smokedGlass.opacity(0.55))
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
        }
        .padding(16)
    }

    private func scheduleSearch(_ value: String) {
        searchTask?.cancel()
        session.store.setSearchQuery(query: value)
        session.refresh()
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            await session.runSearch()
        }
    }
}
