package com.vibevault.app.core.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import com.vibevault.app.core.model.DspState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Safe wrapper around Android AudioEffect DSP (5-band Equalizer, BassBoost, LoudnessEnhancer)
 * bound to ExoPlayer's audioSessionId for Audius playback.
 * Guardrail: Every native effect call is isolated with runCatching so vendor DSP quirks
 * never crash or interrupt audio playback.
 */
class AudioDspController {

    private val _state = MutableStateFlow(DspState())
    val state: StateFlow<DspState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var boundSessionId: Int = 0

    fun attachToAudioSession(audioSessionId: Int) {
        if (audioSessionId == 0 || audioSessionId == boundSessionId) return
        release()
        boundSessionId = audioSessionId

        val eqResult = runCatching { Equalizer(0, audioSessionId) }
        equalizer = eqResult.getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        loudnessEnhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()

        val supported = equalizer != null || bassBoost != null || loudnessEnhancer != null
        _state.update { it.copy(supported = supported) }
        applyCurrentState()
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        applyCurrentState()
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        _state.update { current ->
            val updated = current.bandLevelsMb.toMutableList()
            if (bandIndex in updated.indices) {
                updated[bandIndex] = levelMb.coerceIn(-1500, 1500)
            }
            current.copy(bandLevelsMb = updated, presetName = "Custom")
        }
        applyCurrentState()
    }

    fun setBassBoost(strength: Int) {
        _state.update { it.copy(bassBoostStrength = strength.coerceIn(0, 1000)) }
        applyCurrentState()
    }

    fun setLoudnessGain(gainMb: Int) {
        _state.update { it.copy(loudnessGainMb = gainMb.coerceIn(0, 1000)) }
        applyCurrentState()
    }

    fun applyPreset(name: String, bandsMb: List<Int>, bassStrength: Int = 0, loudnessMb: Int = 0) {
        _state.update {
            it.copy(
                presetName = name,
                bandLevelsMb = bandsMb.take(5).ifEmpty { List(5) { 0 } },
                bassBoostStrength = bassStrength.coerceIn(0, 1000),
                loudnessGainMb = loudnessMb.coerceIn(0, 1000)
            )
        }
        applyCurrentState()
    }

    private fun applyCurrentState() {
        val current = _state.value
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = current.enabled
                val bandCount = eq.numberOfBands.toInt().coerceAtMost(current.bandLevelsMb.size)
                val range = eq.bandLevelRange
                for (i in 0 until bandCount) {
                    val clamped = current.bandLevelsMb[i].coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(i.toShort(), clamped.toShort())
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = current.enabled && current.bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(current.bassBoostStrength.toShort())
                }
            }
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.enabled = current.enabled && current.loudnessGainMb > 0
                le.setTargetGain(current.loudnessGainMb)
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        boundSessionId = 0
    }
}
