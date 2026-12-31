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

## Shared Kotlin Multiplatform module

Domain models (`Track`, playback/search contracts), playlist queue rules, and the iPhone session store live in `:shared`. The Android app depends on that module. iOS consumes the static `Shared.framework` (`baseName = "Shared"`).

## iPhone app

The SwiftUI iPhone app lives in `iosApp/` and links `Shared.framework`. Tabs: Home, Search, Library, plus a Now Playing bar wired to shared Kotlin state. Playback uses the official YouTube IFrame embed.

On a Mac with Xcode:

```bash
./gradlew :shared:linkReleaseFrameworkIosArm64
xcodebuild -project iosApp/VibeVault.xcodeproj -scheme VibeVault -sdk iphoneos -configuration Release \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO SWIFT_TREAT_WARNINGS_AS_ERRORS=YES
```

GitHub Actions workflow `.github/workflows/ios-ipa.yml` builds `VibeVault-ios.ipa` on `macos-latest`. The unsigned IPA is sideloadable with AltStore, SideStore, or Sideloadly, which re-sign it with your Apple ID.

### AltStore / SideStore source

Add this source URL in AltStore or SideStore to install and update the latest GitHub Release IPA:

```
https://raw.githubusercontent.com/BigMatrix006/VibeVault/main/docs/altstore-source.json
```

SideStore deep link:

```
sidestore://source?url=https://raw.githubusercontent.com/BigMatrix006/VibeVault/main/docs/altstore-source.json
```

The feed in `docs/altstore-source.json` records the latest `VibeVault-ios.ipa` download URL, app version, byte size, and SHA-256. On every `v*` tag, the iOS IPA workflow publishes the IPA, then refreshes and commits the source JSON on `main`.

Validate the feed locally:

```bash
python3 scripts/test_altstore_source.py
python3 scripts/validate_altstore_source.py docs/altstore-source.json --live
```

## Build, Test & Verify

```bash
# Run all unit tests
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Run automated Pure-YouTube, Zero-Placeholder & Play Store compliance gate
./scripts/verify_apk.sh

# Validate the AltStore / SideStore iPhone source feed
python3 scripts/test_altstore_source.py
python3 scripts/validate_altstore_source.py docs/altstore-source.json
```
