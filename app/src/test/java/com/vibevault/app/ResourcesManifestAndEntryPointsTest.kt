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
        "mipmap-anydpi-v26/ic_launcher.xml",
        "mipmap-anydpi-v26/ic_launcher_round.xml"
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
            val doc = parse(File(res, "mipmap-anydpi-v26/" + name))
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
    fun launcherVectors_useAdaptiveIconCanvasAndCozyNostalgicBrand() {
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
        // Cozy & Nostalgic direction: warm antique brass / honey gold medallion and cream-amber V.
        val foreground = File(res, "drawable/ic_launcher_foreground.xml").readText()
        for (warm in listOf("#FFE4A3", "#E6A94C", "#9E6324", "#FFF6E5", "#F5C77E", "#D98836")) {
            assertTrue("Foreground missing cozy warm-gold/amber tone " + warm, foreground.contains(warm, ignoreCase = true))
        }
        val background = File(res, "drawable/ic_launcher_background.xml").readText()
        for (warm in listOf("#1A110C", "#5C341C", "#A65E26")) {
            assertTrue("Background missing cozy espresso/amber tone " + warm, background.contains(warm, ignoreCase = true))
        }
        // The launcher icon must not carry the old emerald or platinum palettes.
        for (name in listOf("ic_launcher_background.xml", "ic_launcher_foreground.xml")) {
            val text = File(res, "drawable/" + name).readText()
            assertFalse(name + " still uses emerald #1DB954", text.contains("#1DB954", ignoreCase = true))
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
        val actions = elements(doc, "action").map { it.android("name") }
        val categories = elements(doc, "category").map { it.android("name") }
        assertTrue("android.intent.action.MAIN" in actions)
        assertTrue("android.intent.category.LAUNCHER" in categories)
    }

    @Test
    fun manifest_hasOnlyNetworkPermissionsAndNoBackgroundServices() {
        val doc = parse(File(main, "AndroidManifest.xml"))
        val perms = elements(doc, "uses-permission").map { it.android("name") }.toSet()
        assertEquals(setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"), perms)
        assertTrue(elements(doc, "service").isEmpty())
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
        assertTrue("On-device key should take precedence over BuildConfig", src.indexOf("youtube_api_key") < src.indexOf("BuildConfig.YOUTUBE_API_KEY"))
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
        assertTrue(src.contains("addYouTubePlayerListener(youtubeBridge.listener)"))
        assertTrue(src.contains("lifecycleOwner") || src.contains("LocalLifecycleOwner"))
        assertNotNull(src)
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
