# VibeVault Shared Blackboard (Sprint 1.5 — 100% Pure YouTube Compliant Architecture)

**Package:** `com.vibevault.app` | **minSdk:** 26 | **compileSdk:** 35 | **targetSdk:** 34 | **JDK:** 17

## Governing Compliance Rules
- **100% Pure YouTube & Play Store Compliant** — NO Audius, NO Media3 foreground audio service, NO local MediaStore files, NO InnerTube scraping, NO offline downloads, NO hidden/background YouTube playback.
- **YouTube (`TrackSource.YOUTUBE`)**: Search & trending music charts via official YouTube Data API v3 (`YouTubeDataApiClient`, reading on-device `vibevault_prefs["youtube_api_key"]` with `BuildConfig` fallback, plus direct pasted YouTube URL resolution); playback strictly through the visible official YouTube IFrame Player (`YouTubePlayerView` via `YouTubePlayerBridge`, min 200x200dp visible surface when playing).

## Shared Contracts (`com.vibevault.app.core.model`)
- `Track.kt`: `TrackSource.YOUTUBE`, `Track` (`id`, `source`, `externalId`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `hasVideo`, `dominantColorArgb`, `isLiked`, `playCount`, `lastPlayedAt`, `genre`).
- `PlaybackContracts.kt`: `PlaybackMode.VIDEO`, `RepeatMode`, `PlaybackState`, `QueueState`.
- `UiContracts.kt`: `SearchFilter` (`ALL`, `SONGS`, `VIDEOS`, `ARTISTS`), `SearchUiState`, `SmartMix`, `DiscoveryUiState` (`trendingMusic`), `PlaylistSummary`.
- `OnlineMusicRepository`: `hasYouTubeApiKey()`, `getTrendingMusic()`, `searchOnline(query, filter): Result<List<Track>>`, plus Room Vault CRUD (`observeLikedTracks`, `observePlaylists`, `createPlaylist`, `deletePlaylist`, `addTrackToPlaylist`, `removeTrackFromPlaylist`, `searchSavedTracksFts`, `saveQueue`).

## Sprint 2 — Maximum Enhancement Log (2026-12-22)
- **Irelia (`f236ba9`) — Core & Playback:** Atomic Room queue transactions, next-track metadata/thumbnail pre-warming, and Error 153 / buffering retry telemetry.
- **Vayne (`6b42b62`, `62db0c7`) — Rare Materials UI/UX & Motion:** Obsidian/Emerald/Platinum/Smoked Glass hierarchy across Your Vault, Search, Sheets, and Full-Screen Video Player (`displayCutoutPadding()`, single-line action pills).
- **Kalista (Sprint 2 Discovery, Search & QA):**
  - `SearchRankingEngine.kt`: Diacritic-folding normalization, official channel (`VEVO` / `- Topic`) boosts, unrequested non-music noise down-ranking, `SONGS` duration sanity scoring, richer duplicate metadata merging, and prefix-first case-insensitive typeahead deduplication.
  - `SearchCache.kt`: Normalized multi-space cache keys, `invalidate()`, and hit/miss/hit-rate telemetry.
  - `SmartMixGenerator.kt`: Up to 2 auto-curated Genre Mood Vaults (`>= 3` tracks each) and wide 2-step artist spacing in `diversifyArtists()`.
  - `scripts/verify_apk.sh` + `Sprint2DiscoverySearchComplianceTest.kt`: Error 153 (`youtubePlayer >= 13.x`, no hardcoded `youtube.com` origin) & tracked secret hygiene gates + 6 new Sprint 2 regression tests.
- **Verification Gate (`./scripts/verify_all.sh`):** **243/243 unit tests passing**, **0 Kotlin compiler warnings**, **all 11 `verify_apk.sh` Play Store & Pure-YouTube compliance gates PASS**, live YouTube Data API v3 check **HTTP 200**.
