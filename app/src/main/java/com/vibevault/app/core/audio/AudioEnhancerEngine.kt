package com.vibevault.app.core.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** Rare Materials Audio Enhancement & EQ presets. */
enum class AudioEnhancePreset(val label: String) {
    FLAT("Flat"),
    BASS_VAULT("Bass Vault"),
    STUDIO_CLARITY("Studio Clarity"),
    NIGHT_LISTENING("Night Listening"),
    CONCERT_HALL("Concert Hall"),
    CUSTOM("Custom");
}

/**
 * Immutable audio enhancement configuration.
 *
 * [bandLevelsDb] holds the 5 logical EQ bands (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz) in dB.
 * For named presets the engine uses the preset curve; [bandLevelsDb] is authoritative only for [AudioEnhancePreset.CUSTOM].
 * [bassBoostStrength] is a 0f..1f fraction (hardware scale 0..1000). [loudnessGainDb] is the night-clarity gain in dB.
 */
data class AudioEnhanceConfig(
    val enabled: Boolean = false,
    val preset: AudioEnhancePreset = AudioEnhancePreset.STUDIO_CLARITY,
    val bandLevelsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val bassBoostStrength: Float = 0.25f,
    val loudnessGainDb: Float = 0f
)

/** Pure-Kotlin, device-independent math: preset curves, clamping, and hardware unit conversion. */
object AudioEnhanceMath {
    const val BAND_COUNT = 5
    const val MIN_BAND_DB = -8f
    const val MAX_BAND_DB = 8f
    const val MIN_BASS_BOOST = 0f
    const val MAX_BASS_BOOST = 0.75f
    const val MIN_LOUDNESS_DB = 0f
    const val MAX_LOUDNESS_DB = 4f

    /** Logical band centre frequencies in Hz (labels shown in the sheet). */
    val BAND_FREQUENCIES_HZ: List<Float> = listOf(60f, 230f, 910f, 3600f, 14000f)
    val BAND_LABELS: List<String> = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    data class PresetCurve(
        val bandsDb: List<Float>,
        val bassBoostStrength: Float,
        val loudnessGainDb: Float
    )

    private val ZERO_BANDS = List(BAND_COUNT) { 0f }

    /** Canonical curve for each named preset. CUSTOM has no fixed curve (returns the flat curve). */
    fun curveFor(preset: AudioEnhancePreset): PresetCurve = when (preset) {
        AudioEnhancePreset.FLAT -> PresetCurve(listOf(0f, 0f, 0f, 0f, 0f), 0f, 0f)
        AudioEnhancePreset.BASS_VAULT -> PresetCurve(listOf(6f, 3.5f, -1f, 0.5f, 1.5f), 0.65f, 1f)
        AudioEnhancePreset.STUDIO_CLARITY -> PresetCurve(listOf(1f, 0.5f, 0f, 2f, 2.5f), 0.15f, 0.5f)
        AudioEnhancePreset.NIGHT_LISTENING -> PresetCurve(listOf(-3f, -1f, 2f, 1.5f, -1.5f), 0f, 3f)
        AudioEnhancePreset.CONCERT_HALL -> PresetCurve(listOf(3.5f, 1.5f, -0.5f, 1.5f, 3f), 0.35f, 1.5f)
        AudioEnhancePreset.CUSTOM -> PresetCurve(ZERO_BANDS, 0.25f, 0f)
    }

    /** Config that applies [preset]. For CUSTOM the supplied [custom] band/bass/loudness values are kept. */
    fun configForPreset(
        preset: AudioEnhancePreset,
        enabled: Boolean = true,
        custom: AudioEnhanceConfig = AudioEnhanceConfig()
    ): AudioEnhanceConfig = if (preset == AudioEnhancePreset.CUSTOM) {
        clamp(custom.copy(enabled = enabled, preset = preset))
    } else {
        val c = curveFor(preset)
        AudioEnhanceConfig(enabled, preset, c.bandsDb, c.bassBoostStrength, c.loudnessGainDb)
    }

    fun clampBandDb(value: Float): Float = safeClamp(value, MIN_BAND_DB, MAX_BAND_DB, 0f)
    fun clampBassBoost(value: Float): Float = safeClamp(value, MIN_BASS_BOOST, MAX_BASS_BOOST, 0f)
    fun clampLoudnessDb(value: Float): Float = safeClamp(value, MIN_LOUDNESS_DB, MAX_LOUDNESS_DB, 0f)

    private fun safeClamp(value: Float, min: Float, max: Float, fallback: Float): Float =
        if (value.isNaN()) fallback else value.coerceIn(min, max)

    /** Normalises to exactly 5 bands (pads missing bands with 0, drops extras) and clamps each to -8..+8 dB. */
    fun clampBands(bands: List<Float>): List<Float> =
        List(BAND_COUNT) { i -> clampBandDb(bands.getOrElse(i) { 0f }) }

    /** Returns a copy with 5 clamped bands, bass boost within 0..0.75, and loudness within 0..4 dB. */
    fun clamp(config: AudioEnhanceConfig): AudioEnhanceConfig = config.copy(
        bandLevelsDb = clampBands(config.bandLevelsDb),
        bassBoostStrength = clampBassBoost(config.bassBoostStrength),
        loudnessGainDb = clampLoudnessDb(config.loudnessGainDb)
    )

    /**
     * The curve actually sent to hardware: clamped, flat when disabled or FLAT, the preset curve for
     * named presets, and the user's clamped bands for CUSTOM.
     */
    fun resolve(config: AudioEnhanceConfig): PresetCurve {
        val c = clamp(config)
        if (!c.enabled || c.preset == AudioEnhancePreset.FLAT) return PresetCurve(ZERO_BANDS, 0f, 0f)
        return if (c.preset == AudioEnhancePreset.CUSTOM) {
            PresetCurve(c.bandLevelsDb, c.bassBoostStrength, c.loudnessGainDb)
        } else {
            val p = curveFor(c.preset)
            PresetCurve(clampBands(p.bandsDb), clampBassBoost(p.bassBoostStrength), clampLoudnessDb(p.loudnessGainDb))
        }
    }

    /** True when the resolved curve applies no processing at all. */
    fun isIdentity(curve: PresetCurve): Boolean =
        curve.bandsDb.all { abs(it) < 1e-4f } && curve.bassBoostStrength <= 0f && curve.loudnessGainDb <= 0f

    /** dB -> millibels (Android audiofx unit). */
    fun dbToMillibels(db: Float): Int = if (db.isNaN()) 0 else (db * 100f).roundToInt()

    /** millibels -> dB. */
    fun millibelsToDb(mb: Int): Float = mb / 100f

    /** Bass boost fraction 0f..1f -> Android strength 0..1000. */
    fun bassBoostToStrength(strength: Float): Int =
        if (strength.isNaN()) 0 else (strength.coerceIn(0f, 1f) * 1000f).roundToInt().coerceIn(0, 1000)

    /**
     * Maps the 5 logical bands onto a device EQ with arbitrary band centres (Hz) using
     * log-frequency linear interpolation, clamped at the outer logical bands.
     */
    fun mapBandsToDevice(bandsDb: List<Float>, deviceCenterHz: List<Float>): List<Float> {
        val bands = clampBands(bandsDb)
        val logical = BAND_FREQUENCIES_HZ
        return deviceCenterHz.map { hz ->
            if (hz.isNaN() || hz <= 0f) return@map 0f
            if (hz <= logical.first()) return@map bands.first()
            if (hz >= logical.last()) return@map bands.last()
            var idx = 0
            while (idx < logical.size - 2 && hz > logical[idx + 1]) idx++
            val f0 = ln(logical[idx])
            val f1 = ln(logical[idx + 1])
            val t = ((ln(hz) - f0) / (f1 - f0)).coerceIn(0f, 1f)
            clampBandDb(bands[idx] + (bands[idx + 1] - bands[idx]) * t)
        }
    }
}

/**
 * Pure, unit-testable parameters for the zero-distortion [DynamicsProcessing] pipeline (API 28+):
 * InputGain headroom -> 5-band PreEQ -> 3-band MBC -> Limiter (shared L/R link group).
 * Offline playback only; never applied to the YouTube IFrame / WebView audio.
 */
object DynamicsProcessingMath {
    const val CHANNEL_COUNT = 2
    const val INPUT_GAIN_DB = -2.5f
    val PRE_EQ_CUTOFFS_HZ: List<Float> = listOf(45f, 90f, 180f, 1000f, 8000f)
    private val BASS_SHAPE_DB: List<Float> = listOf(4f, 3f, 1f, 0f, 0f)
    const val PRE_EQ_MAX_DB = 12f
    const val PRE_EQ_MIN_DB = -12f

    val MBC_CUTOFFS_HZ: List<Float> = listOf(150f, 4000f, 20000f)
    val MBC_RATIOS: List<Float> = listOf(3f, 1.5f, 1f)
    val MBC_THRESHOLDS_DB: List<Float> = listOf(-18f, -12f, 0f)
    val MBC_ATTACK_MS: List<Float> = listOf(30f, 10f, 5f)
    val MBC_RELEASE_MS: List<Float> = listOf(200f, 120f, 80f)

    const val POST_EQ_CUTOFF_HZ = 250f
    const val POST_EQ_GAIN_DB = -1f

    const val LIMITER_LINK_GROUP = 0
    const val LIMITER_ATTACK_MS = 1f
    const val LIMITER_RELEASE_MS = 60f
    const val LIMITER_RATIO = 20f
    const val LIMITER_THRESHOLD_DB = -1.0f
    const val LIMITER_POST_GAIN_DB = 0f

    data class Plan(
        val active: Boolean,
        val inputGainDb: Float,
        val preEqGainsDb: List<Float>,
        val postEqGainDb: Float,
        val limiterThresholdDb: Float
    )

    /** Maps the resolved user curve onto the DynamicsProcessing stages. */
    fun plan(curve: AudioEnhanceMath.PresetCurve): Plan {
        if (AudioEnhanceMath.isIdentity(curve)) {
            return Plan(false, 0f, List(PRE_EQ_CUTOFFS_HZ.size) { 0f }, 0f, 0f)
        }
        val mapped = AudioEnhanceMath.mapBandsToDevice(curve.bandsDb, PRE_EQ_CUTOFFS_HZ)
        val bass = AudioEnhanceMath.clampBassBoost(curve.bassBoostStrength) / AudioEnhanceMath.MAX_BASS_BOOST
        val preEq = mapped.mapIndexed { i, band ->
            (band + BASS_SHAPE_DB[i] * bass).coerceIn(PRE_EQ_MIN_DB, PRE_EQ_MAX_DB)
        }
        val loud = AudioEnhanceMath.clampLoudnessDb(curve.loudnessGainDb)
        // Night-clarity loudness is folded into the input gain (still <= 0 dB) so the limiter keeps a fixed ceiling.
        val inputGain = (INPUT_GAIN_DB + loud * 0.5f).coerceIn(-3f, 0f)
        val postEq = if (bass > 0.5f) POST_EQ_GAIN_DB else 0f
        return Plan(true, inputGain, preEq, postEq, LIMITER_THRESHOLD_DB)
    }
}

/**
 * Real-time audio enhancement on top of the standard Android [android.media.audiofx] effects.
 * Every hardware call is guarded: devices without effects, or invalid sessions, degrade to a safe no-op.
 * Attach only to an app-owned playback session (offline player); never use session 0 (global mix).
 */
class AudioEnhancerEngine {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var dynamics: DynamicsProcessing? = null
    private var attachedSessionId: Int = 0
    private var currentConfig: AudioEnhanceConfig = AudioEnhanceConfig()

    /** Honest state: true only when at least one hardware effect is attached to a live session. */
    val isHardwareAttached: Boolean
        @Synchronized get() = dynamics != null || equalizer != null || bassBoost != null || loudness != null

    val attachedSession: Int
        @Synchronized get() = if (dynamics != null || equalizer != null || bassBoost != null || loudness != null) attachedSessionId else 0

    val config: AudioEnhanceConfig
        @Synchronized get() = currentConfig

    /** True when the API 28+ DynamicsProcessing pipeline is the active engine (else legacy audiofx fallback). */
    val isDynamicsProcessingActive: Boolean
        @Synchronized get() = dynamics != null

    /**
     * Attaches to [audioSessionId]. Returns true when hardware effects are live.
     * Session IDs <= 0 are rejected (no-op; never the global mix / session 0).
     * Re-attaching to the session already attached is a no-op that keeps the live effects (no audible pop).
     * Re-attaching to a different session releases the previous session first.
     * On API 28+ the zero-distortion DynamicsProcessing pipeline is preferred; API 26-27 or any OEM
     * DynamicsProcessing failure falls back to Equalizer / BassBoost / LoudnessEnhancer.
     */
    @Synchronized
    fun attachToSession(audioSessionId: Int): Boolean {
        if (audioSessionId > 0 && audioSessionId == attachedSessionId && hasEffects()) return true
        releaseEffects()
        if (audioSessionId <= 0) return false
        attachedSessionId = audioSessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamics = tryCreateDynamics(audioSessionId)
        }
        if (dynamics != null) {
            applyResolved(AudioEnhanceMath.resolve(currentConfig))
            return true
        }
        equalizer = tryCreate { Equalizer(EFFECT_PRIORITY, audioSessionId) }
        bassBoost = tryCreate { BassBoost(EFFECT_PRIORITY, audioSessionId) }
        loudness = tryCreate { LoudnessEnhancer(audioSessionId) }
        if (!isHardwareAttached) {
            attachedSessionId = 0
            return false
        }
        applyResolved(AudioEnhanceMath.resolve(currentConfig))
        return true
    }

    /** Stores and applies [config] (clamped). Safe when nothing is attached. */
    @Synchronized
    fun apply(config: AudioEnhanceConfig): AudioEnhanceConfig {
        currentConfig = AudioEnhanceMath.clamp(config)
        if (isHardwareAttached) applyResolved(AudioEnhanceMath.resolve(currentConfig))
        return currentConfig
    }

    /** Releases all hardware effects. Safe to call repeatedly. */
    @Synchronized
    fun release() {
        releaseEffects()
    }

    private fun <T> tryCreate(factory: () -> T): T? = try {
        factory()
    } catch (t: Throwable) {
        // UnsupportedOperationException / RuntimeException on devices lacking the effect, or stub environments.
        null
    }

    private fun hasEffects(): Boolean =
        dynamics != null || equalizer != null || bassBoost != null || loudness != null

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun tryCreateDynamics(audioSessionId: Int): DynamicsProcessing? = try {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            DynamicsProcessingMath.CHANNEL_COUNT,
            true, DynamicsProcessingMath.PRE_EQ_CUTOFFS_HZ.size,
            true, DynamicsProcessingMath.MBC_CUTOFFS_HZ.size,
            true, 1,
            true
        ).build()
        val dp = DynamicsProcessing(EFFECT_PRIORITY, audioSessionId, config)
        try {
            configureDynamicsStages(dp)
            dp
        } catch (t: Throwable) {
            runCatching { dp.release() }
            throw t
        }
    } catch (t: Throwable) {
        // OEM without DynamicsProcessing support, invalid session, or stub environment: use legacy fallback.
        null
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun configureDynamicsStages(dp: DynamicsProcessing) {
        // MBC bands must stay enabled = true: disabling a band mutes it instead of bypassing it.
        DynamicsProcessingMath.MBC_CUTOFFS_HZ.forEachIndexed { i, cutoff ->
            dp.setMbcBandAllChannelsTo(
                i,
                DynamicsProcessing.MbcBand(
                    true,
                    cutoff,
                    DynamicsProcessingMath.MBC_ATTACK_MS[i],
                    DynamicsProcessingMath.MBC_RELEASE_MS[i],
                    DynamicsProcessingMath.MBC_RATIOS[i],
                    DynamicsProcessingMath.MBC_THRESHOLDS_DB[i],
                    6f,
                    -90f,
                    1f,
                    0f,
                    0f
                )
            )
        }
        dp.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(
                true,
                true,
                DynamicsProcessingMath.LIMITER_LINK_GROUP,
                DynamicsProcessingMath.LIMITER_ATTACK_MS,
                DynamicsProcessingMath.LIMITER_RELEASE_MS,
                DynamicsProcessingMath.LIMITER_RATIO,
                DynamicsProcessingMath.LIMITER_THRESHOLD_DB,
                DynamicsProcessingMath.LIMITER_POST_GAIN_DB
            )
        )
    }

    private fun releaseEffects() {
        dynamics?.let { fx -> runCatching { fx.enabled = false }; runCatching { fx.release() } }
        dynamics = null
        equalizer?.let { fx -> runCatching { fx.enabled = false }; runCatching { fx.release() } }
        bassBoost?.let { fx -> runCatching { fx.enabled = false }; runCatching { fx.release() } }
        loudness?.let { fx -> runCatching { fx.enabled = false }; runCatching { fx.release() } }
        equalizer = null
        bassBoost = null
        loudness = null
        attachedSessionId = 0
    }

    private fun applyResolved(curve: AudioEnhanceMath.PresetCurve) {
        val active = !AudioEnhanceMath.isIdentity(curve)
        val dp = dynamics
        if (dp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ok = runCatching { applyDynamics(dp, curve, active) }.isSuccess
            if (ok) return
            // OEM failure mid-flight: drop DynamicsProcessing and rebuild the legacy chain on the same session.
            runCatching { dp.enabled = false }
            runCatching { dp.release() }
            dynamics = null
            val session = attachedSessionId
            if (session > 0) {
                equalizer = tryCreate { Equalizer(EFFECT_PRIORITY, session) }
                bassBoost = tryCreate { BassBoost(EFFECT_PRIORITY, session) }
                loudness = tryCreate { LoudnessEnhancer(session) }
            }
        }
        equalizer?.let { eq ->
            runCatching {
                // Disable first so an OEM exception while querying bands can never leave the EQ stuck on.
                if (!active) {
                    eq.enabled = false
                    return@runCatching
                }
                val count = eq.numberOfBands.toInt()
                if (count <= 0) {
                    eq.enabled = false
                    return@runCatching
                }
                val centers = (0 until count).map { i -> eq.getCenterFreq(i.toShort()) / 1000f }
                val mapped = AudioEnhanceMath.mapBandsToDevice(curve.bandsDb, centers)
                val range = eq.bandLevelRange
                if (range.size < 2 || range[0] > range[1]) {
                    eq.enabled = false
                    return@runCatching
                }
                val lo = range[0].toInt()
                val hi = range[1].toInt()
                for (i in 0 until count) {
                    val mb = AudioEnhanceMath.dbToMillibels(mapped[i]).coerceIn(lo, hi)
                    eq.setBandLevel(i.toShort(), mb.toShort())
                }
                eq.enabled = active
            }
        }
        bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported) {
                    bb.setStrength(AudioEnhanceMath.bassBoostToStrength(curve.bassBoostStrength).toShort())
                }
                bb.enabled = bb.strengthSupported && active && curve.bassBoostStrength > 0f
            }
        }
        loudness?.let { le ->
            runCatching {
                le.setTargetGain(AudioEnhanceMath.dbToMillibels(curve.loudnessGainDb))
                le.enabled = active && curve.loudnessGainDb > 0f
            }
        }
    }

    private companion object {
        const val EFFECT_PRIORITY = 0
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun applyDynamics(dp: DynamicsProcessing, curve: AudioEnhanceMath.PresetCurve, active: Boolean) {
        val plan = DynamicsProcessingMath.plan(curve)
        if (!active || !plan.active) {
            // Bypass the whole pipeline instead of disabling individual MBC bands (which would mute them).
            dp.enabled = false
            return
        }
        dp.setInputGainAllChannelsTo(plan.inputGainDb)
        DynamicsProcessingMath.PRE_EQ_CUTOFFS_HZ.forEachIndexed { i, cutoff ->
            dp.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cutoff, plan.preEqGainsDb[i]))
        }
        dp.setPostEqBandAllChannelsTo(
            0,
            DynamicsProcessing.EqBand(true, DynamicsProcessingMath.POST_EQ_CUTOFF_HZ, plan.postEqGainDb)
        )
        dp.enabled = true
    }
}

/** Persists [AudioEnhanceConfig] in SharedPreferences. Reads are always clamped. */
class AudioEnhanceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AudioEnhanceConfig {
        val presetName = prefs.getString(KEY_PRESET, null)
        val preset = AudioEnhancePreset.entries.firstOrNull { it.name == presetName }
            ?: AudioEnhancePreset.STUDIO_CLARITY
        val bands = List(AudioEnhanceMath.BAND_COUNT) { i -> prefs.getFloat(KEY_BAND_PREFIX + i, 0f) }
        return AudioEnhanceMath.clamp(
            AudioEnhanceConfig(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                preset = preset,
                bandLevelsDb = bands,
                bassBoostStrength = prefs.getFloat(KEY_BASS, 0.25f),
                loudnessGainDb = prefs.getFloat(KEY_LOUDNESS, 0f)
            )
        )
    }

    fun save(config: AudioEnhanceConfig) {
        val c = AudioEnhanceMath.clamp(config)
        prefs.edit {
            putBoolean(KEY_ENABLED, c.enabled)
            putString(KEY_PRESET, c.preset.name)
            c.bandLevelsDb.forEachIndexed { i, v -> putFloat(KEY_BAND_PREFIX + i, v) }
            putFloat(KEY_BASS, c.bassBoostStrength)
            putFloat(KEY_LOUDNESS, c.loudnessGainDb)
        }
    }

    companion object {
        const val PREFS_NAME = "vibevault_audio_enhance"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PRESET = "preset"
        private const val KEY_BAND_PREFIX = "band_"
        private const val KEY_BASS = "bass_boost"
        private const val KEY_LOUDNESS = "loudness_db"
    }
}
