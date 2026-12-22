package com.vibevault.app.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.playback.VideoEnhancer

/**
 * Applies the real-time GPU Video Enhancement to the official [view] (the YouTubePlayerView).
 *
 * - API 31+: hardware RenderEffect color filter on the view (cleared with null when neutral).
 * - API 26-30: hardware layer with a ColorMatrixColorFilter paint (restored to LAYER_TYPE_NONE when neutral).
 *
 * This is an Android compositor transform over the visible player surface only: it never inspects or
 * modifies YouTube's cross-origin IFrame DOM, never extracts streams, and adds no latency.
 */
internal fun applyVideoEnhancementToView(view: View, config: VideoEnhancementConfig, fullScreen: Boolean) {
    val neutral = !VideoEnhancer.isEffectivelyActive(config, fullScreen) ||
        VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen).contentEquals(IDENTITY_MATRIX)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (neutral) {
            view.setRenderEffect(null)
        } else {
            val matrix = ColorMatrix(VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen))
            view.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)))
        }
    } else {
        if (neutral) {
            view.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix(VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen)))
            }
            view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
        }
    }
}

private val IDENTITY_MATRIX = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f
)

/**
 * HDR Screen Boost: while [enabled], gently raises this window's brightness to [HDR_SCREEN_BRIGHTNESS]
 * and ALWAYS restores BRIGHTNESS_OVERRIDE_NONE when disabled, when leaving the expanded player, or on dispose.
 */
@Composable
internal fun HdrScreenBoostEffect(enabled: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) {
        var ctx: android.content.Context? = context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        ctx as? android.app.Activity
    }
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        if (window != null && enabled) {
            val attrs = window.attributes
            attrs.screenBrightness = HDR_SCREEN_BRIGHTNESS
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
