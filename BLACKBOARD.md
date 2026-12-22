# VibeVault Shared Blackboard (Sprint 1.5 — 100% Pure YouTube Compliant Architecture)

**Package:** `com.vibevault.app` | **minSdk:** 26 | **compileSdk / targetSdk:** 34 | **JDK:** 17

## Governing Compliance Rules
- **100% Pure YouTube & Play Store Compliant** — NO Audius, NO Media3 foreground audio service, NO local MediaStore files, NO InnerTube scraping, NO offline downloads, NO hidden/background YouTube playback.
- **YouTube (`TrackSource.YOUTUBE`)**: Search & trending music charts via official YouTube Data API v3 (`YouTubeDataApiClient`, reading on-device `vibevault_prefs["youtube_api_key"]` with `BuildConfig` fallback, plus direct pasted YouTube URL resolution); playback strictly through the visible official YouTube IFrame Player (`YouTubePlayerView` via `YouTubePlayerBridge`, min 200x200dp visible surface when playing).

## Shared Contracts (`com.vibevault.app.core.model`)
- `Track.kt`: `TrackSource.YOUTUBE`, `Track` (`id`, `source`, `externalId`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `hasVideo`, `dominantColorArgb`, `isLiked`, `playCount`, `lastPlayedAt`, `genre`).
- `PlaybackContracts.kt`: `PlaybackMode.VIDEO`, `RepeatMode`, `PlaybackState`, `QueueState`.
- `UiContracts.kt`: `SearchFilter` (`ALL`, `SONGS`, `VIDEOS`, `ARTISTS`), `SearchUiState`, `SmartMix`, `DiscoveryUiState` (`trendingMusic`), `PlaylistSummary`.
- `OnlineMusicRepository`: `hasYouTubeApiKey()`, `getTrendingMusic()`, `searchOnline(query, filter): Result<List<Track>>`, plus Room Vault CRUD (`observeLikedTracks`, `observePlaylists`, `createPlaylist`, `deletePlaylist`, `addTrackToPlaylist`, `removeTrackFromPlaylist`, `searchSavedTracksFts`, `saveQueue`).
