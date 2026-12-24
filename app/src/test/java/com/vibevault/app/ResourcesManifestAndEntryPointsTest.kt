package com.vibevault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Verifies Android resources, manifest posture, app entry points, and ProGuard rules. */
class ResourcesManifestAndEntryPointsTest {

    private val root: File = listOf(File("."), File("..")).first { File(it, "app/src/main/AndroidManifest.xml").isFile || File(it, "src/main/AndroidManifest.xml").isFile && File(it, "build.gradle.kts").isFile }
        .let { if (File(it, "app/src/main/AndroidManifest.xml").isFile) File(it, "app") else it }
    private val main = File(root, "src/main")
    private val res = File(main, "res")

    private fun parse(file: File): Document {
        assertTrue("Missing " + file.path, file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun Element.android(attr: String): String = getAttributeNS("http://schemas.android.com/apk/res/android", attr)

    private fun elements(doc: Document, tag: String): List<Element> {
        val nodes = doc.getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private val resourceFiles = listOf(
        "values/strings.xml",
        "values/themes.xml",
        "drawable/ic_launcher_background.xml",
        "drawable/ic_launcher_foreground.xml",
        "mipmap-anydpi/ic_launcher.xml",
        "mipmap-anydpi/ic_launcher_round.xml"
    )

    private fun resourceExists(ref: String): Boolean {
        val (type, name) = ref.removePrefix("@").split("/", limit = 2)
        if (type == "android") return true
        return res.listFiles().orEmpty().filter { it.isDirectory && (it.name == type || it.name.startsWith(type + "-") || (it.name == "values" || it.name.startsWith("values-")) && type in setOf("string", "style", "color")) }
            .any { dir ->
                if (dir.name == "values" || dir.name.startsWith("values-")) {
                    dir.listFiles().orEmpty().filter { it.extension == "xml" }.any { f ->
                        elements(parse(f), type).any { it.getAttribute("name") == name }
                    }
                } else {
                    dir.listFiles().orEmpty().any { it.nameWithoutExtension == name }
                }
            }
    }

    // ---------- res/ ----------

    @Test
    fun allResourceXmlFiles_areWellFormedAndFreeOfAudiusLeftovers() {
        val xml = res.walkTopDown().filter { it.isFile && it.extension == "xml" }.toList()
        assertTrue("Missing expected resources", xml.map { it.relativeTo(res).invariantSeparatorsPath }.toSet().containsAll(resourceFiles))
        for (f in xml) {
            parse(f)
            assertFalse(f.path + " mentions Audius", f.readText().contains("audius", ignoreCase = true))
        }
    }

    @Test
    fun strings_defineAppName() {
        val doc = parse(File(res, "values/strings.xml"))
        val strings = elements(doc, "string").associate { it.getAttribute("name") to it.textContent.trim() }
        assertEquals("VibeVault", strings["app_name"])
        assertTrue(strings.values.all { it.isNotEmpty() })
    }

    @Test
    fun theme_isNoActionBarWithObsidianSystemBars() {
        val doc = parse(File(res, "values/themes.xml"))
        val style = elements(doc, "style").single { it.getAttribute("name") == "Theme.VibeVault" }
        assertEquals("android:Theme.Material.NoActionBar", style.getAttribute("parent"))
        val items = (0 until style.getElementsByTagName("item").length)
            .map { style.getElementsByTagName("item").item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.trim().uppercase() }
        assertEquals("#0B0B0F", items["android:statusBarColor"])
        assertEquals("#0B0B0F", items["android:navigationBarColor"])
        assertEquals("#0B0B0F", items["android:windowBackground"])
    }

    @Test
    fun launcherIcons_areAdaptiveAndReferenceExistingDrawables() {
        for (name in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val doc = parse(File(res, "mipmap-anydpi/" + name))
            assertEquals("adaptive-icon", doc.documentElement.tagName)
            val bg = elements(doc, "background").single().android("drawable")
            val fg = elements(doc, "foreground").single().android("drawable")
            assertEquals("@drawable/ic_launcher_background", bg)
            assertEquals("@drawable/ic_launcher_foreground", fg)
            elements(doc, "monochrome").forEach { assertTrue(name + " monochrome reference broken", resourceExists(it.android("drawable"))) }
            assertTrue(resourceExists(bg))
            assertTrue(resourceExists(fg))
        }
    }

    @Test
    fun launcherVectors_useAdaptiveIconCanvasAndBespokeRareMaterialsBrand() {
        for (name in File(res, "drawable").listFiles().orEmpty().filter { it.extension == "xml" }.map { it.name }.sorted()) {
            val doc = parse(File(res, "drawable/" + name))
            val v = doc.documentElement
            assertEquals("vector", v.tagName)
            assertEquals("108dp", v.android("width"))
            assertEquals("108dp", v.android("height"))
            assertEquals("108", v.android("viewportWidth"))
            assertEquals("108", v.android("viewportHeight"))
            assertTrue(elements(doc, "path").isNotEmpty())
            elements(doc, "path").forEach { assertTrue(name + " path without data", it.android("pathData").isNotBlank()) }
        }
        // Modern & Contemporary Luxury direction: Black Onyx, Brushed Platinum, Smoked Glass, Mother-of-Pearl inlay.
        val foreground = File(res, "drawable/ic_launcher_foreground.xml").readText()
        for (tone in listOf("#1E222B", "#0A0C10", "#28FFFFFF", "#F8FAFC", "#CBD5E1", "#64748B", "#FFFFFF", "#D6DCE5", "#7E8796")) {
            assertTrue("Foreground missing onyx/smoked-glass/brushed-platinum tone " + tone, foreground.contains(tone, ignoreCase = true))
        }
        for (pearl in listOf("#FFFDF9", "#F3EEF8", "#DCEEF2", "#EFE6DC")) {
            assertTrue("Foreground missing mother-of-pearl inlay tone " + pearl, foreground.contains(pearl, ignoreCase = true))
        }
        val background = File(res, "drawable/ic_launcher_background.xml").readText()
        for (tone in listOf("#050608", "#0D0F14", "#181C24", "#14FFFFFF", "#2EE2E8F0")) {
            assertTrue("Background missing black-onyx/smoked-glass/platinum tone " + tone, background.contains(tone, ignoreCase = true))
        }
        // The launcher icon must not carry the earlier emerald, cozy vinyl, or champagne-gold palettes.
        for (name in listOf("ic_launcher_background.xml", "ic_launcher_foreground.xml")) {
            val text = File(res, "drawable/" + name).readText()
            for (stale in listOf("#1DB954", "#E6A94C", "#A65E26", "#1A110C", "#CFA760", "#DFBA74", "#E5C687")) {
                assertFalse(name + " still uses stale palette tone " + stale, text.contains(stale, ignoreCase = true))
            }
        }
        val monochrome = File(res, "drawable/ic_launcher_monochrome.xml").readText()
        assertTrue("Monochrome layer must be pure white", monochrome.contains("#FFFFFF", ignoreCase = true))
    }

    @Test
    fun everyResourceReferenceInManifestAndResources_resolves() {
        val files = res.walkTopDown().filter { it.isFile && it.extension == "xml" }.toList() + File(main, "AndroidManifest.xml")
        val refs = files.flatMap { f -> Regex("""@(drawable|mipmap|string|style|color|xml)/[\w.]+""").findAll(f.readText()).map { it.value }.toList() }
        assertTrue(refs.isNotEmpty())
        val broken = refs.filterNot { resourceExists(it) }
        assertEquals("Broken resource references", emptyList<String>(), broken)
    }

    // ---------- Manifest ----------

    @Test
    fun manifest_declaresApplicationClassLauncherActivityAndExportedFlag() {
        val doc = parse(File(main, "AndroidManifest.xml"))
        val app = elements(doc, "application").single()
        assertEquals(".VibeVaultApplication", app.android("name"))
        assertEquals("@string/app_name", app.android("label"))
        assertEquals("@style/Theme.VibeVault", app.android("theme"))
        assertEquals("@mipmap/ic_launcher", app.android("icon"))
        assertEquals("@mipmap/ic_launcher_round", app.android("roundIcon"))

        val activity = elements(doc, "activity").single()
        assertEquals(".MainActivity", activity.android("name"))
        assertEquals("true", activity.android("exported"))
        assertEquals("", activity.android("supportsPictureInPicture"))
        assertFalse(File(main, "AndroidManifest.xml").readText().contains("supportsPictureInPicture"))
        val actions = elements(doc, "action").map { it.android("name") }
        val categories = elements(doc, "category").map { it.android("name") }
        assertTrue("android.intent.action.MAIN" in actions)
        assertTrue("android.intent.category.LAUNCHER" in categories)
    }

    @Test
    fun manifest_declaresNetworkAndMediaPlaybackForegroundService() {
        val doc = parse(File(main, "AndroidManifest.xml"))
        val perms = elements(doc, "uses-permission").map { it.android("name") }.toSet()
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
                "android.permission.POST_NOTIFICATIONS"
            ),
            perms
        )
        val service = elements(doc, "service").single()
        assertEquals(".core.playback.VibePlaybackService", service.android("name"))
        assertEquals("true", service.android("exported"))
        assertEquals("mediaPlayback", service.android("foregroundServiceType"))
        val actions = elements(doc, "action").map { it.android("name") }
        assertTrue("androidx.media3.session.MediaSessionService" in actions)
        assertTrue(elements(doc, "receiver").isEmpty())
        assertTrue(elements(doc, "provider").isEmpty())
        assertEquals("false", elements(doc, "application").single().android("usesCleartextTraffic"))
    }

    // ---------- Entry points ----------

    @Test
    fun applicationClass_initializesContainerOnceWithPureYouTubeWiring() {
        val src = File(main, "java/com/vibevault/app/VibeVaultApplication.kt").readText()
        assertTrue(src.contains("class VibeVaultApplication : Application()"))
        assertTrue(src.contains("container = AppContainer(this)"))
        assertTrue(src.contains("private set"))
        assertTrue(src.contains("getSharedPreferences(\"vibevault_prefs\""))
        assertTrue("YouTube API key comes from the baked-in BuildConfig value", src.contains("apiKeyProvider = { BuildConfig.YOUTUBE_API_KEY }"))
        assertFalse("On-device API key override should be gone", src.contains("youtube_api_key"))
        assertTrue(src.contains("OnlineMusicRepository(database.dao(), youtubeClient)"))
        assertTrue(src.contains("PlaybackController(repository)"))
        assertFalse(src.contains("TODO"))
    }

    @Test
    fun mainActivity_enablesEdgeToEdgeAndHostsThemedApp() {
        val src = File(main, "java/com/vibevault/app/MainActivity.kt").readText()
        assertTrue(src.contains("class MainActivity : ComponentActivity()"))
        assertTrue(src.contains("enableEdgeToEdge("))
        assertTrue(src.contains("(application as VibeVaultApplication).container"))
        assertTrue(src.contains("VibeVaultTheme {"))
        assertTrue(src.contains("VibeVaultApp(container = container)"))
        assertFalse(Regex("""\{\s*\}""").containsMatchIn(src.substringAfter("onCreate")))
    }

    @Test
    fun playerOverlay_ownsSingleLifecycleAwareYouTubeSurface() {
        val src = File(main, "java/com/vibevault/app/ui/components/PlayerComponents.kt").readText()
        assertEquals(1, Regex("""YouTubePlayerView\(context\)""").findAll(src).count())
        assertTrue(src.contains("initialize(youtubeBridge.listener"))
        assertTrue(src.contains("IFramePlayerOptions.Builder(context)"))
        assertFalse(
            "Do not hardcode youtube.com origin; 13.x uses app-package origin to prevent Error 153",
            src.contains("""origin("https://www.youtube.com")""")
        )
        assertTrue(src.contains("lifecycleOwner.lifecycle.addObserver(this)"))
        // Mutually exclusive expanded/collapsed branches prevent double-mounting movableContentOf
        assertFalse(src.contains("AnimatedVisibility"))
        assertTrue(src.contains("if (isExpanded)"))
    }

    @Test
    fun fullScreenNowPlaying_usesOpaqueBackdropAndBlocksClickThroughWithErrorRecovery() {
        val src = File(main, "java/com/vibevault/app/ui/components/PlayerComponents.kt").readText()
        val nowPlayingSection = src.substringAfter("private fun FullScreenNowPlaying(")
        assertTrue(
            "FullScreenNowPlaying must draw an opaque VibeColors.ObsidianBg base underneath the dynamic gradient",
            nowPlayingSection.contains(".background(VibeColors.ObsidianBg)")
        )
        assertTrue(
            "FullScreenNowPlaying must consume pointer clicks so underlying screens cannot receive taps",
            nowPlayingSection.contains("pointerInput(Unit)")
        )
        assertTrue(src.contains("PlaybackErrorRecoveryCard"))
        assertTrue(src.contains("https://www.youtube.com/watch?v="))

        val toml = File(root.canonicalFile.parentFile, "gradle/libs.versions.toml").readText()
        val ytVer = Regex("""youtubePlayer\s*=\s*"(\d+)\.""").find(toml)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("android-youtube-player must be >= 13.x to fix YouTube Error 153, was $ytVer", ytVer >= 13)
    }

    // ---------- ProGuard ----------

    @Test
    fun proguardRules_existAndKeepYouTubePlayerAndSerialization() {
        val rules = File(root, "proguard-rules.pro")
        assertTrue(rules.isFile)
        val text = rules.readText()
        assertTrue(text.contains("-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }"))
        assertTrue(text.contains("kotlinx.serialization"))
        assertTrue(text.contains("-keepattributes *Annotation*"))
        assertFalse(text.contains("audius", ignoreCase = true))

        val gradle = File(root, "build.gradle.kts").readText()
        assertTrue(gradle.contains("\"proguard-rules.pro\""))
    }
}
