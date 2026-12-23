package com.vibevault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

/** Verifies Gradle configuration, wrapper integrity, version catalog, and secret hygiene. */
class GradleAndProjectConfigTest {

    private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").isFile && File(it, "gradlew").isFile }
    private val appGradle = File(root, "app/build.gradle.kts").readText()

    private fun git(vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder(listOf("git") + args).directory(root).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        return p.waitFor() to out
    }

    private val isGitRepo: Boolean by lazy { git("rev-parse", "--is-inside-work-tree").first == 0 }

    // ---------- .gitignore / local.properties ----------

    @Test
    fun gitignore_ignoresLocalPropertiesBuildOutputsAndIdeFiles() {
        val ignore = File(root, ".gitignore").readLines().map { it.trim() }
        for (entry in listOf("/local.properties", ".gradle", "/build", "/app/build", "*.iml", "*.jks", "*.keystore")) {
            assertTrue(".gitignore missing " + entry, entry in ignore)
        }
    }

    @Test
    fun localProperties_isIgnoredAndNeverTrackedByGit() {
        assumeTrue(isGitRepo)
        assertEquals("local.properties must be ignored by git", 0, git("check-ignore", "-q", "local.properties").first)
        val tracked = git("ls-files", "--", "local.properties").second.trim()
        assertTrue("local.properties must never be tracked", tracked.isEmpty())
    }

    @Test
    fun localProperties_whenPresentHasValidSdkDirAndNonBlankApiKey() {
        val f = File(root, "local.properties")
        assumeTrue("local.properties not present on this machine", f.isFile)
        val props = Properties().apply { f.inputStream().use { load(it) } }
        val sdk = props.getProperty("sdk.dir")
        assertTrue("sdk.dir must be defined in local.properties", !sdk.isNullOrBlank())
        assertTrue("sdk.dir must point to an existing directory", File(sdk!!).isDirectory)
        // Never include the key value in assertion messages.
        val key = props.getProperty("YOUTUBE_API_KEY")
        assertTrue("YOUTUBE_API_KEY must be defined and non-blank in local.properties", !key.isNullOrBlank())
        assertTrue("YOUTUBE_API_KEY should look like a Google API key", key!!.trim().startsWith("AIza"))
    }

    @Test
    fun noHardcodedGoogleApiKeysAnywhereInTrackedProjectFiles() {
        val keyPattern = Regex("""AIza[0-9A-Za-z_\-]{30,}""")
        val skipDirs = setOf(".git", ".gradle", "build", ".kotlin", ".idea")
        val offenders = root.walkTopDown()
            .onEnter { it.name !in skipDirs }
            .filter { it.isFile && it.name != "local.properties" }
            .filter { it.extension in setOf("kt", "kts", "xml", "properties", "toml", "pro", "md", "sh", "json", "txt", "") }
            .filter { keyPattern.containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).path }
            .toList()
        assertEquals("Hardcoded API key found in: " + offenders, emptyList<String>(), offenders)
    }

    @Test
    fun apiKeyFlowsThroughBuildConfigFromIgnoredLocalProperties() {
        assertTrue(appGradle.contains("rootProject.file(\"local.properties\")"))
        assertTrue(appGradle.contains("buildConfigField(\"String\", \"YOUTUBE_API_KEY\""))
        assertTrue(appGradle.contains("buildConfig = true"))
        assertFalse("Gradle files must not embed a key literal", Regex("""AIza[0-9A-Za-z_\-]{30,}""").containsMatchIn(appGradle))
    }

    // ---------- settings / root build ----------

    @Test
    fun settings_declaresProjectNameModuleAndRepositories() {
        val s = File(root, "settings.gradle.kts").readText()
        assertTrue(s.contains("rootProject.name = \"VibeVault\""))
        assertTrue(s.contains("include(\":app\")"))
        assertTrue(s.contains("pluginManagement"))
        assertTrue(s.contains("RepositoriesMode.FAIL_ON_PROJECT_REPOS"))
        assertTrue(s.contains("google()"))
        assertTrue(s.contains("mavenCentral()"))
    }

    @Test
    fun rootBuild_declaresPluginsWithoutApplyingThem() {
        val s = File(root, "build.gradle.kts").readText()
        for (p in listOf("android.application", "kotlin.android", "kotlin.compose", "kotlin.serialization", "ksp")) {
            assertTrue("root build missing plugin " + p, s.contains("libs.plugins." + p))
        }
        assertTrue(s.contains("apply false"))
    }

    // ---------- app build ----------

    @Test
    fun appBuild_targetsExpectedSdkAndJava17() {
        assertTrue(Regex("""compileSdk\s*=\s*3[456]""").containsMatchIn(appGradle))
        assertTrue(Regex("""minSdk\s*=\s*26""").containsMatchIn(appGradle))
        assertTrue(Regex("""targetSdk\s*=\s*35""").containsMatchIn(appGradle))
        assertTrue(appGradle.contains("applicationId = \"com.vibevault.app\""))
        assertTrue(appGradle.contains("JavaVersion.VERSION_17"))
        assertTrue(appGradle.contains("jvmTarget.set(JvmTarget.JVM_17)"))
        assertTrue(appGradle.contains("allWarningsAsErrors.set(true)"))
        assertTrue(appGradle.contains("warningsAsErrors = true"))
        assertTrue(appGradle.contains("abortOnError = true"))
        assertTrue(appGradle.contains("compose = true"))
    }

    @Test
    fun appBuild_usesPureYouTubeDependenciesAndExportsRoomSchemas() {
        for (dep in listOf("libs.youtube.player.core", "libs.androidx.room.runtime", "libs.okhttp", "libs.kotlinx.serialization.json", "libs.coil.compose", "libs.androidx.palette.ktx", "libs.junit", "libs.androidx.media3.common", "libs.androidx.media3.session")) {
            assertTrue("app build missing " + dep, appGradle.contains(dep))
        }
        assertTrue(appGradle.contains("room.schemaLocation"))
        val catalog = File(root, "gradle/libs.versions.toml").readText()
        for (legacy in listOf("audius", "exoplayer")) {
            assertFalse("Legacy dependency " + legacy, appGradle.contains(legacy, true) || catalog.contains(legacy, true))
        }
        assertTrue(catalog.contains("androidx.media3"))
        assertTrue(catalog.contains("media3-common"))
        assertTrue(catalog.contains("media3-session"))
        assertTrue(catalog.contains("1.5.1"))
        assertTrue(catalog.contains("com.pierfrancescosoffritti.androidyoutubeplayer"))
    }

    @Test
    fun gradleProperties_enableAndroidXAndCaching() {
        val p = Properties().apply { File(root, "gradle.properties").inputStream().use { load(it) } }
        assertEquals("true", p.getProperty("android.useAndroidX"))
        assertEquals("true", p.getProperty("org.gradle.caching"))
        assertTrue(p.getProperty("org.gradle.jvmargs").contains("-Xmx"))
    }

    @Test
    fun versionCatalog_pinsConsistentKotlinAndRoomVersions() {
        val t = File(root, "gradle/libs.versions.toml").readText()
        for (section in listOf("[versions]", "[libraries]", "[plugins]")) assertTrue(t.contains(section))
        val kotlin = Regex("""(?m)^kotlin\s*=\s*"([^"]+)"""").find(t)!!.groupValues[1]
        val ksp = Regex("""(?m)^ksp\s*=\s*"([^"]+)"""").find(t)!!.groupValues[1]
        assertTrue("KSP version must track Kotlin version", ksp.startsWith(kotlin))
        assertTrue(t.contains("androidx-room-compiler"))
    }

    // ---------- Wrapper ----------

    @Test
    fun gradleWrapper_filesExistAndAreValid() {
        val gradlew = File(root, "gradlew")
        val bat = File(root, "gradlew.bat")
        val props = File(root, "gradle/wrapper/gradle-wrapper.properties")
        val jar = File(root, "gradle/wrapper/gradle-wrapper.jar")
        assertTrue(gradlew.isFile && gradlew.canExecute())
        assertTrue(bat.isFile)
        assertTrue(props.isFile)
        assertTrue(jar.isFile && jar.length() > 10_000)

        val p = Properties().apply { props.inputStream().use { load(it) } }
        val url = p.getProperty("distributionUrl")
        assertTrue(url.startsWith("https://services.gradle.org/distributions/gradle-"))
        assertEquals("true", p.getProperty("validateDistributionUrl"))

        ZipFile(jar).use { zip ->
            assertNotNullEntry(zip.getEntry("org/gradle/wrapper/GradleWrapperMain.class") != null)
        }
        assertTrue(gradlew.readText().contains("gradle-wrapper.jar"))
    }

    private fun assertNotNullEntry(present: Boolean) = assertTrue("gradle-wrapper.jar missing GradleWrapperMain", present)

    @Test
    fun wrapperScripts_useJavaFromJavaHomeWhenSet() {
        assertTrue(File(root, "gradlew").readText().contains("JAVA_HOME"))
        assertTrue(File(root, "gradlew.bat").readText().contains("JAVA_HOME"))
    }

    // ---------- Verification scripts & docs ----------

    @Test
    fun verificationScriptsAndDocs_arePresent() {
        for (s in listOf("scripts/verify_apk.sh", "scripts/verify_api_key.sh", "scripts/verify_project_integrity.sh", "scripts/verify_all.sh")) {
            val f = File(root, s)
            assertTrue(s + " missing", f.isFile)
            assertTrue(s + " not executable", f.canExecute())
            assertTrue(s + " missing shebang", f.readText().startsWith("#!/"))
        }
        assertTrue(File(root, "docs/README.md").isFile)
    }
}
