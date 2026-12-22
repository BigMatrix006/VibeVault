package com.vibevault.app

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.playback.YouTubePlayerBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** State-machine tests for YouTubePlayerBridge driven through its real listener callbacks. */
class YouTubePlayerBridgeStateMachineTest {

    private data class StateEvent(val playing: Boolean, val buffering: Boolean)
    private data class ProgressEvent(val positionMs: Long, val durationMs: Long)

    private val states = mutableListOf<StateEvent>()
    private val progress = mutableListOf<ProgressEvent>()
    private var endedCount = 0
    private val errors = mutableListOf<String>()
    private lateinit var bridge: YouTubePlayerBridge

    @Before
    fun setUp() {
        bridge = YouTubePlayerBridge(
            onStateChanged = { p, b -> states += StateEvent(p, b) },
            onProgressChanged = { pos, dur -> progress += ProgressEvent(pos, dur) },
            onTrackEnded = { endedCount++ },
            onError = { errors += it }
        )
    }

    private fun state(p: YouTubePlayer, s: PlayerConstants.PlayerState) = bridge.listener.onStateChange(p, s)

    @Test
    fun loadBeforeReady_isDeferredAndOnlyLatestPendingVideoLoads() {
        val player = BridgePlayer()
        bridge.loadVideo("first")
        bridge.loadVideo("second")
        assertTrue(player.loaded.isEmpty())
        bridge.listener.onReady(player)
        assertEquals(listOf("second"), player.loaded)

        // Pending video is consumed: a later ready (reattach) must not replay it.
        val again = BridgePlayer()
        bridge.listener.onReady(again)
        assertTrue(again.loaded.isEmpty())
    }

    @Test
    fun loadAfterReady_loadsImmediatelyWithZeroStart() {
        val player = BridgePlayer()
        bridge.listener.onReady(player)
        bridge.loadVideo("abc")
        assertEquals(listOf("abc" to 0f), player.loadedWithStart)
    }

    @Test
    fun rapidTrackSwitching_loadsEachRequestedVideoInOrder() {
        val player = BridgePlayer()
        bridge.listener.onReady(player)
        val ids = (1..25).map { "vid" + it }
        ids.forEach { bridge.loadVideo(it) }
        assertEquals(ids, player.loaded)
    }

    @Test
    fun stateMachine_mapsEveryPlayerStateToPlaybackFlags() {
        val p = BridgePlayer()
        bridge.listener.onReady(p)
        state(p, PlayerConstants.PlayerState.UNSTARTED)
        state(p, PlayerConstants.PlayerState.BUFFERING)
        state(p, PlayerConstants.PlayerState.PLAYING)
        state(p, PlayerConstants.PlayerState.PAUSED)
        state(p, PlayerConstants.PlayerState.VIDEO_CUED)
        state(p, PlayerConstants.PlayerState.UNKNOWN)
        assertEquals(
            listOf(
                StateEvent(false, false),
                StateEvent(false, true),
                StateEvent(true, false),
                StateEvent(false, false),
                StateEvent(false, false)
            ),
            states
        )
        assertEquals(0, endedCount)
    }

    @Test
    fun ended_reportsStoppedThenTrackEndedExactlyOncePerEnd() {
        val p = BridgePlayer()
        bridge.listener.onReady(p)
        state(p, PlayerConstants.PlayerState.PLAYING)
        state(p, PlayerConstants.PlayerState.ENDED)
        assertEquals(StateEvent(false, false), states.last())
        assertEquals(1, endedCount)
        state(p, PlayerConstants.PlayerState.ENDED)
        assertEquals(2, endedCount)
    }

    @Test
    fun progress_convertsSecondsToMsAndUsesLatestDuration() {
        val p = BridgePlayer()
        bridge.listener.onReady(p)
        bridge.listener.onCurrentSecond(p, 4.25f)
        assertEquals(ProgressEvent(4_250L, 0L), progress.last())

        bridge.listener.onVideoDuration(p, 212.5f)
        bridge.listener.onCurrentSecond(p, 10f)
        assertEquals(ProgressEvent(10_000L, 212_500L), progress.last())

        bridge.listener.onVideoDuration(p, 95f)
        bridge.listener.onCurrentSecond(p, 0f)
        assertEquals(ProgressEvent(0L, 95_000L), progress.last())
    }

    @Test
    fun seek_convertsMillisecondsToSeconds() {
        val p = BridgePlayer()
        bridge.seekTo(5_000L) // no player attached: ignored safely
        bridge.listener.onReady(p)
        bridge.seekTo(0L)
        bridge.seekTo(90_500L)
        assertEquals(listOf(0f, 90.5f), p.seeks)
    }

    @Test
    fun playAndPause_areNoOpsWithoutPlayerAndForwardWhenAttached() {
        val p = BridgePlayer()
        bridge.play()
        bridge.pause()
        assertTrue(p.commands.isEmpty())
        bridge.listener.onReady(p)
        bridge.play()
        bridge.pause()
        assertEquals(listOf("play", "pause"), p.commands)
    }

    @Test
    fun errors_areReportedWithFriendlyMessagesAndPlaybackCanRecoverAfterwards() {
        val p = BridgePlayer()
        bridge.listener.onReady(p)
        bridge.listener.onError(p, PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER)
        bridge.listener.onError(p, PlayerConstants.PlayerError.INVALID_PARAMETER_IN_REQUEST)
        bridge.listener.onError(p, PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER)
        assertEquals(3, errors.size)
        assertTrue(errors[0].contains("embedded playback", ignoreCase = true))
        assertTrue(errors[1].contains("Invalid YouTube video ID", ignoreCase = true))
        assertTrue(errors[2].contains("153") || errors[2].contains("Referer", ignoreCase = true))
        bridge.loadVideo("good")
        state(p, PlayerConstants.PlayerState.PLAYING)
        assertEquals(listOf("good"), p.loaded)
        assertEquals(StateEvent(true, false), states.last())
    }

    @Test
    fun detach_preservesCurrentVideoIdSoReattachReloadsActiveTrack() {
        val first = BridgePlayer()
        bridge.listener.onReady(first)
        bridge.loadVideo("activeTrack11")
        assertEquals(listOf("activeTrack11"), first.loaded)

        bridge.detach()
        assertFalse(bridge.isReady)

        val second = BridgePlayer()
        bridge.listener.onReady(second)
        assertTrue(bridge.isReady)
        assertEquals(listOf("activeTrack11"), second.loaded)
    }

    @Test
    fun detach_pausesAndDefersLoadsUntilReattached() {
        val first = BridgePlayer()
        bridge.listener.onReady(first)
        bridge.detach()
        assertEquals(listOf("pause"), first.commands)

        bridge.loadVideo("later")
        bridge.play()
        bridge.seekTo(1_000L)
        assertFalse(first.loaded.contains("later"))
        assertTrue(first.seeks.isEmpty())

        val second = BridgePlayer()
        bridge.listener.onReady(second)
        assertEquals(listOf("later"), second.loaded)
        bridge.play()
        assertEquals(listOf("play"), second.commands)
    }

    @Test
    fun detach_withoutAttachedPlayerIsSafe() {
        bridge.detach()
        bridge.pause()
        val p = BridgePlayer()
        bridge.loadVideo("x")
        bridge.listener.onReady(p)
        assertEquals(listOf("x"), p.loaded)
    }
}

private class BridgePlayer : YouTubePlayer {
    val loadedWithStart = mutableListOf<Pair<String, Float>>()
    val loaded: List<String> get() = loadedWithStart.map { it.first }
    val seeks = mutableListOf<Float>()
    val commands = mutableListOf<String>()

    override fun loadVideo(videoId: String, startSeconds: Float) { loadedWithStart += videoId to startSeconds }
    override fun cueVideo(videoId: String, startSeconds: Float) { commands += "cue" }
    override fun play() { commands += "play" }
    override fun pause() { commands += "pause" }
    override fun nextVideo() {}
    override fun previousVideo() {}
    override fun playVideoAt(index: Int) {}
    override fun setLoop(loop: Boolean) {}
    override fun setShuffle(shuffle: Boolean) {}
    override fun mute() {}
    override fun unMute() {}
    override fun setVolume(volumePercent: Int) {}
    override fun seekTo(time: Float) { seeks += time }
    override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) {}
    override fun isMutedAsync(callback: BooleanProvider) { callback.accept(false) }
    override fun addListener(listener: YouTubePlayerListener): Boolean = true
    override fun removeListener(listener: YouTubePlayerListener): Boolean = true
}
