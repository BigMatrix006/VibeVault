package com.vibevault.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vibevault.app.core.model.AmbientLightBucket
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementEngineTier
import com.vibevault.app.core.playback.AmbientLightSmoother
import com.vibevault.app.core.playback.VideoEnhancementShader
import com.vibevault.app.core.playback.VideoEnhancer

/**
 * Current ambient-light sensor reading for adaptive video enhancement.
 */
@Immutable
internal data class AmbientLightState(
    val lux: Float? = null,
    val bucket: AmbientLightBucket? = null,
    val sensorAvailable: Boolean = false
)

/** Returns the active hardware Video Enhancement tier for the running device API level. */
internal fun currentVideoEnhancementTier(): VideoEnhancementEngineTier =
    VideoEnhancer.resolveEngineTier(Build.VERSION.SDK_INT)

/**
 * Applies real-time GPU Video Enhancement v2 to a View rendered inside the Android view hierarchy
 * (the persistent YouTubePlayerView WebView container or the offline TextureView inside the view hierarchy).
 *
 * - API 33+ (Android 13+): single-pass AGSL RuntimeShader via RenderEffect.createRuntimeShaderEffect,
 *   wrapped in try/catch with automatic fallback to ColorMatrixColorFilter if shader compile fails.
 * - API 31-32 (Android 12): RenderEffect.createColorFilterEffect(ColorMatrixColorFilter).
 * - API 26-30 (Android 8-11): hardware layer Paint with ColorMatrixColorFilter.
 * - OFF / neutral / full Compare Original: clears RenderEffect to null (0.0 ms GPU overhead).
 */
internal fun applyVideoEnhancementToView(
    view: View,
    config: VideoEnhancementConfig,
    fullScreen: Boolean,
    ambientLux: Float? = null
) {
    val bypass = VideoEnhancer.shouldBypassRenderEffect(config, fullScreen)
    if (bypass) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(null)
        } else {
            view.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val uniforms = VideoEnhancer.buildUniforms(config, fullScreen, ambientLux)
        val widthPx = view.width.coerceAtLeast(1).toFloat()
        val heightPx = view.height.coerceAtLeast(1).toFloat()
        val agslApplied = try {
            val shader = RuntimeShader(VideoEnhancementShader.AGSL_SOURCE).apply {
                setFloatUniform(VideoEnhancementShader.U_WIDTH, widthPx)
                setFloatUniform(VideoEnhancementShader.U_HEIGHT, heightPx)
                setFloatUniform(VideoEnhancementShader.U_SHARPNESS, uniforms.sharpness)
                setFloatUniform(VideoEnhancementShader.U_FILMIC, uniforms.filmicStrength)
                setFloatUniform(VideoEnhancementShader.U_SHADOW_LIFT, uniforms.shadowLift)
                setFloatUniform(VideoEnhancementShader.U_HIGHLIGHT_ROLLOFF, uniforms.highlightRolloff)
                setFloatUniform(VideoEnhancementShader.U_VIBRANCE, uniforms.vibrance)
                setFloatUniform(VideoEnhancementShader.U_SKIN_PROTECT, uniforms.skinProtect)
                setFloatUniform(VideoEnhancementShader.U_SATURATION, uniforms.saturation)
                setFloatUniform(VideoEnhancementShader.U_BLACK_FLOOR, uniforms.blackFloor)
                setFloatUniform(VideoEnhancementShader.U_DITHER, uniforms.dither)
                setFloatUniform(VideoEnhancementShader.U_WARMTH, uniforms.warmth)
                setFloatUniform(VideoEnhancementShader.U_SPLIT_X, uniforms.splitX)
            }
            view.setRenderEffect(
                RenderEffect.createRuntimeShaderEffect(shader, VideoEnhancementShader.INPUT_SHADER_NAME)
            )
            true
        } catch (_: Throwable) {
            false
        }
        if (agslApplied) return
    }

    val matrix = ColorMatrix(VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        view.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)))
    } else {
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }
}

private fun Context.findHostActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
    return ctx as? Activity
}

/**
 * Zero-permission ambient-light sensor observer (Sensor.TYPE_LIGHT) with EMA smoothing and
 * bucket hysteresis. Automatically unregisters on ON_PAUSE and onDispose, and falls back cleanly
 * when the device has no light sensor.
 */
@Composable
internal fun rememberAmbientLightState(enabled: Boolean): AmbientLightState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val lightSensor = remember(sensorManager) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    }
    val smoother = remember { AmbientLightSmoother() }
    var state by remember(lightSensor) {
        mutableStateOf(AmbientLightState(sensorAvailable = lightSensor != null))
    }

    DisposableEffect(enabled, sensorManager, lightSensor, lifecycleOwner) {
        if (!enabled || sensorManager == null || lightSensor == null) {
            smoother.reset()
            state = AmbientLightState(sensorAvailable = lightSensor != null)
            return@DisposableEffect onDispose {}
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val rawLux = event?.values?.firstOrNull() ?: return
                val updated = smoother.update(rawLux) ?: return
                state = AmbientLightState(
                    lux = updated.first,
                    bucket = updated.second,
                    sensorAvailable = true
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        var registered = false
        fun register() {
            if (!registered) {
                registered = sensorManager.registerListener(
                    listener,
                    lightSensor,
                    SensorManager.SENSOR_DELAY_NORMAL
                )
            }
        }
        fun unregister() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    return state
}

/**
 * Wide Color Gamut window mode: requests ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT while watching
 * enhanced video on a wide-gamut display (never COLOR_MODE_HDR for SDR video), and ALWAYS restores
 * ActivityInfo.COLOR_MODE_DEFAULT on dispose or when leaving the expanded player.
 */
@Composable
internal fun WideColorGamutEffect(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        val applied = if (
            window != null &&
            enabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.resources.configuration.isScreenWideColorGamut
        ) {
            window.colorMode = ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
            true
        } else {
            false
        }
        onDispose {
            if (applied && window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }
}

/**
 * HDR Screen Boost: while [enabled], gently raises this window's brightness to [targetBrightness]
 * (ambient-light adapted when available) and ALWAYS restores BRIGHTNESS_OVERRIDE_NONE when
 * disabled, when leaving the expanded player, or on dispose.
 */
@Composable
internal fun HdrScreenBoostEffect(
    enabled: Boolean,
    targetBrightness: Float = HDR_SCREEN_BRIGHTNESS
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    DisposableEffect(activity, enabled, targetBrightness) {
        val window = activity?.window
        if (window != null && enabled) {
            val attrs = window.attributes
            attrs.screenBrightness = targetBrightness.coerceIn(0.35f, 0.95f)
            window.attributes = attrs
        }
        onDispose {
            if (window != null && enabled) {
                val attrs = window.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = attrs
            }
        }
    }
}

internal const val HDR_SCREEN_BRIGHTNESS = 0.92f
