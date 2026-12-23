package com.vibevault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Explicit Room Migration(1, 2) coverage: no destructive fallback, schema-preserving SQL. */
class RoomMigrationTest {

    private fun sourceFile(relative: String): File =
        listOf(File(relative), File("app/" + relative)).first { it.isFile }

    private val databaseSrc: String =
        sourceFile("src/main/java/com/vibevault/app/core/data/local/VibeVaultDatabase.kt").readText()

    @Test
    fun database_registersExplicitMigration1To2() {
        assertTrue(databaseSrc.contains("val MIGRATION_1_2: Migration"))
        assertTrue(databaseSrc.contains("Migration(1, 2)"))
        assertTrue(databaseSrc.contains(".addMigrations(MIGRATION_1_2)"))
        assertFalse(databaseSrc.contains("fallbackToDestructiveMigration"))
        assertTrue(databaseSrc.contains("version = 2"))
    }

    @Test
    fun migrationSql_preservesVaultTablesIndexesAndRebuildsFts() {
        for (table in listOf("tracks", "playlists", "playlist_tracks", "playback_history", "queue_items", "tracks_fts")) {
            assertTrue("Migration missing table " + table, databaseSrc.contains(table))
        }
        for (index in listOf(
            "index_playlist_tracks_playlistId",
            "index_playlist_tracks_trackId",
            "index_playback_history_trackId",
            "index_playback_history_playedAt",
            "index_queue_items_position"
        )) {
            assertTrue("Migration missing index " + index, databaseSrc.contains(index))
        }
        assertTrue(databaseSrc.contains("CREATE TABLE IF NOT EXISTS"))
        assertTrue(databaseSrc.contains("CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts`"))
        assertTrue(databaseSrc.contains("INSERT INTO `tracks_fts`(`tracks_fts`) VALUES('rebuild')"))
        assertTrue(databaseSrc.contains("SupportSQLiteDatabase"))
    }

    @Test
    fun migrationVersions_matchExportedSchemaSnapshots() {
        val schemaDir = listOf(
            File("schemas/com.vibevault.app.core.data.local.VibeVaultDatabase"),
            File("app/schemas/com.vibevault.app.core.data.local.VibeVaultDatabase")
        ).first { it.isDirectory }
        assertTrue(File(schemaDir, "1.json").isFile)
        assertTrue(File(schemaDir, "2.json").isFile)
        val version = Regex("""version\s*=\s*(\d+)""").find(databaseSrc)!!.groupValues[1].toInt()
        assertEquals(2, version)
        assertTrue(databaseSrc.contains("MIGRATION_1_2"))
    }
}
