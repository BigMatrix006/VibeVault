package com.vibevault.app.ui.theme

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private val paletteColorCache = ConcurrentHashMap<String, Color>()

/**
 * Extracts and caches a vibrant/dominant accent color from track artwork using AndroidX Palette
 * off the main thread, animating smoothly so Now Playing gradients never flash on track switches.
 */
@Composable
fun rememberDynamicTrackColor(
    artworkUrl: String?,
    fallback: Color = VibeColors.Emerald
): State<Color> {
    val context = LocalContext.current
    var targetColor by remember(artworkUrl) {
        mutableStateOf(
            if (artworkUrl != null) paletteColorCache[artworkUrl] ?: fallback else fallback
        )
    }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            targetColor = fallback
            return@LaunchedEffect
        }
        paletteColorCache[artworkUrl]?.let { cached ->
            targetColor = cached
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .allowHardware(false)
                    .size(160)
                    .build()
                val result = loader.execute(request) as? SuccessResult ?: return@runCatching null
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val palette = Palette.from(bitmap).generate()
                val rgb = palette.vibrantSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                rgb?.let { Color(it) }
            }.getOrNull()
        }
        val resolved = extracted ?: fallback
        paletteColorCache[artworkUrl] = resolved
        targetColor = resolved
    }

    return animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 550),
        label = "dynamicTrackColor"
    )
}
