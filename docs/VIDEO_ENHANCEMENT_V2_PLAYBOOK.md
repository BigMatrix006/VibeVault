# VibeVault Video Enhancement v2: Engineering Playbook

Status: research only. No app code has been changed. Audited at git HEAD `13dc03e` (Copy Link release `f5531dd`).
Build config: `minSdk 26`, `targetSdk 34`, `compileSdk 35`, AGP 8.6.1, Kotlin 2.0.21, android-youtube-player 13.1.0, no Media3 dependency.

---

## 1. What v1 does today (code audit)

| Area | File | Behaviour |
|---|---|---|
| Math | `core/playback/VideoEnhancer.kt` | Builds a 20-element 4x5 **ColorMatrix**: saturation (luma weights 0.213/0.715/0.072), then linear contrast around 128 plus a brightness offset, then warmth (R x (1+w), B x (1-w)). Presets: OFF, AUTO (Cinema HDR while expanded, neutral in Mini-Player), CINEMA_HDR (1.18/1.16/+6/0.04, hdrBoost), VIVID_CLARITY (1.24/1.30/+4, hdrBoost), NIGHT_OLED (1.10/0.94/-10/0.10), CUSTOM (1.10/1.12/+2). Ranges: contrast 0.80-1.45, saturation 0.50-1.60, brightness -30..30, warmth -0.15..0.20. |
| Apply | `ui/components/VideoEnhancementEffect.kt` | API 31+: `view.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter))`. API 26-30: `setLayerType(LAYER_TYPE_HARDWARE, paint with ColorMatrixColorFilter)`. Cleared to null / LAYER_TYPE_NONE when neutral. |
| Brightness | same file, `HdrScreenBoostEffect` | When expanded and `hdrBoost`, sets `window.attributes.screenBrightness = 0.92`; onDispose restores `BRIGHTNESS_OVERRIDE_NONE`. |
| YouTube | `ui/components/PlayerComponents.kt` ~L221-239 | Applies to the persistent `YouTubePlayerView` (a ViewGroup holding the IFrame **WebView**). Re-applied on config / expanded change; cleared on dispose. |
| Offline MP4 | `ui/components/OfflineVideoSurface.kt`, `core/playback/OfflinePlayerBridge.kt` | Platform `MediaPlayer` rendering into a **TextureView**; the same `applyVideoEnhancementToView` is applied to that TextureView. |

### Real limitations of v1
1. **No sharpening at all.** A ColorMatrix is a per-pixel linear transform; it cannot look at neighbouring pixels, so soft 720p/1080p edges stay soft. "Vivid Clarity" is only more contrast and saturation.
2. **Linear contrast clips.** Contrast 1.18-1.24 around mid-grey pushes highlights above 1.0 and shadows below 0, so bright skies and stage lights clip and dark detail is crushed. On OLED that clipping also lifts true black if brightness is positive.
3. **Global saturation, no skin protection.** Every hue is boosted equally, so faces drift orange/red at Vivid 1.30.
4. **"HDR" is not HDR.** It is a colour matrix plus a fixed 0.92 window brightness. The window is sRGB (no wide colour gamut request), and 0.92 ignores the room: in a dark room it is glaring, in sunlight it may be dimmer than the system setting.
5. **No debanding.** 8-bit YouTube gradients (night skies, stage haze) show banding; nothing dithers it.
6. **8-bit intermediate on API 26-30.** The hardware layer path renders into an offscreen layer, which can add a small amount of banding.
7. The offline path gets nothing extra even though we own the decoded frames.

---

## 2. Platform findings (verified against Android docs)

### 2.1 AGSL RuntimeShader + RenderEffect (API 33+)
- `RuntimeShader` and `RenderEffect.createRuntimeShaderEffect(shader, uniformShaderName)` are **API 33+**. The named `uniform shader` is bound to the rendered content of the View and its children; `background.eval(coord)` returns the original pixel, and **`eval` at offset coordinates gives neighbours**, which is what makes sharpening possible. ([Using AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl))
- Android notes a runtime-shader RenderEffect on a parent View "is more expensive than drawing a custom View", so keep it to one pass.
- AGSL supports loops with constant bounds and `uniform shader` inputs; there are no compute shaders, so CAS must be written as a fragment pass (fine: CAS sharpen-only is a 3x3 neighbourhood).
- Compose equivalent: `Modifier.graphicsLayer { renderEffect = ... }` / `androidx.compose.ui.graphics.RenderEffect.createRuntimeShaderEffect` (API 33+), usable if we ever enhance Compose-drawn content.

### 2.2 SurfaceView vs TextureView vs WebView (the key caveat)
- A **SurfaceView** is composited by SurfaceFlinger on its own layer, outside the View's RenderNode. A RenderEffect set on it or its parent therefore **does not touch the video**. This is why Media3 recommends TextureView "when you need to apply transformations, alpha blending, or non-rectangular clipping" ([Media3 surface types](https://developer.android.com/media/media3/ui/surface)).
- A **TextureView** draws its SurfaceTexture into the View hierarchy, so RenderEffect/AGSL applies. VibeVault's offline player already uses TextureView. Keep it that way; do **not** migrate offline video to SurfaceView if enhancement must work.
- **WebView**: the YouTube player is a WebView inside `YouTubePlayerView`. WebView draws into the app's view hierarchy, and Chromium disabled its separate `VideoSurfaceLayer` path for WebView by default in 2021 ([Chromium issue 40102995](https://issues.chromium.org/issues/40102995)), so video normally stays inside the WebView's rendered output. Practical evidence: v1's colour-filter RenderEffect on `YouTubePlayerView` is live in the shipped APK. **Risk:** HTML fullscreen video, or a WebView/OEM that promotes video to an overlay surface, could bypass the effect. Mitigation: verify on device (compare a screenshot with Enhance on/off), and keep the effect on the `YouTubePlayerView` container, not on inner views. Also note YouTube's own in-player controls get the same colour treatment in v1 already; v2 keeps that behaviour.
- Cost of the offscreen pass: a RenderEffect forces the subtree into a layer; memory is roughly one extra screen-sized buffer.

### 2.3 Algorithms
**AMD FidelityFX CAS (sharpen-only)**, MIT-licensed ([ffx_cas.h](https://raw.githubusercontent.com/GPUOpen-Effects/FidelityFX-CAS/master/ffx-cas/ffx_cas.h)). Uses the 3x3 neighbourhood:
```
a b c
d e f
g h i
```
For each channel: `mn = min(min(d,e,f),b,h)`, `mx = max(max(d,e,f),b,h)`; `amp = saturate(min(mn, 1 - mx) / mx)`; `amp = sqrt(amp)`; peak `= -1 / lerp(8, 5, sharpness)` (sharpness 0 = least ringing, 1 = strongest); `w = amp * peak`; `out = saturate((w*(b+d+f+h) + e) / (1 + 4w))`. AMD's fast path uses the **green** weight for all channels. Sharpening adapts to local contrast, so flat areas and already-crisp edges get little sharpening, which limits halos and noise amplification. AMD advises running CAS **after** tone mapping and reducing noise before CAS. A 5-tap plus variant (`CAS_BETTER_DIAGONALS`) costs 4 more samples; skip it on mobile.

**Skin-safe vibrance.** Work on luma/chroma: `Y = dot(c, vec3(0.2126,0.7152,0.0722))`, chroma `= c - Y`. Estimate skin with a soft mask in YCbCr: `Cb = -0.1146R -0.3854G +0.5B`, `Cr = 0.5R -0.4542G -0.0458B`; skin clusters around Cb in [-0.15, 0.0] and Cr in [0.02, 0.20] (normalised), with a smooth falloff. Vibrance boost is strongest where saturation is low (`boost = vibrance * (1 - sat)`) and is multiplied by `(1 - skinMask * skinProtect)`. Recombine `Y + chroma * gain`, then clamp to [0,1] with a soft knee so saturated colours don't clip to flat blocks. (OkLab gives slightly better hue stability but costs two cube roots per pixel; YCbCr is enough for video.)

**Filmic S-curve tone mapping.** Replace linear contrast with a smooth curve that has slope ~1 near black and white: e.g. a smoothstep-based S-curve `x' = mix(x, x*x*(3-2x), k)` or a lightweight ACES-style fit, applied on luma and re-applied to RGB by ratio to preserve hue. Add a **shadow lift** that fades to zero at black (`lift * x * (1-x)^3`) and a **highlight roll-off** before 1.0. Net effect: lifted darks, protected highlights, no clipping.

**OLED black-floor anchor + debanding dither.** Anchor: `x = max(x - floor, 0) / (1 - floor)` with a very small floor (~1/255 to 3/255), so near-black compression noise becomes true black and OLED pixels switch off. Debanding: add triangular-PDF dither of about ±0.5/255 from interleaved gradient noise on `fragCoord` (static noise is fine for video), applied **after** CAS and the tone curve so the dither is not sharpened.

Order per pixel: sample 3x3 -> CAS -> filmic tone -> vibrance (skin-safe) -> warmth -> black-floor anchor -> dither -> output. Split-screen compare: if `fragCoord.x < splitX * width` return `src.eval(fragCoord)` unchanged.

### 2.4 Offline MP4: what extra is possible
- **Same AGSL pass** on the TextureView already covers offline with zero new dependencies. That is the cheapest Tier 3 step.
- **Media3 `ExoPlayer.setVideoEffects(List<Effect>)`** runs GL effects on every decoded frame before it reaches the surface ([ExoPlayer reference](https://developer.android.com/reference/androidx/media3/exoplayer/ExoPlayer)). Limits from the docs: needs `androidx.media3:media3-effect` on the classpath at the same version; only the default `MediaCodecVideoRenderer`; no effects that change timestamps; no DRM content (fine for user files); **must be called at least once before `prepare()`**. Custom effects implement `GlEffect` -> `GlShaderProgram` in GLSL ES.
- Because effects run at **decoded resolution before display scaling**, this is where real **spatial upscaling** belongs: FSR 1.0 EASU (edge-adaptive upscale, ~12 taps) + RCAS, or Lanczos/bicubic + CAS, from e.g. 480p/720p local files up to screen resolution. Doing the same upscale in AGSL on the TextureView is weaker, because the TextureView has already been scaled by the GPU's bilinear filter.
- Cost: migrating offline playback from platform `MediaPlayer` to Media3 ExoPlayer is a real refactor (speed control, audio focus, sleep timer, tests). Alternative: keep MediaPlayer but point it at a `SurfaceTexture` on our own GL thread that runs EASU+CAS and draws into the TextureView's SurfaceTexture. Either way this is a Tier 3 project, not a quick win.
- **Neural upscaling** (small CNN super-resolution via NNAPI/GPU delegate): heavy per-frame cost, heat and battery drain, model size in the APK, and device-dependent delegates. Not recommended for real-time playback on mid-range phones; revisit only as an optional offline "enhance on export" feature.

### 2.5 Display and hardware APIs
- **Wide colour gamut:** available from API 26. `activity.window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT` (or manifest `android:colorMode="wideColorGamut"`), check `display.isWideColorGamut` / `isScreenWideColorGamut`. Android warns it uses more memory and GPU for composition, and it only helps content that is wide-gamut or that we push beyond sRGB ([Wide color](https://developer.android.com/training/wide-color-gamut)). Use it while video is expanded and restore `COLOR_MODE_DEFAULT` after. Do not request `COLOR_MODE_HDR` for SDR YouTube/MP4: it changes tone mapping for the whole window and can wash out SDR UI.
- **HDR capability:** `display.hdrCapabilities` tells us whether the panel supports HDR10/HLG; use it only for labelling or for local HDR MP4 via SurfaceView later.
- **Ambient light:** `Sensor.TYPE_LIGHT` needs **no permission**. Register with `SENSOR_DELAY_NORMAL` only while the expanded player is visible, smooth readings (e.g. EMA), and map lux to a contrast/brightness trim and a brightness ceiling. VibeVault currently declares only INTERNET and ACCESS_NETWORK_STATE, and this adds none.
- **OLED brightness:** replace the fixed 0.92 with a curve: dark room -> lower (e.g. 0.55-0.7), bright room -> up to 0.92-1.0, never below the user's own setting unless in Night OLED, and always restore `BRIGHTNESS_OVERRIDE_NONE` on exit.

### 2.6 YouTube and Play Store policy
- All v2 techniques for YouTube are **display-side compositor transforms on our own View** (RenderEffect, AGSL, window colour mode, window brightness) or local rendering of user-owned files (Media3/GL). They do not read pixels back (no PixelCopy, no frame scraping), do not touch the cross-origin IFrame DOM, do not extract streams, and do not bypass DRM.
- YouTube Developer Policies prohibit modifying or blocking the standard player functionality, blocking ads, altering thumbnails/metadata, downloading, or letting users "modify the audio or video portions of a video" ([policy guide](https://developers.google.com/youtube/terms/developer-policies-guide)). A display colour/sharpness transform does not alter the video itself, and v1 already ships one. Guardrails: the before/after split slider must not cover YouTube controls or ads persistently; never hide player UI; label presets honestly (avoid implying official YouTube HDR).
- AMD CAS code is MIT; include the notice if code is ported.

---

## 3. Ranked upgrade tiers

### Tier 1: AGSL enhancement core (biggest visible gain)
- **API 33+:** one AGSL `RuntimeShader` via `RenderEffect.createRuntimeShaderEffect(shader, "content")` on `YouTubePlayerView` and on the offline `TextureView`: CAS + filmic S-curve + shadow lift/highlight roll-off + skin-safe vibrance + warmth + OLED black-floor + dither.
- **API 31-32:** keep v1 `RenderEffect.createColorFilterEffect`, but feed it a matrix computed from a filmic-fit (lower contrast, no clipping) so it does not clip.
- **API 26-30:** keep the hardware-layer ColorMatrix paint with the same safer matrix.
- **Wide colour gamut** while expanded on capable displays (API 26+), restored afterwards.
- Compile the shader once; on `IllegalArgumentException` (shader compile failure on an odd GPU driver) fall back to the v1 colour filter.
- **GPU cost (estimate, must be measured):** 5 content samples (centre + 4 neighbours) plus ~60-90 ALU ops per pixel. At 1080p that is roughly 0.3-1.0 ms on mid/high Adreno/Mali GPUs; budget < 1.5 ms. Profile with `adb shell dumpsys gfxinfo <pkg> framestats` and a GPU inspector on a low-end device.

### Tier 2: Adaptive mode + live comparison
- **Ambient-light adaptive mode:** light sensor drives contrast/vibrance trim and brightness ceiling; smooth transitions; no permission.
- **Before/After split slider:** `splitX` uniform in the same shader; drag a Rare Materials handle (black onyx track, brushed platinum hairline, smoked glass knob, mother-of-pearl divider) to compare. Zero extra passes.
- New preset **Concert Live**: stronger CAS and vibrance for stage lights, but highlight roll-off to protect strobes and skin protection kept high.

### Tier 3: Offline MP4 spatial upscaling
- Step A: Tier 1 AGSL on the offline TextureView (free).
- Step B: GL pipeline at decoded resolution (Media3 `setVideoEffects` after migrating offline playback to ExoPlayer, or a custom GL SurfaceTexture path with MediaPlayer): FSR 1 EASU or Lanczos upscale + CAS for sub-1080p local files, plus a chroma denoise before upscaling.
- Keep TextureView output so later AGSL passes and Compose clipping still work.

---

## 4. Why v2 will look better on real OLED phones
| | v1 | v2 |
|---|---|---|
| Edges | unchanged | CAS restores crisp edges on soft streams without halos |
| Contrast | linear, clips | filmic S-curve, lifted shadows, protected highlights |
| Colour | global saturation, orange skin | vibrance on muted colours, skin protected |
| Blacks | can be lifted by brightness offset | black-floor anchor keeps OLED blacks off |
| Banding | none handled | dither hides 8-bit gradient steps |
| Gamut | sRGB window | wide colour gamut while watching |
| Brightness | fixed 0.92 | ambient-light aware |

## 5. Risks and verification checklist
- WebView overlay promotion on some devices: verify effect visibly applies to YouTube video on at least 2 devices / WebView versions.
- Shader compile failure: try/catch and fall back to v1.
- Battery/thermals: measure with enhancement on for 10 min; allow disabling CAS on low-end GPUs.
- Mini-Player: keep AUTO neutral when minimized to save GPU.
- Brightness and colour mode must be restored on dispose, on minimize, and on leaving the player.
- Release gate: unit tests, zero warnings, no new permissions, UI in Rare Materials, no overlap with player controls.

## 6. Tooling
The `vibevault-core` MCP server (`/workspace/vibevault-mcp/server.py`) provides:
- `configure_video_enhancement`: calibrates preset parameters under perceptual guardrails and reports the API path and GPU budget.
- `audit_video_enhancement_pipeline`: static audit of API-level guards, compositing safety, brightness restoration and policy compliance.
