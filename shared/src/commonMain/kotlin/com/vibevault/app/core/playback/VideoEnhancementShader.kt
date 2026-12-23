package com.vibevault.app.core.playback

/**
 * Calibrated uniform payload passed to the single-pass AGSL RuntimeShader (API 33+)
 * and mirrored identically by [VideoEnhancer.evaluatePixelV2] on the JVM.
 */
data class VideoEnhancementUniforms(
    val sharpness: Float = 0.0f,
    val filmicStrength: Float = 0.0f,
    val shadowLift: Float = 0.0f,
    val highlightRolloff: Float = 0.0f,
    val vibrance: Float = 0.0f,
    val skinProtect: Float = 1.0f,
    val saturation: Float = 1.0f,
    val blackFloor: Float = 0.0f,
    val dither: Float = 0.0f,
    val warmth: Float = 0.0f,
    val splitX: Float = 0.0f
)

/**
 * Single-pass Android 13+ (API 33+) AGSL RuntimeShader for VibeVault Video Enhancement v2.
 *
 * Stage order in one fragment pass (<1.5 ms GPU budget at 1080p):
 * 1. Live Before/After split check (uSplitX > 0 && fragCoord.x < uSplitX * uWidth -> untouched).
 * 2. 5-tap cross neighborhood sample from `uniform shader content`.
 * 3. AMD FidelityFX CAS (MIT) contrast-adaptive sharpening (zero halos/ringing).
 * 4. Filmic S-curve tone mapping + shadow lift + highlight roll-off + OLED black-floor anchor.
 * 5. Skin-tone-safe perceptual vibrance (YCbCr Fitzpatrick I-VI skin mask).
 * 6. Warmth white-balance shift eased on skin hues + soft highlight knee.
 * 7. High-frequency 8-bit interleaved gradient debanding dither (skipped on true OLED black).
 */
object VideoEnhancementShader {
    const val INPUT_SHADER_NAME = "content"

    const val U_WIDTH = "uWidth"
    const val U_HEIGHT = "uHeight"
    const val U_SHARPNESS = "uSharpness"
    const val U_FILMIC = "uFilmic"
    const val U_SHADOW_LIFT = "uShadowLift"
    const val U_HIGHLIGHT_ROLLOFF = "uHighlightRolloff"
    const val U_VIBRANCE = "uVibrance"
    const val U_SKIN_PROTECT = "uSkinProtect"
    const val U_SATURATION = "uSaturation"
    const val U_BLACK_FLOOR = "uBlackFloor"
    const val U_DITHER = "uDither"
    const val U_WARMTH = "uWarmth"
    const val U_SPLIT_X = "uSplitX"

    val AGSL_SOURCE: String = """
        uniform shader content;
        uniform float uWidth;
        uniform float uHeight;
        uniform float uSharpness;
        uniform float uFilmic;
        uniform float uShadowLift;
        uniform float uHighlightRolloff;
        uniform float uVibrance;
        uniform float uSkinProtect;
        uniform float uSaturation;
        uniform float uBlackFloor;
        uniform float uDither;
        uniform float uWarmth;
        uniform float uSplitX;

        float luma709(float3 c) {
            return dot(c, float3(0.2126, 0.7152, 0.0722));
        }

        float skinMaskYCbCr(float3 c) {
            float cb = -0.1146 * c.r - 0.3854 * c.g + 0.5000 * c.b;
            float cr =  0.5000 * c.r - 0.4542 * c.g - 0.0458 * c.b;
            float mb = smoothstep(-0.20, -0.14, cb) * (1.0 - smoothstep(0.0, 0.05, cb));
            float mr = smoothstep(0.0, 0.03, cr) * (1.0 - smoothstep(0.20, 0.26, cr));
            return mb * mr;
        }

        float3 softKnee(float3 c) {
            float3 pos = max(c, float3(0.0));
            float mx = max(pos.r, max(pos.g, pos.b));
            if (mx > 0.90) {
                float compressed = 0.90 + 0.095 * (1.0 - exp(-(mx - 0.90) / 0.14));
                pos *= (compressed / mx);
            }
            return clamp(pos, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            half4 orig = content.eval(fragCoord);

            // Stage 0: Live Before/After split wipe (zero extra pass)
            if (uSplitX > 0.001 && uWidth > 1.0) {
                float splitPx = clamp(uSplitX, 0.0, 1.0) * uWidth;
                if (fragCoord.x < splitPx - 1.0) {
                    return orig;
                }
                if (abs(fragCoord.x - splitPx) <= 1.0) {
                    return half4(0.91, 0.93, 0.94, orig.a);
                }
            }

            float3 e = clamp(float3(orig.rgb), 0.0, 1.0);

            // Stage 1 & 2: 5-tap neighborhood + AMD FidelityFX CAS (MIT)
            float3 col = e;
            if (uSharpness > 0.001) {
                float2 maxCoord = float2(max(uWidth - 1.0, 0.0), max(uHeight - 1.0, 0.0));
                float3 b = clamp(float3(content.eval(clamp(fragCoord + float2(0.0, -1.0), float2(0.0), maxCoord)).rgb), 0.0, 1.0);
                float3 d = clamp(float3(content.eval(clamp(fragCoord + float2(-1.0, 0.0), float2(0.0), maxCoord)).rgb), 0.0, 1.0);
                float3 f = clamp(float3(content.eval(clamp(fragCoord + float2(1.0, 0.0), float2(0.0), maxCoord)).rgb), 0.0, 1.0);
                float3 h = clamp(float3(content.eval(clamp(fragCoord + float2(0.0, 1.0), float2(0.0), maxCoord)).rgb), 0.0, 1.0);

                float mn = min(min(d.g, e.g), min(f.g, min(b.g, h.g)));
                float mx = max(max(d.g, e.g), max(f.g, max(b.g, h.g)));
                float amp = clamp(min(mn, 1.0 - mx) / max(mx, 0.0001), 0.0, 1.0);
                amp = sqrt(amp);
                float peak = -1.0 / mix(8.0, 5.0, clamp(uSharpness, 0.0, 1.0));
                float w = amp * peak;
                col = clamp((w * (b + d + f + h) + e) / (1.0 + 4.0 * w), 0.0, 1.0);
            }

            // Stage 3: Filmic S-curve + shadow lift + highlight roll-off + OLED black-floor anchor
            float y = luma709(col);
            if (y <= 0.000001) {
                return half4(0.0, 0.0, 0.0, orig.a);
            }
            float s = y * y * (3.0 - 2.0 * y);
            float y2 = mix(y, s, uFilmic);
            float om = 1.0 - y;
            y2 += uShadowLift * y * om * om * om * 3.0;
            if (uHighlightRolloff > 0.0 && y2 > 0.75) {
                float t = clamp((y2 - 0.75) / 0.25, 0.0, 1.0);
                y2 = 0.75 + 0.25 * (1.0 - pow(max(1.0 - t, 0.0), 1.0 + uHighlightRolloff));
            }
            if (uBlackFloor > 0.0) {
                y2 = max(y2 - uBlackFloor, 0.0) / max(1.0 - uBlackFloor, 0.0001);
            }
            y2 = clamp(y2, 0.0, 1.0);
            float3 baseRgb = col;
            col = col * (y2 / y);

            // Stage 4: Skin-tone-safe perceptual vibrance (Fitzpatrick I-VI protected)
            float skin = skinMaskYCbCr(baseRgb);
            float mxC = max(col.r, max(col.g, col.b));
            float mnC = min(col.r, min(col.g, col.b));
            float sat = (mxC <= 0.000001) ? 0.0 : (mxC - mnC) / mxC;
            float gain = uSaturation * (1.0 + uVibrance * (1.0 - sat) * (1.0 - skin * uSkinProtect));
            float yb = luma709(col);
            col = float3(yb) + (col - float3(yb)) * gain;

            // Stage 5: Warmth eased on skin hues + soft highlight knee
            float wShift = uWarmth * (1.0 - 0.7 * skin);
            col.r *= (1.0 + wShift);
            col.b *= (1.0 - wShift);
            col = softKnee(col);

            // Stage 6: Subtle 8-bit debanding dither (last step; never lifts true OLED black)
            if (uDither > 0.001 && y2 > 0.004) {
                float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715)))) - 0.5;
                col = clamp(col + (ign / 255.0) * uDither, 0.0, 1.0);
            }

            return half4(half3(col), orig.a);
        }
    """.trimIndent()
}
