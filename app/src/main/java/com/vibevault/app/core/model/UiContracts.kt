package com.vibevault.app.core.model

enum class SearchFilter {
    ALL,
    YOUTUBE,
    AUDIUS,
    VIDEOS,
    ARTISTS
}

data class SearchUiState(
    val query: String = "",
    val activeFilter: SearchFilter = SearchFilter.ALL,
    val suggestions: List<String> = emptyList(),
    val results: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

data class SmartMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val tracks: List<Track> = emptyList()
)

data class DiscoveryUiState(
    val quickPicks: List<Track> = emptyList(),
    val trendingAudius: List<Track> = emptyList(),
    val videoPicks: List<Track> = emptyList(),
    val recentlyPlayed: List<Track> = emptyList(),
    val smartMixes: List<SmartMix> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val description: String = "",
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val updatedAt: Long = 0L
)
