package com.vibevault.app.feature.playlists

import com.vibevault.app.core.model.Track

/**
 * Pure domain rules for Mood Vault playlists, drag-to-reorder math, and Play Store–compliant
 * YouTube IFrame Player queue transitions.
 */
object PlaylistQueueCoordinator {

    const val MAX_PLAYLIST_NAME_LENGTH = 60

    sealed class ValidationResult {
        data class Valid(val sanitizedName: String) : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    data class QueueTransitionPlan(
        val outgoingTrackId: String?,
        val incomingTrackId: String,
        val requiresVisibleVideoSurface: Boolean = true,
        val isTrackChange: Boolean = outgoingTrackId != incomingTrackId
    )

    fun validatePlaylistName(rawName: String): ValidationResult {
        val trimmed = rawName.trim().replace(Regex("\\s+"), " ")
        return when {
            trimmed.isEmpty() -> ValidationResult.Invalid("Vault name cannot be empty")
            trimmed.length > MAX_PLAYLIST_NAME_LENGTH ->
                ValidationResult.Invalid("Vault name must be $MAX_PLAYLIST_NAME_LENGTH characters or fewer")
            else -> ValidationResult.Valid(trimmed)
        }
    }

    /**
     * Reorders tracks safely for drag-and-drop Mood Vaults without out-of-bounds crashes.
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
     * Filters out tracks already present in a Mood Vault when performing batch additions.
     */
    fun filterNewTracksForPlaylist(existing: List<Track>, incoming: List<Track>): List<Track> {
        val existingIds = existing.mapTo(HashSet(existing.size)) { it.id }
        val seenIncoming = HashSet<String>(incoming.size)
        return incoming.filter { it.id !in existingIds && seenIncoming.add(it.id) }
    }

    /**
     * Every YouTube track in VibeVault plays strictly inside the visible official IFrame Player surface.
     */
    fun planTransition(outgoing: Track?, incoming: Track): QueueTransitionPlan =
        QueueTransitionPlan(
            outgoingTrackId = outgoing?.id,
            incomingTrackId = incoming.id,
            requiresVisibleVideoSurface = true,
            isTrackChange = outgoing?.id != incoming.id
        )
}
