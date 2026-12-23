package com.vibevault.app

import androidx.compose.ui.graphics.Color
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.SearchUiState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.ui.components.formatDurationMs
import com.vibevault.app.ui.theme.VibeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/** Theme palette invariants, contrast checks, duration formatting, and UI/playback state contracts. */
class ThemeAndUiContractsTest {

    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun track(id: String) = Track("yt:" + id, TrackSource.YOUTUBE, id, "T" + id, "A" + id)

    // ---------- Theme ----------

    @Test
    fun brandPalette_usesDarkEmeraldIdentity() {
        assertEquals(Color(0xFF1DB954), VibeColors.Emerald)
        assertEquals(Color(0xFF0B0B0F), VibeColors.ObsidianBg)
        assertTrue("Background must be near-black", luminance(VibeColors.ObsidianBg) < 0.01)
        assertTrue("Emerald glow should be brighter than emerald", luminance(VibeColors.EmeraldGlow) > luminance(VibeColors.Emerald))
    }

    @Test
    fun brandPalette_surfacesStepUpInElevation() {
        val levels = listOf(VibeColors.ObsidianBg, VibeColors.SurfaceLow, VibeColors.SurfaceCard, VibeColors.SurfaceElevated)
        for (i in 0 until levels.size - 1) {
            assertTrue("Surface level " + i + " should be darker than the next", luminance(levels[i]) < luminance(levels[i + 1]))
        }
        assertNotEquals(VibeColors.SurfaceElevated, VibeColors.BorderSubtle)
    }

    @Test
    fun brandPalette_allColorsAreFullyOpaque() {
        val all = listOf(
            VibeColors.ObsidianBg, VibeColors.SurfaceLow, VibeColors.SurfaceCard, VibeColors.SurfaceElevated,
            VibeColors.BorderSubtle, VibeColors.Emerald, VibeColors.EmeraldGlow, VibeColors.YouTubeCrimson,
            VibeColors.VaultViolet, VibeColors.TextPrimary, VibeColors.TextSecondary, VibeColors.TextMuted
        )
        assertTrue(all.all { it.alpha == 1f })
    }

    @Test
    fun textContrast_meetsWcagOnDarkBackgrounds() {
        for (bg in listOf(VibeColors.ObsidianBg, VibeColors.SurfaceLow, VibeColors.SurfaceCard)) {
            assertTrue("Primary text contrast " + contrast(VibeColors.TextPrimary, bg), contrast(VibeColors.TextPrimary, bg) >= 7.0)
            assertTrue("Secondary text contrast " + contrast(VibeColors.TextSecondary, bg), contrast(VibeColors.TextSecondary, bg) >= 4.5)
        }
        assertTrue(contrast(VibeColors.TextMuted, VibeColors.ObsidianBg) >= 3.0)
        assertTrue("Emerald accent must stand out on background", contrast(VibeColors.Emerald, VibeColors.ObsidianBg) >= 4.5)
    }

    @Test
    fun textHierarchy_primaryIsBrighterThanSecondaryThanMuted() {
        assertTrue(luminance(VibeColors.TextPrimary) > luminance(VibeColors.TextSecondary))
        assertTrue(luminance(VibeColors.TextSecondary) > luminance(VibeColors.TextMuted))
    }

    @Test
    fun textMuted_meetsWcagAaOnDarkSurfaces() {
        assertEquals(Color(0xFF8E8EA2), VibeColors.TextMuted)
        for (bg in listOf(VibeColors.ObsidianBg, VibeColors.SurfaceLow, VibeColors.SurfaceCard)) {
            assertTrue(
                "Muted text contrast " + contrast(VibeColors.TextMuted, bg) + " on " + bg,
                contrast(VibeColors.TextMuted, bg) >= 4.5
            )
        }
        assertTrue(
            "Muted text must remain dimmer than secondary text",
            luminance(VibeColors.TextSecondary) > luminance(VibeColors.TextMuted)
        )
    }

    @Test
    fun platinumSlate_meetsWcagAaOnObsidianAndCards() {
        assertEquals(Color(0xFF8A9BB0), VibeColors.PlatinumSlate)
        for (bg in listOf(VibeColors.ObsidianBg, VibeColors.SurfaceLow, VibeColors.SurfaceCard)) {
            assertTrue(
                "PlatinumSlate contrast " + contrast(VibeColors.PlatinumSlate, bg) + " on " + bg,
                contrast(VibeColors.PlatinumSlate, bg) >= 4.5
            )
        }
        assertTrue(luminance(VibeColors.PlatinumBright) > luminance(VibeColors.PlatinumMid))
        assertTrue(luminance(VibeColors.PlatinumMid) > luminance(VibeColors.PlatinumSlate))
    }

    @Test
    fun onSecondary_obsidianOnVaultVioletMeetsWcagAa() {
        val theme = listOf(
            File("src/main/java/com/vibevault/app/ui/theme/Theme.kt"),
            File("app/src/main/java/com/vibevault/app/ui/theme/Theme.kt")
        ).first { it.isFile }.readText()
        assertTrue(theme.contains("onSecondary = VibeColors.ObsidianBg"))
        assertTrue(
            "onSecondary contrast " + contrast(VibeColors.ObsidianBg, VibeColors.VaultViolet),
            contrast(VibeColors.ObsidianBg, VibeColors.VaultViolet) >= 4.5
        )
        assertTrue(luminance(VibeColors.TextPrimary) > luminance(VibeColors.TextSecondary))
        assertTrue(luminance(VibeColors.TextSecondary) > luminance(VibeColors.TextMuted))
    }

    @Test
    fun dynamicPalette_fallsBackForMissingArtworkAndCachesByUrl() {
        val src = listOf(
            File("src/main/java/com/vibevault/app/ui/theme/DynamicPalette.kt"),
            File("app/src/main/java/com/vibevault/app/ui/theme/DynamicPalette.kt")
        ).first { it.isFile }.readText()
        // Blank/null artwork resolves to the caller fallback without touching the network.
        assertTrue(src.contains("if (artworkUrl.isNullOrBlank())"))
        assertTrue(src.contains("artworkUrl != null) paletteColorCache[artworkUrl] ?: fallback else fallback"))
        // Extraction priority: vibrant -> dark vibrant -> dominant -> muted -> fallback.
        val order = listOf("vibrantSwatch", "darkVibrantSwatch", "dominantSwatch", "mutedSwatch").map { src.indexOf(it) }
        assertTrue(order.all { it >= 0 })
        assertEquals(order.sorted(), order)
        assertTrue(src.contains("val resolved = extracted ?: fallback"))
        assertTrue("Palette work must run off the main thread", src.contains("Dispatchers.IO"))
    }

    // ---------- Formatting ----------

    @Test
    fun formatDuration_formatsMinutesAndSeconds() {
        assertEquals("0:00", formatDurationMs(0L))
        assertEquals("0:00", formatDurationMs(-5_000L))
        assertEquals("0:00", formatDurationMs(999L))
        assertEquals("0:01", formatDurationMs(1_000L))
        assertEquals("0:59", formatDurationMs(59_999L))
        assertEquals("1:00", formatDurationMs(60_000L))
        assertEquals("3:20", formatDurationMs(200_000L))
        assertEquals("10:05", formatDurationMs(605_000L))
        assertEquals("59:59", formatDurationMs(3_599_000L))
    }

    @Test
    fun formatDuration_hoursRenderAsTotalMinutes() {
        // Current behaviour: durations over an hour are shown as total minutes (e.g. 62:03), not h:mm:ss.
        assertEquals("62:03", formatDurationMs(3_723_000L))
    }

    // ---------- State contracts ----------

    @Test
    fun playbackState_defaultsAreIdleVideoMode() {
        val s = PlaybackState()
        assertNull(s.currentTrack)
        assertFalse(s.isPlaying)
        assertFalse(s.isBuffering)
        assertEquals(0L, s.positionMs)
        assertEquals(PlaybackMode.VIDEO, s.playbackMode)
        assertFalse(s.shuffleEnabled)
        assertEquals(RepeatMode.OFF, s.repeatMode)
        assertTrue(s.audioLevels.isEmpty())
        assertNull(s.errorMessage)
        assertEquals(16f / 9f, s.videoAspectRatio, 0.0001f)
        assertEquals(listOf(RepeatMode.OFF, RepeatMode.ALL, RepeatMode.ONE), RepeatMode.entries.toList())
    }

    @Test
    fun queueState_navigationFlagsAcrossBounds() {
        val empty = QueueState()
        assertFalse(empty.hasNext)
        assertFalse(empty.hasPrevious)
        assertNull(empty.currentTrack)

        val q = listOf(track("1"), track("2"), track("3"))
        val first = QueueState(q, 0)
        assertTrue(first.hasNext)
        assertFalse(first.hasPrevious)

        val middle = QueueState(q, 1)
        assertTrue(middle.hasNext)
        assertTrue(middle.hasPrevious)
        assertEquals("yt:2", middle.currentTrack?.id)

        val last = QueueState(q, 2)
        assertFalse(last.hasNext)
        assertTrue(last.hasPrevious)

        val invalid = QueueState(q, 7)
        assertNull(invalid.currentTrack)
        assertFalse(invalid.hasNext)
        // Observed edge behaviour: hasPrevious only checks currentIndex > 0, so an out-of-range index reports true.
        assertTrue(invalid.hasPrevious)
        assertNull(invalid.currentTrack)

        val negative = QueueState(q, -1)
        assertFalse(negative.hasNext)
        assertFalse(negative.hasPrevious)
    }

    @Test
    fun searchAndDiscoveryDefaults_areEmptyIdleStates() {
        val s = SearchUiState()
        assertEquals("", s.query)
        assertEquals(SearchFilter.ALL, s.activeFilter)
        assertTrue(s.results.isEmpty() && s.suggestions.isEmpty())
        assertFalse(s.isLoading)
        assertNull(s.error)
        assertEquals(listOf(SearchFilter.ALL, SearchFilter.SONGS, SearchFilter.VIDEOS, SearchFilter.ARTISTS), SearchFilter.entries.toList())

        val d = com.vibevault.app.core.model.DiscoveryUiState()
        assertTrue(d.quickPicks.isEmpty() && d.trendingMusic.isEmpty() && d.smartMixes.isEmpty())
        assertFalse(d.isLoading)
        assertNull(d.error)
    }

    @Test
    fun canonicalIds_areStableAndPrefixed() {
        assertEquals("yt:abc", Track.canonicalId("abc"))
        assertEquals(Track.canonicalId("abc"), Track.canonicalId(TrackSource.YOUTUBE, "abc"))
        assertNotEquals(Track.canonicalId("abc"), Track.canonicalId("abd"))
    }
}
