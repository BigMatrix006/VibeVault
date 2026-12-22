# VibeVault Shared Blackboard (Sprint 1 — Online-Only Compliant Architecture)

**Package:** `com.vibevault.app` | **minSdk:** 26 | **compileSdk / targetSdk:** 34 | **JDK:** 17

## Governing Compliance Rules
- **100% Online & Play Store Compliant** — NO local MediaStore files, NO InnerTube scraping, NO YouTube offline downloads, NO hidden/background YouTube playback, NO ad blocking.
- **YouTube (`TrackSource.YOUTUBE`)**: Search/metadata via official YouTube Data API v3 (`YouTubeDataApiClient`); playback strictly through the visible official YouTube IFrame Player (`YouTubePlayerView` via `YouTubePlayerBridge`, min 200x200dp visible surface when playing).
- **Audius (`TrackSource.AUDIUS`)**: Free legal public REST API (`AudiusApiClient`) with native Media3 `ExoPlayer` foreground playback (`AudiusPlaybackService`) + safe `AudioDspController` (5-band EQ, BassBoost, LoudnessEnhancer).

## Shared Contracts (`com.vibevault.app.core.model`)
- `Track.kt`: `TrackSource` (`YOUTUBE`, `AUDIUS`), `Track` (`id`, `source`, `externalId`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `streamUrl`, `hasVideo`, `dominantColorArgb`, `isLiked`, `playCount`, `lastPlayedAt`, `genre`).
- `PlaybackContracts.kt`: `PlaybackMode`, `RepeatMode`, `PlaybackState`, `QueueState`, `DspState`.
- `UiContracts.kt`: `SearchFilter`, `SearchUiState`, `SmartMix`, `DiscoveryUiState`, `PlaylistSummary`.

## Lane Ownership
- **Irelia (Core & Audio/Video Engine):** `core/model`, `core/data/local`, `core/network`, `core/playback`, Gradle/APK builds.
- **Vayne (UI/UX & Motion):** `ui/theme`, `ui/components`, `ui/screens` (Home, Search, Library, Mini-Player, Full-Screen Now Playing with compliant visible YouTube surface & dynamic Palette gradients), adaptive launcher icon.
- **Kalista (Discovery, Playlists & QA):** Smart mixes, search ranking/suggestions, playlist management ViewModels, unit/harness tests, APK verification gate, `README.md`.
