package com.vibevault.app

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import com.vibevault.app.feature.search.SearchCache
import com.vibevault.app.feature.search.SearchRankingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edge cases for SearchRankingEngine, SearchCache, and PlaylistQueueCoordinator. */
class SearchAndPlaylistEdgeCasesTest {

    private fun t(
        id: String,
        title: String,
        artist: String,
        hasVideo: Boolean = true,
        liked: Boolean = false,
        plays: Int = 0,
        genre: String? = null,
        art: String? = null
    ) = Track(
        id = "yt:$id", source = TrackSource.YOUTUBE, externalId = id, title = title, artist = artist,
        hasVideo = hasVideo, isLiked = liked, playCount = plays, genre = genre, artworkUrl = art
    )

    // ---------- SearchRankingEngine ----------

    @Test
    fun rankAndFilter_emptyOrWhitespaceQueryReturnsNoResults() {
        val results = listOf(t("1", "Midnight City", "M83"))
        for (q in listOf("", "   ", "\t\n")) {
            for (f in SearchFilter.entries) {
                assertTrue(SearchRankingEngine.rankAndFilter(q, f, results, results).isEmpty())
            }
        }
    }

    @Test
    fun rankAndFilter_specialCharactersAndInjectionStringsAreTreatedAsLiterals() {
        val results = listOf(t("1", "Midnight City", "M83"), t("2", "Starboy", "The Weeknd"))
        val injections = listOf("\" OR 1=1 --", "'; DROP TABLE tracks; --", "NEAR(a b)", "*", "%_%", "<script>")
        for (q in injections) {
            val out = SearchRankingEngine.rankAndFilter(q, SearchFilter.ALL, results)
            assertEquals(2, out.size) // never crashes, never drops candidates
        }
        val literal = SearchRankingEngine.rankAndFilter("starboy", SearchFilter.ALL, results)
        assertEquals("yt:2", literal.first().id)
    }

    @Test
    fun rankAndFilter_isCaseAndWhitespaceInsensitive() {
        val results = listOf(t("1", "Other", "Someone"), t("2", "Midnight City", "M83"))
        val out = SearchRankingEngine.rankAndFilter("   MIDNIGHT    city ", SearchFilter.ALL, results)
        assertEquals("yt:2", out.first().id)
    }

    @Test
    fun rankAndFilter_videosFilterDropsNonVideoTracks() {
        val audioOnly = t("a", "Song Audio", "Artist", hasVideo = false)
        val video = t("v", "Song Video", "Artist", hasVideo = true)
        val videos = SearchRankingEngine.rankAndFilter("song", SearchFilter.VIDEOS, listOf(audioOnly, video))
        assertEquals(listOf("yt:v"), videos.map { it.id })
        val all = SearchRankingEngine.rankAndFilter("song", SearchFilter.ALL, listOf(audioOnly, video))
        assertEquals(2, all.size)
    }

    @Test
    fun rankAndFilter_artistsFilterRanksArtistMatchAboveTitleMatch() {
        val titleMatch = t("1", "M83 Tribute Mix", "Cover Band")
        val artistMatch = t("2", "Midnight City", "M83")
        for (f in listOf(SearchFilter.ARTISTS, SearchFilter.SONGS, SearchFilter.ALL)) {
            val out = SearchRankingEngine.rankAndFilter("M83", f, listOf(titleMatch, artistMatch))
            assertEquals("filter $f", "yt:2", out.first().id)
        }
    }

    @Test
    fun rankAndFilter_songsFilterBoostsOfficialAudioAndLyricsOverVideoVersion() {
        val video = t("v", "Levitating (Official Music Video)", "Dua Lipa")
        val audio = t("a", "Levitating (Official Audio)", "Dua Lipa")
        val songs = SearchRankingEngine.rankAndFilter("Levitating", SearchFilter.SONGS, listOf(video, audio))
        assertEquals("yt:a", songs.first().id)
        val videos = SearchRankingEngine.rankAndFilter("Levitating", SearchFilter.VIDEOS, listOf(audio, video))
        assertEquals("yt:v", videos.first().id)
    }

    @Test
    fun rankAndFilter_mergesSavedVaultTracksAndDeduplicatesKeepingLikedAndPlayCount() {
        val online = t("1", "Midnight City", "M83", art = null)
        val saved = t("1", "Midnight City", "M83", liked = true, plays = 7, art = "https://art")
        val savedOnly = t("2", "Midnight City Remix", "M83")
        val out = SearchRankingEngine.rankAndFilter("midnight", SearchFilter.ALL, listOf(online), listOf(saved, savedOnly))
        assertEquals(2, out.size)
        val merged = out.first { it.id == "yt:1" }
        assertTrue(merged.isLiked)
        assertEquals(7, merged.playCount)
        assertEquals("https://art", merged.artworkUrl)
    }

    @Test
    fun rankAndFilter_tiesBreakByPlayCountThenTitle() {
        val low = t("1", "Zeta Song", "X", plays = 1)
        val high = t("2", "Alpha Song", "X", plays = 9)
        val out = SearchRankingEngine.rankAndFilter("song", SearchFilter.ALL, listOf(low, high))
        assertEquals(listOf("yt:2", "yt:1"), out.map { it.id })
    }

    @Test
    fun buildSafeFtsQuery_handlesInjectionOperatorsUnicodeAndTokenCap() {
        assertEquals("drop* table* tracks*", SearchRankingEngine.buildSafeFtsQuery("'; DROP TABLE tracks; --"))
        assertEquals("rock* roll*", SearchRankingEngine.buildSafeFtsQuery("rock AND roll OR NOT NEAR"))
        assertEquals("", SearchRankingEngine.buildSafeFtsQuery("AND or Not"))
        assertEquals("beyoncé* 東京*", SearchRankingEngine.buildSafeFtsQuery("Beyoncé 東京"))
        assertEquals("a* b* c* d* e* f*", SearchRankingEngine.buildSafeFtsQuery("a b c d e f g h"))
        assertEquals("", SearchRankingEngine.buildSafeFtsQuery(""))
    }

    @Test
    fun buildSuggestions_emptyQueryReturnsRecentQueriesDeduplicatedAndLimited() {
        val out = SearchRankingEngine.buildSuggestions(
            query = "  ",
            recentQueries = listOf(" jazz ", "", "lofi", "jazz", "rock", "pop"),
            catalogTracks = listOf(t("1", "Catalog Song", "Someone")),
            limit = 3
        )
        // limit applies before de-duplication: first 3 recent entries are jazz, lofi, jazz
        assertEquals(listOf("jazz", "lofi"), out)
    }

    @Test
    fun buildSuggestions_matchesTitlesAndArtistsWithoutDuplicatesAndRespectsLimit() {
        val catalog = listOf(
            t("1", "Midnight City", "M83"),
            t("2", "Midnight City", "M83"),
            t("3", "Outro", "Midnight Kids"),
            t("4", "Unrelated", "Nobody")
        )
        val out = SearchRankingEngine.buildSuggestions("midnight", listOf("Midnight drive"), catalog, limit = 8)
        assertEquals("Midnight drive", out.first())
        assertEquals(1, out.count { it == "Midnight City" })
        assertFalse("M83" in out) // artist does not contain the query
        assertTrue("Midnight Kids" in out)
        assertFalse("Unrelated" in out)

        val limited = SearchRankingEngine.buildSuggestions("midnight", listOf("Midnight drive"), catalog, limit = 2)
        assertEquals(2, limited.size)

        assertTrue(SearchRankingEngine.buildSuggestions("zzz", listOf("jazz"), catalog).isEmpty())
    }

    // ---------- SearchCache ----------

    @Test
    fun searchCache_normalizesQueryCaseAndWhitespaceAndSeparatesFilters() {
        val cache = SearchCache()
        val a = listOf(t("1", "A", "X"))
        cache.put(" Daft Punk ", SearchFilter.ALL, a)
        assertEquals(a, cache.get("daft punk", SearchFilter.ALL))
        assertEquals(a, cache.get("DAFT   PUNK".replace("   ", " "), SearchFilter.ALL))
        assertNull(cache.get("daft punk", SearchFilter.VIDEOS))
        assertEquals(1, cache.size())
    }

    @Test
    fun searchCache_ignoresBlankQueries() {
        val cache = SearchCache()
        cache.put("", SearchFilter.ALL, listOf(t("1", "A", "X")))
        cache.put("   ", SearchFilter.ALL, listOf(t("1", "A", "X")))
        assertEquals(0, cache.size())
        assertNull(cache.get("", SearchFilter.ALL))
    }

    @Test
    fun searchCache_evictsLeastRecentlyUsedEntry() {
        val cache = SearchCache(maxEntries = 2, ttlMs = 60_000L, clock = { 0L })
        val x = listOf(t("1", "A", "X"))
        cache.put("one", SearchFilter.ALL, x)
        cache.put("two", SearchFilter.ALL, x)
        assertEquals(x, cache.get("one", SearchFilter.ALL)) // touch "one" so "two" becomes eldest
        cache.put("three", SearchFilter.ALL, x)
        assertEquals(2, cache.size())
        assertNull(cache.get("two", SearchFilter.ALL))
        assertEquals(x, cache.get("one", SearchFilter.ALL))
        assertEquals(x, cache.get("three", SearchFilter.ALL))
    }

    @Test
    fun searchCache_ttlBoundaryIsInclusiveAndExpiredEntryIsRemoved() {
        var now = 0L
        val cache = SearchCache(maxEntries = 5, ttlMs = 1_000L, clock = { now })
        cache.put("q", SearchFilter.SONGS, listOf(t("1", "A", "X")))
        now = 1_000L
        assertEquals(1, cache.get("q", SearchFilter.SONGS)?.size) // exactly at TTL still valid
        now = 1_001L
        assertNull(cache.get("q", SearchFilter.SONGS))
        assertEquals(0, cache.size())
    }

    @Test
    fun searchCache_reputRefreshesTtlAndClearEmptiesCache() {
        var now = 0L
        val cache = SearchCache(maxEntries = 5, ttlMs = 1_000L, clock = { now })
        val x = listOf(t("1", "A", "X"))
        cache.put("q", SearchFilter.ALL, x)
        now = 900L
        cache.put("q", SearchFilter.ALL, x)
        now = 1_800L
        assertEquals(x, cache.get("q", SearchFilter.ALL))
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("q", SearchFilter.ALL))
    }

    // ---------- PlaylistQueueCoordinator ----------

    @Test
    fun validatePlaylistName_boundaryLengthsAndWhitespaceOnly() {
        val max = PlaylistQueueCoordinator.MAX_PLAYLIST_NAME_LENGTH
        assertTrue(PlaylistQueueCoordinator.validatePlaylistName("A".repeat(max)) is PlaylistQueueCoordinator.ValidationResult.Valid)
        assertTrue(PlaylistQueueCoordinator.validatePlaylistName("A".repeat(max + 1)) is PlaylistQueueCoordinator.ValidationResult.Invalid)
        assertTrue(PlaylistQueueCoordinator.validatePlaylistName("") is PlaylistQueueCoordinator.ValidationResult.Invalid)
        assertTrue(PlaylistQueueCoordinator.validatePlaylistName("\t\n ") is PlaylistQueueCoordinator.ValidationResult.Invalid)
        // 61 raw chars that collapse to <= 60 after whitespace normalization are accepted
        val collapsed = PlaylistQueueCoordinator.validatePlaylistName("A".repeat(30) + "   " + "B".repeat(28))
        assertEquals(PlaylistQueueCoordinator.ValidationResult.Valid("A".repeat(30) + " " + "B".repeat(28)), collapsed)
        assertEquals(PlaylistQueueCoordinator.ValidationResult.Valid("Émoji 🎧 Vault"),
            PlaylistQueueCoordinator.validatePlaylistName("  Émoji   🎧 Vault "))
    }

    @Test
    fun reorderTracks_movesBackwardForwardAndToEnds() {
        val list = listOf(t("1", "1", "a"), t("2", "2", "a"), t("3", "3", "a"), t("4", "4", "a"))
        assertEquals(listOf("yt:4", "yt:1", "yt:2", "yt:3"), PlaylistQueueCoordinator.reorderTracks(list, 3, 0).map { it.id })
        assertEquals(listOf("yt:2", "yt:3", "yt:1", "yt:4"), PlaylistQueueCoordinator.reorderTracks(list, 0, 2).map { it.id })
        assertEquals(listOf("yt:1", "yt:3", "yt:2", "yt:4"), PlaylistQueueCoordinator.reorderTracks(list, 1, 2).map { it.id })
        assertEquals(list, PlaylistQueueCoordinator.reorderTracks(list, 2, 2))
        assertEquals(list, PlaylistQueueCoordinator.reorderTracks(list, 4, 0))
        assertEquals(list, PlaylistQueueCoordinator.reorderTracks(list, 0, -1))
        val single = list.take(1)
        assertEquals(single, PlaylistQueueCoordinator.reorderTracks(single, 0, 0))
        assertEquals(emptyList<Track>(), PlaylistQueueCoordinator.reorderTracks(emptyList(), 0, 1))
    }

    @Test
    fun filterNewTracksForPlaylist_handlesEmptyInputsAndPreservesIncomingOrder() {
        val a = t("1", "1", "a"); val b = t("2", "2", "a"); val c = t("3", "3", "a")
        assertEquals(emptyList<Track>(), PlaylistQueueCoordinator.filterNewTracksForPlaylist(listOf(a), emptyList()))
        assertEquals(listOf(b, c), PlaylistQueueCoordinator.filterNewTracksForPlaylist(emptyList(), listOf(b, c, b)))
        assertEquals(listOf(c, b), PlaylistQueueCoordinator.filterNewTracksForPlaylist(listOf(a), listOf(c, a, b, c)))
        assertEquals(emptyList<Track>(), PlaylistQueueCoordinator.filterNewTracksForPlaylist(listOf(a, b), listOf(b, a)))
    }

    @Test
    fun planTransition_fromNothingIsATrackChangeOnVisibleSurface() {
        val plan = PlaylistQueueCoordinator.planTransition(null, t("1", "1", "a"))
        assertNull(plan.outgoingTrackId)
        assertEquals("yt:1", plan.incomingTrackId)
        assertTrue(plan.isTrackChange)
        assertTrue(plan.requiresVisibleVideoSurface)
    }
}
