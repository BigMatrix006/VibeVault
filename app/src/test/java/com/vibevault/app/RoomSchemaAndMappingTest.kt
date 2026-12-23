package com.vibevault.app

import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.TrackEntity
import com.vibevault.app.core.data.local.toDomain
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Entity/domain mapping round-trips and Room schema snapshot (1.json / 2.json) parity checks. */
class RoomSchemaAndMappingTest {

    private val schemaDir: File = listOf(
        File("schemas/com.vibevault.app.core.data.local.VibeVaultDatabase"),
        File("app/schemas/com.vibevault.app.core.data.local.VibeVaultDatabase")
    ).firstOrNull { it.isDirectory } ?: error("Room schema directory not found")

    private fun schema(name: String): JsonObject =
        Json.parseToJsonElement(File(schemaDir, name).readText()).jsonObject["database"]!!.jsonObject

    private fun entities(db: JsonObject): Map<String, JsonObject> =
        db["entities"]!!.jsonArray.associate { it.jsonObject["tableName"]!!.jsonPrimitive.content to it.jsonObject }

    private fun columns(entity: JsonObject): List<String> =
        entity["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }

    private fun pk(entity: JsonObject): List<String> =
        entity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }

    private fun JsonArray.strings() = map { it.jsonPrimitive.content }

    private fun sourceFile(relative: String): File = listOf(File(relative), File("app/" + relative)).first { it.isFile }

    // ---------- Mapping ----------

    @Test
    fun trackRoundTrip_preservesEveryField() {
        val track = Track(
            id = "yt:abc", source = TrackSource.YOUTUBE, externalId = "abc", title = "Title", artist = "Artist",
            album = "Album", durationMs = 200_000L, artworkUrl = "https://img", hasVideo = true,
            dominantColorArgb = 0xFF1DB954.toInt(), isLiked = true, playCount = 12, lastPlayedAt = 1_700_000_000_000L,
            genre = "Electronic"
        )
        assertEquals(track, track.toEntity().toDomain())
    }

    @Test
    fun trackRoundTrip_handlesNullsEmptyStringsUnicodeAndExtremeDurations() {
        val cases = listOf(
            Track("yt:e", TrackSource.YOUTUBE, "e", "", "", album = null, artworkUrl = null, genre = null),
            Track("yt:u", TrackSource.YOUTUBE, "u", "東京ナイツ 🎧", "Beyoncé & Jay-Z \"Live\"", album = "", genre = "हिन्दी"),
            Track("yt:neg", TrackSource.YOUTUBE, "neg", "Neg", "A", durationMs = -1L),
            Track("yt:max", TrackSource.YOUTUBE, "max", "Max", "A", durationMs = Long.MAX_VALUE, playCount = Int.MAX_VALUE),
            Track("yt:audio", TrackSource.YOUTUBE, "audio", "Audio", "A", hasVideo = false, dominantColorArgb = 0)
        )
        for (t in cases) {
            assertEquals(t.id, t, t.toEntity().toDomain())
        }
    }

    @Test
    fun toDomain_normalizesUnknownSourceStringsToYouTube() {
        val legacy = TrackEntity(id = "yt:x", source = "UNKNOWN", externalId = "x", title = "T", artist = "A")
        assertEquals(TrackSource.YOUTUBE, legacy.toDomain().source)
        assertEquals(TrackSource.YOUTUBE.name, Track("yt:x", TrackSource.YOUTUBE, "x", "T", "A").toEntity().source)
    }

    @Test
    fun entityDefaults_areSafeForNewRows() {
        val t = TrackEntity(id = "yt:d", externalId = "d", title = "T", artist = "A")
        assertFalse(t.isLiked)
        assertEquals(0, t.playCount)
        assertNull(t.lastPlayedAt)
        assertTrue(t.hasVideo)
        assertEquals("YOUTUBE", t.source)

        val p = PlaylistEntity(name = "Mix")
        assertEquals(0L, p.id)
        assertEquals("", p.description)
        assertNull(p.coverUrl)
        assertTrue(p.createdAt > 0 && p.updatedAt > 0)

        val ref = PlaylistTrackCrossRef(playlistId = 1, trackId = "yt:d", position = 0)
        assertTrue(ref.addedAt > 0)
        val q = QueueItemEntity(position = 3, trackId = "yt:d")
        assertEquals(3, q.position)
        val h = PlaybackHistoryEntity(trackId = "yt:d")
        assertEquals(0L, h.id)
        assertEquals(0L, h.listenedMs)
    }

    @Test
    fun trackSource_supportsYouTubeAndOfflineMedia() {
        assertEquals(
            listOf(TrackSource.YOUTUBE, TrackSource.OFFLINE_AUDIO, TrackSource.OFFLINE_VIDEO),
            TrackSource.entries.toList()
        )
    }

    // ---------- Schema snapshots ----------

    @Test
    fun schemaFiles_areValidJsonWithMatchingVersionsAndIdentityHash() {
        val one = schema("1.json")
        val two = schema("2.json")
        assertEquals(1, one["version"]!!.jsonPrimitive.content.toInt())
        assertEquals(2, two["version"]!!.jsonPrimitive.content.toInt())
        val hashOne = one["identityHash"]!!.jsonPrimitive.content
        val hashTwo = two["identityHash"]!!.jsonPrimitive.content
        assertTrue(hashOne.matches(Regex("[0-9a-f]{32}")))
        assertEquals("Both snapshots describe the current pure-YouTube schema", hashOne, hashTwo)
        for (db in listOf(one, two)) {
            val setup = db["setupQueries"]!!.jsonArray.strings().joinToString(" ")
            assertTrue(setup.contains(hashTwo))
        }
    }

    @Test
    fun schemaFiles_containExactlyTheExpectedTablesPrimaryKeysAndColumns() {
        val expectedTables = setOf("tracks", "tracks_fts", "playlists", "playlist_tracks", "playback_history", "queue_items")
        for (name in listOf("1.json", "2.json")) {
            val e = entities(schema(name))
            assertEquals(name, expectedTables, e.keys)

            assertEquals(listOf("id"), pk(e["tracks"]!!))
            assertEquals(
                listOf("id", "source", "externalId", "title", "artist", "album", "durationMs", "artworkUrl", "hasVideo",
                    "dominantColorArgb", "isLiked", "playCount", "lastPlayedAt", "genre"),
                columns(e["tracks"]!!)
            )
            assertEquals(listOf("id"), pk(e["playlists"]!!))
            assertEquals(listOf("id", "name", "description", "coverUrl", "createdAt", "updatedAt"), columns(e["playlists"]!!))
            assertEquals(listOf("playlistId", "trackId"), pk(e["playlist_tracks"]!!))
            assertEquals(listOf("playlistId", "trackId", "position", "addedAt"), columns(e["playlist_tracks"]!!))
            assertEquals(listOf("id"), pk(e["playback_history"]!!))
            assertEquals(listOf("id", "trackId", "playedAt", "listenedMs"), columns(e["playback_history"]!!))
            assertEquals(listOf("position"), pk(e["queue_items"]!!))
            assertEquals(listOf("position", "trackId", "addedAt"), columns(e["queue_items"]!!))
            assertEquals(listOf("title", "artist", "album", "genre"), columns(e["tracks_fts"]!!))
        }
    }

    @Test
    fun schemaFiles_declareExpectedIndicesForeignKeysAndFtsContentTable() {
        for (name in listOf("1.json", "2.json")) {
            val e = entities(schema(name))
            fun indexNames(t: String) = e[t]!!["indices"]?.jsonArray?.map { it.jsonObject["name"]!!.jsonPrimitive.content }.orEmpty()
            assertEquals(setOf("index_playlist_tracks_playlistId", "index_playlist_tracks_trackId"), indexNames("playlist_tracks").toSet())
            assertEquals(setOf("index_playback_history_trackId", "index_playback_history_playedAt"), indexNames("playback_history").toSet())
            assertEquals(setOf("index_queue_items_position"), indexNames("queue_items").toSet())

            val fks = e["playlist_tracks"]!!["foreignKeys"]!!.jsonArray.map { it.jsonObject }
            assertEquals(setOf("playlists", "tracks"), fks.map { it["table"]!!.jsonPrimitive.content }.toSet())
            assertTrue(fks.all { it["onDelete"]!!.jsonPrimitive.content == "CASCADE" })

            val fts = e["tracks_fts"]!!["ftsOptions"]!!.jsonObject
            assertEquals("tracks", fts["contentTable"]!!.jsonPrimitive.content)
            assertTrue(e["tracks_fts"]!!["createSql"]!!.jsonPrimitive.content.contains("FTS4"))
        }
    }

    @Test
    fun schemaFiles_haveZeroLegacyColumnsOrTables() {
        for (name in listOf("1.json", "2.json")) {
            val raw = File(schemaDir, name).readText()
            for (legacy in listOf("audius", "streamUrl", "dsp_presets", "dspPreset", "mediaStore", "downloadUrl")) {
                assertFalse(name + " still references " + legacy, raw.contains(legacy, ignoreCase = true))
            }
        }
    }

    @Test
    fun schemaCreateSql_matchesDeclaredColumns() {
        val e = entities(schema("2.json"))
        for ((table, entity) in e) {
            val sql = entity["createSql"]!!.jsonPrimitive.content
            for (col in columns(entity)) {
                assertTrue(table + " createSql missing column " + col, sql.contains(col))
            }
        }
    }

    @Test
    fun databaseVersion_matchesLatestSchemaSnapshot() {
        val src = sourceFile("src/main/java/com/vibevault/app/core/data/local/VibeVaultDatabase.kt").readText()
        val version = Regex("""version\s*=\s*(\d+)""").find(src)!!.groupValues[1].toInt()
        val latest = schemaDir.listFiles()!!.mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }.max()
        assertEquals(latest, version)
        assertTrue(src.contains("exportSchema = true"))
        assertTrue(src.contains(".addMigrations(MIGRATION_1_2)"))
        assertFalse(src.contains("fallbackToDestructiveMigration"))
    }

    @Test
    fun entityAnnotations_matchSchemaTableNames() {
        val entitiesSrc = sourceFile("src/main/java/com/vibevault/app/core/data/local/Entities.kt").readText()
        val declared = Regex("""@Entity\(\s*(?:tableName\s*=\s*)?"(\w+)"""").findAll(entitiesSrc).map { it.groupValues[1] }.toSet()
        assertEquals(entities(schema("2.json")).keys, declared)
    }
}
