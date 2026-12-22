package com.vibevault.app.feature.playlists

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource

/**
 * Pure domain rules for playlists, drag-to-reorder math, and Play Store–compliant
 * cross-source queue handoff between YouTube (visible IFrame surface) and Audius (Media3 audio).
 */
object PlaylistQueueCoordinator {

    const val MAX_PLAYLIST_NAME_LENGTH = 60

    sealed class ValidationResult {
        data class Valid(val sanitizedName: String) : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    enum class PlaybackEngineTarget {
        YOUTUBE_VISIBLE_IFRAME,
        AUDIUS_MEDIA3_BACKGROUND
    }

    data class HandoffPlan(
        val outgoingEngine: PlaybackEngineTarget?,
        val incomingEngine: PlaybackEngineTarget,
        val mustPauseOutgoing: Boolean,
        val requiresVisibleVideoSurface: Boolean,
        val supportsBackgroundAudio: Boolean
    )

    fun validatePlaylistName(rawName: String): ValidationResult {
        val trimmed = rawName.trim().replace(Regex("\\s+"), " ")
        return when {
            trimmed.isEmpty() -> ValidationResult.Invalid("Playlist name cannot be empty")
            trimmed.length > MAX_PLAYLIST_NAME_LENGTH ->
                ValidationResult.Invalid("Playlist name must be $MAX_PLAYLIST_NAME_LENGTH characters or fewer")
            else -> ValidationResult.Valid(trimmed)
        }
    }

    /**
     * Reorders tracks safely for drag-and-drop playlists without out-of-bounds crashes.
     */
    fun reorderTracks(tracks: List<Track>, fromIndex: Int, toIndex: Int): List<Track> {
        if (tracks.size < 2) return tracks
        if (fromIndex !in tracks.indices || toIndex !in tracks.indices || fromIndex == toIndex) {
            return tracks
        }
        val mutable = tracks.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }

    /**
     * Filters out tracks already present in a playlist when performing batch additions.
     */
    fun filterNewTracksForPlaylist(existing: List<Track>, incoming: List<Track>): List<Track> {
        val existingIds = existing.mapTo(HashSet(existing.size)) { it.id }
        val seenIncoming = HashSet<String>(incoming.size)
        return incoming.filter { it.id !in existingIds && seenIncoming.add(it.id) }
    }

    fun engineFor(track: Track): PlaybackEngineTarget = when (track.source) {
        TrackSource.YOUTUBE -> PlaybackEngineTarget.YOUTUBE_VISIBLE_IFRAME
        TrackSource.AUDIUS -> PlaybackEngineTarget.AUDIUS_MEDIA3_BACKGROUND
    }

    fun requiresVisibleVideoSurface(track: Track): Boolean =
        track.source == TrackSource.YOUTUBE

    fun supportsBackgroundAudio(track: Track): Boolean =
        track.source == TrackSource.AUDIUS

    /**
     * Plans a compliant cross-source transition between two tracks in a unified queue.
     */
    fun planTransition(outgoing: Track?, incoming: Track): HandoffPlan {
        val outEngine = outgoing?.let(::engineFor)
        val inEngine = engineFor(incoming)
        return HandoffPlan(
            outgoingEngine = outEngine,
            incomingEngine = inEngine,
            mustPauseOutgoing = outEngine != null && outEngine != inEngine,
            requiresVisibleVideoSurface = requiresVisibleVideoSurface(incoming),
            supportsBackgroundAudio = supportsBackgroundAudio(incoming)
        )
    }
}
