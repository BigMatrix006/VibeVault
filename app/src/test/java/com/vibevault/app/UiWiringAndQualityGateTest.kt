package com.vibevault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * JVM quality-gate test for Big's Hard Quality Gate: programmatically scans app/src/main
 * for stubs, empty action lambdas, Audius/Media3 leftovers, and verifies every Compose
 * screen/sheet/overlay callback parameter is actually invoked by real UI controls and
 * wired from VibeVaultApp.
 */
class UiWiringAndQualityGateTest {

    private val mainSrc: File = listOf(
        File("src/main"),
        File("app/src/main"),
        File("../app/src/main")
    ).firstOrNull { it.isDirectory } ?: error("Could not locate app/src/main from " + File(".").absolutePath)

    private val sourceFiles: List<File> = mainSrc.walkTopDown()
        .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
        .toList()

    private fun kotlinFiles(): List<File> = sourceFiles.filter { it.extension == "kt" }

    private fun uiFile(relative: String): File {
        val f = File(mainSrc, "java/com/vibevault/app/ui/" + relative)
        assertTrue("Missing UI file " + relative, f.isFile)
        return f
    }

    private fun scan(pattern: Regex): List<String> = sourceFiles.flatMap { file ->
        file.readLines().mapIndexedNotNull { idx, line ->
            if (pattern.containsMatchIn(line)) file.relativeTo(mainSrc).path + ":" + (idx + 1) + ": " + line.trim() else null
        }
    }

    @Test
    fun mainSourcesArePresent() {
        assertTrue("Expected Kotlin sources under app/src/main", kotlinFiles().size >= 20)
    }

    @Test
    fun zeroTodoFixmeOrNotImplementedStubs() {
        val hits = scan(Regex("""\bTODO\b|\bFIXME\b|NotImplementedError|TODO\("""))
        assertEquals("Found stub markers: " + hits, emptyList<String>(), hits)
    }

    @Test
    fun zeroEmptyActionLambdas() {
        val hits = scan(
            Regex(
                """(on[A-Z]\w*|onClick)\s*=\s*\{\s*(?:_\s*->\s*)?\}""" +
                    """|\.clickable\s*(?:\([^)]*\))?\s*\{\s*\}""" +
                    """|\b(?:Button|IconButton|TextButton|OutlinedButton|FilledTonalButton)\s*\(\s*onClick\s*=\s*\{\s*\}"""
            )
        )
        assertEquals("Found empty action lambdas (dead buttons): " + hits, emptyList<String>(), hits)
    }

    @Test
    fun zeroAudiusOrScrapingLeftoversAndMedia3SessionIsWired() {
        val hits = scan(Regex("""(?i)audius|exoplayer|innertube|yt-dlp|MediaStore"""))
        assertEquals("Found legacy/forbidden leftovers: " + hits, emptyList<String>(), hits)

        val manifest = File(mainSrc, "AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"))
        assertTrue(manifest.contains("android:foregroundServiceType=\"mediaPlayback\""))
        assertTrue(manifest.contains(".core.playback.VibePlaybackService"))
        assertTrue(manifest.contains("<service"))
    }

    @Test
    fun zeroPlaceholderCopy() {
        val hits = scan(Regex("""(?i)coming soon|not implemented yet|placeholder screen|lorem ipsum"""))
        assertEquals("Found placeholder copy: " + hits, emptyList<String>(), hits)
    }

    // Extracts onXxx callback parameter names from a top-level composable signature.
    private fun callbackParams(source: String, funName: String): List<String> {
        val start = source.indexOf("fun " + funName + "(")
        assertTrue("Composable " + funName + " not found", start >= 0)
        var depth = 0
        var end = -1
        for (i in start until source.length) {
            when (source[i]) {
                '(' -> depth++
                ')' -> { depth--; if (depth == 0) { end = i; break } }
            }
        }
        val params = source.substring(source.indexOf('(', start) + 1, end)
        return Regex("""\b(on[A-Z]\w*)\s*:""").findAll(params).map { it.groupValues[1] }.toList()
    }

    private fun bodyAfterSignature(source: String, funName: String): String {
        val start = source.indexOf("fun " + funName + "(")
        return source.substring(start + ("fun " + funName).length)
    }

    private val screens = listOf(
        Triple("screens/HomeScreen.kt", "HomeScreen", 5),
        Triple("screens/LibraryScreen.kt", "LibraryScreen", 7),
        Triple("screens/SearchScreen.kt", "SearchScreen", 5),
        Triple("components/PlayerComponents.kt", "YouTubePlayerOverlay", 11),
        Triple("components/PlayerSheets.kt", "QueueBottomSheet", 2),
        Triple("components/PlayerSheets.kt", "AddToPlaylistSheet", 3)
    )

    @Test
    fun everyScreenCallbackIsInvokedByRealControls() {
        val failures = mutableListOf<String>()
        for ((path, funName, minCallbacks) in screens) {
            val source = uiFile(path).readText()
            val callbacks = callbackParams(source, funName)
            if (callbacks.size < minCallbacks) {
                failures += funName + " exposes only " + callbacks.size + " callbacks, expected >= " + minCallbacks
            }
            val body = bodyAfterSignature(source, funName)
            for (cb in callbacks) {
                val occurrences = Regex("""\b""" + cb + """\b""").findAll(body).count()
                // One occurrence is the parameter declaration itself; real usage needs at least one more.
                if (occurrences < 2) failures += funName + "." + cb + " is never invoked (dead callback)"
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun everyScreenCallbackIsWiredFromVibeVaultApp() {
        val app = uiFile("VibeVaultApp.kt").readText()
        val failures = mutableListOf<String>()
        for ((path, funName, _) in screens) {
            val callbacks = callbackParams(uiFile(path).readText(), funName)
            val callStart = app.indexOf(funName + "(")
            if (callStart < 0) {
                failures += funName + " is never composed from VibeVaultApp"
                continue
            }
            var depth = 0
            var end = app.length
            for (i in app.indexOf('(', callStart) until app.length) {
                when (app[i]) {
                    '(' -> depth++
                    ')' -> { depth--; if (depth == 0) { end = i; break } }
                }
            }
            val callSite = app.substring(callStart, end)
            for (cb in callbacks) {
                val assigned = Regex("""\b""" + cb + """\s*=\s*(\{|[A-Za-z_])""").containsMatchIn(callSite)
                if (!assigned) {
                    failures += funName + "." + cb + " is not wired in VibeVaultApp"
                } else if (Regex("""\b""" + cb + """\s*=\s*\{\s*\}""").containsMatchIn(callSite)) {
                    failures += funName + "." + cb + " is wired to an empty lambda in VibeVaultApp"
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun playerControlsAreConnectedToPlaybackActions() {
        val player = uiFile("components/PlayerComponents.kt").readText()
        val required = listOf(
            "onTogglePlayPause", "onSkipNext", "onSkipPrevious", "onSeekTo", "onToggleShuffle",
            "onCycleRepeat", "onToggleLike", "onOpenQueue", "onAddToPlaylist", "onExpand", "onCollapse"
        )
        for (cb in required) {
            val occurrences = Regex("""\b""" + cb + """\b""").findAll(player).count()
            assertTrue(cb + " should be declared and used by controls in PlayerComponents", occurrences >= 3)
        }
        assertTrue("Queue sheet rows must be selectable", uiFile("components/PlayerSheets.kt").readText().contains("onSelectTrack("))
    }

    @Test
    fun interactiveComponentsForwardTheirCallbacks() {
        val vibe = uiFile("components/VibeComponents.kt").readText()
        for (component in listOf("TrackRowItem", "TrackSquareCard")) {
            val callbacks = callbackParams(vibe, component)
            assertTrue(component + " should expose callbacks", callbacks.isNotEmpty())
            val body = bodyAfterSignature(vibe, component)
            for (cb in callbacks) {
                val occurrences = Regex("""\b""" + cb + """\b""").findAll(body).count()
                assertTrue(component + "." + cb + " is never invoked", occurrences >= 2)
            }
        }
    }
}
