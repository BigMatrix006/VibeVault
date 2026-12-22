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

## Activity Log

- **2026-12-22 12:21:50 CET** | **lane:** Irelia | **status:** Sprint 3 Core & Playback complete: playbackSpeed (0.75x-1.5x), sleepTimer (15/30/45/60m + End of Track), 6s position-preserving buffering stall auto-recovery watchdog, and next-2 Coil thumbnail preload | **commit:** 2120595 | **tests:** 251/251 unit tests pass, 0 Kotlin warnings, all verify_all.sh gates PASS
- **2026-12-22 12:23:52 CET** | **lane:** Vayne | **status:** Sprint 3 Commit #2 (UI/UX & Motion): Rare Materials HomeScreen & Onyx/Platinum nav bar, Speed & Sleep Timer pill + modal sheet, tactile spring & haptics; Adversarial Critic 100/100 | **commit:** 8d7244f | **tests:** 251/251 passed, 0 warnings
- **2026-12-22 12:24:36 CET** | **lane:** Kalista | **status:** Sprint 3 Commit #3 landed: SimilarVibesEngine, VaultStatsCalculator, SmartRecentSearches + Sprint3VaultIntelligenceTest; full verify_all.sh + Adversarial Critic 100/100 PASS | **commit:** e96c8a8 | **tests:** 251/251
- **2026-12-22 12:32:00 CET** | **lane:** Lux | **status:** Fixed full-screen overlay overlap from device screenshot: translucent top/bottom gradients replaced with solid opaque OnyxDeep header + control dock (Brushed Platinum hairlines) so YouTube native title/channel bar and bottom watermark never bleed behind VibeVault title/artist/pills; Save to Vault / Speed-Sleep / Up Next pills bounded with weight(1f, fill=false), single-line ellipsis; verify_all.sh 251/251, 0 warnings, Adversarial Critic 100/100 | **commit:** 5663a7c | **tests:** 251/251 passed, 0 warnings
- **2026-12-22 12:41:00 CET** | **lane:** Lux | **status:** Video Quality menu in full-screen/Now Playing overlay (pill + Rare Materials VideoQualitySheet: Auto, 4K/Highest highres, 1440p hd1440, 1080p, 720p, 480p, 360p; live stream badge from onPlaybackQualityChange; Full Screen button); quality hint via evaluateJavascript on the IFrame WebView (library 13.1.0 has no quality setter); landscape edge-to-edge fill + Fill/Fit toggle + cutout SHORT_EDGES; auto full-screen on landscape rotation | **commit:** 41fcf09 | **tests:** 261/261 unit tests pass, 0 Kotlin warnings, all verify_all.sh gates PASS, live API HTTP 200, Adversarial Critic 100/100
- **2026-12-22 12:45:32 CET** | **lane:** Lux | **status:** Real-time GPU Video Enhancement Engine: Auto / Off / Cinema HDR / Vivid / Night OLED / Custom presets via hardware ColorMatrixColorFilter over YouTubePlayerView (RenderEffect API 31+, hardware layer paint API 26-30); Auto = Cinema HDR + HDR screen boost while expanded/full-screen, neutral in Mini-Player; Video Quality & Enhance sheet section with preset chips, one-tap Enhance On/Off toggle, Custom Contrast/Color/Brightness/Warmth sliders, HDR Screen Boost switch, Reset; quality pill badge (e.g. 4K • HDR); HDR window brightness 0.92 restored to BRIGHTNESS_OVERRIDE_NONE on exit; verify_all.sh all PASS, 0 warnings, live API HTTP 200; Adversarial Critic 100/100 | **commit:** 713f5ed | **tests:** 270/270 unit tests pass, 0 Kotlin warnings
