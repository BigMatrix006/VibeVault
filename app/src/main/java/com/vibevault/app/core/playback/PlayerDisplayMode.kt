package com.vibevault.app.core.playback

/**
 * Visual presentation of the single persistent YouTube player surface.
 * - [MINI]: compliant >=200x200dp docked PiP mini-player above the bottom navigation.
 * - [NOW_PLAYING]: the Now Playing sheet with the 16:9 video card, metadata and controls.
 * - [FULLSCREEN_VIDEO]: the music video fills the entire display edge-to-edge on a pure black canvas.
 */
enum class PlayerDisplayMode {
    MINI,
    NOW_PLAYING,
    FULLSCREEN_VIDEO;

    val isExpanded: Boolean get() = this != MINI
    val isFullScreenVideo: Boolean get() = this == FULLSCREEN_VIDEO
}

/**
 * Pure, deterministic transitions between [PlayerDisplayMode]s. Display-mode changes only move or
 * resize the persistent player container; they never touch the current track or playback state.
 */
object PlayerDisplayModeTransitions {

    /** Tapping a music video (Home, Search, Vault, Up Next...) opens the full-screen music video. */
    fun onTrackSelected(): PlayerDisplayMode = PlayerDisplayMode.FULLSCREEN_VIDEO

    /** Expanding the mini-player opens the Now Playing sheet. */
    fun onExpandMini(): PlayerDisplayMode = PlayerDisplayMode.NOW_PLAYING

    /** The Full-Screen expand button on the Now Playing video card. */
    fun onEnterFullScreen(): PlayerDisplayMode = PlayerDisplayMode.FULLSCREEN_VIDEO

    /** Exit Full-Screen / Minimize returns to the Now Playing sheet. */
    fun onExitFullScreen(): PlayerDisplayMode = PlayerDisplayMode.NOW_PLAYING

    /** Up Next from full-screen lands on Now Playing, where the queue sheet opens above it. */
    fun onOpenQueueFromFullScreen(): PlayerDisplayMode = PlayerDisplayMode.NOW_PLAYING

    /** Minimizing Now Playing collapses to the mini-player. */
    fun onCollapseNowPlaying(): PlayerDisplayMode = PlayerDisplayMode.MINI

    /**
     * System Back: FULLSCREEN_VIDEO -> NOW_PLAYING -> MINI.
     * Returns null when the player does not consume Back (mini-player), so normal navigation applies.
     */
    fun onBack(mode: PlayerDisplayMode): PlayerDisplayMode? = when (mode) {
        PlayerDisplayMode.FULLSCREEN_VIDEO -> PlayerDisplayMode.NOW_PLAYING
        PlayerDisplayMode.NOW_PLAYING -> PlayerDisplayMode.MINI
        PlayerDisplayMode.MINI -> null
    }

    /** A dismissed player (no current track) always resets to the mini-player presentation. */
    fun onPlayerDismissed(): PlayerDisplayMode = PlayerDisplayMode.MINI
}
