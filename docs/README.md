# VibeVault

VibeVault is a Spotify-inspired dark-mode Android music & video vault built with **Kotlin**, **Jetpack Compose**, and **Room**, powered by a 100% Play Store–compliant pure **YouTube** architecture.

## Architecture (100% Official YouTube APIs)

- **Search & Discovery:** Official **YouTube Data API v3** (`videoEmbeddable=true`) for songs, music videos, artists, and trending music picks, plus instant playback of pasted `youtube.com` / `youtu.be` / `music.youtube.com` links and an LRU + 5-min TTL quota-saving search cache.
- **In-App Playback:** Official visible **YouTube IFrame Player** (`android-youtube-player`, ≥ 200×200dp docked PiP ↔ 16:9 Full-Screen Now Playing with zero reload; no scraping, no downloads, no background YouTube playback).
- **Your Vault & Smart Mixes:** Room-backed Vaulted Vibes, custom **Mood Vaults** with real track counts & CRUD, persistent queues, Room FTS5 search, and dynamic mixes (*Your Vault Mix*, *Vaulted Heavy Rotation*, *Video Vault Spotlight*, *Fresh YouTube Discoveries*, and auto-curated *Mood Vaults*).

## Setup

1. **Java & Android SDK:** Requires JDK 17 and Android SDK Platform 34 (`minSdk 26`, `targetSdk 34`).
2. **YouTube Data API v3 Key:**
   - Paste your key right inside the app via the clickable YouTube banner in **Search** (saved on-device, unlocks search immediately without reinstalling), **or**
   - Add it to `local.properties` (never committed):
     ```properties
     YOUTUBE_API_KEY=your_api_key_here
     ```

## Build, Test & Verify

```bash
# Run all unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Run automated Pure-YouTube, Zero-Placeholder & Play Store compliance gate
./scripts/verify_apk.sh
```
