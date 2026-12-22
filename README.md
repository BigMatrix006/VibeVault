# VibeVault

VibeVault is a Spotify-inspired dark-mode Android music & video discovery app built with **Kotlin**, **Jetpack Compose**, **Media3 (ExoPlayer)**, and **Room**, powered by a 100% Play Store–compliant dual-engine online architecture.

## Architecture (Dual Online Pillars)

- **YouTube Pillar (Official APIs Only):**
  - Search & metadata via **YouTube Data API v3** (`videoEmbeddable=true`).
  - In-app song & music video playback strictly via the official visible **YouTube IFrame Player** (`android-youtube-player`, visible ≥ 200×200dp surface while playing; no scraping, no downloads, no background YouTube playback).
- **Audius Pillar (Legal Full-Track Audio Streaming):**
  - Public **Audius REST API** (`https://api.audius.co/v1`, zero-key discovery + streaming).
  - Native **Media3 / ExoPlayer** foreground `MediaSessionService` with background audio, lock-screen/Bluetooth controls, and safe 5-band Equalizer / BassBoost / LoudnessEnhancer DSP.
- **Unified Discovery, Search & Library:**
  - Merged debounced search (`All | YouTube | Audius | Videos | Artists`) with LRU+TTL quota-saving cache and Room FTS5 indexing.
  - Dynamic **Mood & Vibe Vaults** (*Your Vault Mix*, *Vaulted Heavy Rotation*, *Endless Audio Vault*, *Video Vault Spotlight*, and auto-curated *Mood Vaults*) and cross-source Room-backed playlists, queues, likes, and playback history.

## Setup

1. **Java & Android SDK:** Requires JDK 17 and Android SDK Platform 34 (`minSdk 26`, `targetSdk 34`).
2. **YouTube Data API v3 Key (optional for Audius-only testing, required for live YouTube search):**
   Add your key to `local.properties` (never committed):
   ```properties
   YOUTUBE_API_KEY=your_api_key_here
   ```
   Audius discovery and streaming work immediately with zero API key.

## Build, Test & Verify

```bash
# Run all unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Run automated APK & Play Store compliance verification gate
./scripts/verify_apk.sh
```
