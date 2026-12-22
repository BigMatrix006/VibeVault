package com.vibevault.app.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEnhancerEngineTest {

    private val eps = 1e-4f

    @Test
    fun everyPresetStaysWithinSafeBounds() {
        for (preset in AudioEnhancePreset.entries) {
            val curve = AudioEnhanceMath.curveFor(preset)
            assertEquals("${preset.name} must define 5 bands", 5, curve.bandsDb.size)
            curve.bandsDb.forEach {
                assertTrue("${preset.name} band $it out of range", it in -8f..8f && !it.isNaN())
            }
            assertTrue("${preset.name} bass out of range", curve.bassBoostStrength in 0f..0.75f)
            assertTrue("${preset.name} loudness out of range", curve.loudnessGainDb in 0f..4f)
            val resolved = AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(preset, enabled = true))
            resolved.bandsDb.forEach { assertTrue(it in -8f..8f) }
            assertTrue(resolved.bassBoostStrength in 0f..0.75f)
            assertTrue(resolved.loudnessGainDb in 0f..4f)
        }
    }

    @Test
    fun presetsAreDistinguishable() {
        val named = listOf(
            AudioEnhancePreset.FLAT, AudioEnhancePreset.BASS_VAULT, AudioEnhancePreset.STUDIO_CLARITY,
            AudioEnhancePreset.NIGHT_LISTENING, AudioEnhancePreset.CONCERT_HALL
        )
        val curves = named.map { AudioEnhanceMath.curveFor(it) }.toSet()
        assertEquals(named.size, curves.size)
        assertTrue(AudioEnhanceMath.curveFor(AudioEnhancePreset.BASS_VAULT).bandsDb[0] > 3f)
        assertTrue(AudioEnhanceMath.curveFor(AudioEnhancePreset.NIGHT_LISTENING).loudnessGainDb >= 2f)
    }

    @Test
    fun clampHandlesOutOfRangeAndNaN() {
        val wild = AudioEnhanceConfig(
            enabled = true,
            preset = AudioEnhancePreset.CUSTOM,
            bandLevelsDb = listOf(99f, -99f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 3f),
            bassBoostStrength = 5f,
            loudnessGainDb = 99f
        )
        val c = AudioEnhanceMath.clamp(wild)
        assertEquals(listOf(8f, -8f, 0f, 8f, -8f), c.bandLevelsDb)
        assertEquals(0.75f, c.bassBoostStrength, eps)
        assertEquals(4f, c.loudnessGainDb, eps)

        val nan = AudioEnhanceMath.clamp(
            AudioEnhanceConfig(true, AudioEnhancePreset.CUSTOM, listOf(1f), Float.NaN, Float.NaN)
        )
        assertEquals(listOf(1f, 0f, 0f, 0f, 0f), nan.bandLevelsDb)
        assertEquals(0f, nan.bassBoostStrength, eps)
        assertEquals(0f, nan.loudnessGainDb, eps)

        val negative = AudioEnhanceMath.clamp(
            AudioEnhanceConfig(true, AudioEnhancePreset.CUSTOM, emptyList(), -3f, -10f)
        )
        assertEquals(List(5) { 0f }, negative.bandLevelsDb)
        assertEquals(0f, negative.bassBoostStrength, eps)
        assertEquals(0f, negative.loudnessGainDb, eps)
    }

    @Test
    fun millibelAndStrengthConversionIsAccurate() {
        assertEquals(0, AudioEnhanceMath.dbToMillibels(0f))
        assertEquals(350, AudioEnhanceMath.dbToMillibels(3.5f))
        assertEquals(-300, AudioEnhanceMath.dbToMillibels(-3f))
        assertEquals(800, AudioEnhanceMath.dbToMillibels(8f))
        assertEquals(-800, AudioEnhanceMath.dbToMillibels(-8f))
        assertEquals(0, AudioEnhanceMath.dbToMillibels(Float.NaN))
        assertEquals(2.5f, AudioEnhanceMath.millibelsToDb(250), eps)
        assertEquals(0, AudioEnhanceMath.bassBoostToStrength(0f))
        assertEquals(650, AudioEnhanceMath.bassBoostToStrength(0.65f))
        assertEquals(750, AudioEnhanceMath.bassBoostToStrength(0.75f))
        assertEquals(1000, AudioEnhanceMath.bassBoostToStrength(4f))
        assertEquals(0, AudioEnhanceMath.bassBoostToStrength(Float.NaN))
        // Every preset band converts to at most ±800 mB.
        for (p in AudioEnhancePreset.entries) {
            AudioEnhanceMath.curveFor(p).bandsDb.forEach {
                assertTrue(AudioEnhanceMath.dbToMillibels(it) in -800..800)
            }
        }
    }

    @Test
    fun flatAndDisabledAreZeroGainIdentity() {
        val flat = AudioEnhanceMath.resolve(
            AudioEnhanceConfig(true, AudioEnhancePreset.FLAT, listOf(5f, 5f, 5f, 5f, 5f), 0.7f, 3f)
        )
        assertTrue(AudioEnhanceMath.isIdentity(flat))
        assertEquals(List(5) { 0f }, flat.bandsDb)

        val disabled = AudioEnhanceMath.resolve(
            AudioEnhanceConfig(false, AudioEnhancePreset.BASS_VAULT, listOf(6f, 6f, 6f, 6f, 6f), 0.7f, 3f)
        )
        assertTrue(AudioEnhanceMath.isIdentity(disabled))
        assertEquals(0f, disabled.bassBoostStrength, eps)
        assertEquals(0f, disabled.loudnessGainDb, eps)

        val enabledBass = AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(AudioEnhancePreset.BASS_VAULT))
        assertFalse(AudioEnhanceMath.isIdentity(enabledBass))
    }

    @Test
    fun customUsesUserBandsAndNamedPresetsUseTheirCurve() {
        val custom = AudioEnhanceMath.resolve(
            AudioEnhanceConfig(true, AudioEnhancePreset.CUSTOM, listOf(2f, -2f, 1f, 0f, 4f), 0.5f, 2f)
        )
        assertEquals(listOf(2f, -2f, 1f, 0f, 4f), custom.bandsDb)
        assertEquals(0.5f, custom.bassBoostStrength, eps)

        val studio = AudioEnhanceMath.resolve(
            AudioEnhanceConfig(true, AudioEnhancePreset.STUDIO_CLARITY, listOf(7f, 7f, 7f, 7f, 7f), 0.7f, 4f)
        )
        assertEquals(AudioEnhanceMath.curveFor(AudioEnhancePreset.STUDIO_CLARITY).bandsDb, studio.bandsDb)
    }

    @Test
    fun deviceBandMappingInterpolatesAndClamps() {
        val bands = listOf(-8f, -4f, 0f, 4f, 8f)
        val same = AudioEnhanceMath.mapBandsToDevice(bands, AudioEnhanceMath.BAND_FREQUENCIES_HZ)
        same.forEachIndexed { i, v -> assertEquals(bands[i], v, 1e-3f) }

        val mapped = AudioEnhanceMath.mapBandsToDevice(bands, listOf(30f, 150f, 1000f, 5000f, 16000f))
        assertEquals(5, mapped.size)
        assertEquals(-8f, mapped[0], eps)
        assertEquals(8f, mapped[4], eps)
        assertTrue(mapped[1] in -8f..-4f)
        mapped.forEach { assertTrue(it in -8f..8f) }

        val wild = AudioEnhanceMath.mapBandsToDevice(listOf(99f, 99f, 99f, 99f, 99f), listOf(100f, Float.NaN))
        assertEquals(8f, wild[0], eps)
        assertEquals(0f, wild[1], eps)
    }

    @Test
    fun invalidSessionsAreSafeNoOps() {
        val engine = AudioEnhancerEngine()
        assertFalse(engine.isHardwareAttached)
        assertFalse(engine.attachToSession(0))
        assertFalse(engine.isHardwareAttached)
        assertFalse(engine.attachToSession(-1))
        assertFalse(engine.isHardwareAttached)
        assertEquals(0, engine.attachedSession)

        // Applying while detached never throws and still stores the clamped config.
        val stored = engine.apply(
            AudioEnhanceConfig(true, AudioEnhancePreset.CUSTOM, listOf(50f, 0f, 0f, 0f, -50f), 9f, 9f)
        )
        assertEquals(listOf(8f, 0f, 0f, 0f, -8f), stored.bandLevelsDb)
        assertEquals(0.75f, stored.bassBoostStrength, eps)
        assertEquals(4f, stored.loudnessGainDb, eps)
        assertEquals(stored, engine.config)

        engine.release()
        engine.release()
        assertFalse(engine.isHardwareAttached)
    }

    @Test
    fun attachingToUnsupportedEnvironmentNeverCrashes() {
        val engine = AudioEnhancerEngine()
        engine.apply(AudioEnhanceMath.configForPreset(AudioEnhancePreset.CONCERT_HALL))
        // JVM unit-test stubs cannot create real effects; the engine must fail soft.
        val attached = engine.attachToSession(42)
        assertEquals(attached, engine.isHardwareAttached)
        engine.apply(AudioEnhanceConfig(enabled = false))
        engine.release()
        assertFalse(engine.isHardwareAttached)
    }

    @Test
    fun dynamicsProcessingPlanUsesHeadroomBassShapeAndLimiterCeiling() {
        val bass = DynamicsProcessingMath.plan(
            AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(AudioEnhancePreset.BASS_VAULT))
        )
        assertTrue(bass.active)
        assertTrue("input gain must add headroom", bass.inputGainDb in -3f..-2f)
        assertEquals(listOf(45f, 90f, 180f, 1000f, 8000f), DynamicsProcessingMath.PRE_EQ_CUTOFFS_HZ)
        assertEquals(5, bass.preEqGainsDb.size)
        bass.preEqGainsDb.forEach { assertTrue(it in -12f..12f) }
        assertTrue("bass shape lifts the lowest band most", bass.preEqGainsDb[0] > bass.preEqGainsDb[3])
        assertTrue(bass.limiterThresholdDb in -1.0f..-0.5f)

        // Every preset plan stays bounded.
        for (preset in AudioEnhancePreset.entries) {
            val plan = DynamicsProcessingMath.plan(AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(preset)))
            assertTrue(plan.inputGainDb <= 0f)
            plan.preEqGainsDb.forEach { assertTrue(!it.isNaN() && it in -12f..12f) }
        }
    }

    @Test
    fun dynamicsProcessingPlanIsBypassedForFlatAndDisabled() {
        val flat = DynamicsProcessingMath.plan(
            AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(AudioEnhancePreset.FLAT, enabled = true))
        )
        assertFalse(flat.active)
        assertEquals(0f, flat.inputGainDb, eps)
        assertEquals(List(5) { 0f }, flat.preEqGainsDb)

        val disabled = DynamicsProcessingMath.plan(
            AudioEnhanceMath.resolve(AudioEnhanceMath.configForPreset(AudioEnhancePreset.CONCERT_HALL, enabled = false))
        )
        assertFalse(disabled.active)
    }

    @Test
    fun dynamicsProcessingMbcBandsAreConfiguredEnabledAndOrdered() {
        assertEquals(3, DynamicsProcessingMath.MBC_CUTOFFS_HZ.size)
        assertTrue(DynamicsProcessingMath.MBC_CUTOFFS_HZ.zipWithNext().all { (a, b) -> a < b })
        assertEquals(0, DynamicsProcessingMath.LIMITER_LINK_GROUP)
        assertTrue(DynamicsProcessingMath.LIMITER_RATIO in 10f..20f)
    }

    @Test
    fun resetTargetIsFlatPreset() {
        val reset = AudioEnhanceMath.configForPreset(AudioEnhancePreset.FLAT, enabled = true)
        assertEquals(AudioEnhancePreset.FLAT, reset.preset)
        assertTrue(reset.enabled)
        assertTrue(AudioEnhanceMath.isIdentity(AudioEnhanceMath.resolve(reset)))
    }

    @Test
    fun reattachingToSameInvalidOrUnsupportedSessionStaysSafe() {
        val engine = AudioEnhancerEngine()
        engine.attachToSession(7)
        engine.attachToSession(7)
        assertEquals(engine.isHardwareAttached, engine.attachedSession == 7)
        engine.release()
        assertEquals(0, engine.attachedSession)
        assertFalse(engine.isDynamicsProcessingActive)
    }
}
