package com.vibevault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Core modules must not import feature packages; discovery engines live in core/discovery. */
class ArchitectureBoundaryTest {

    private val mainJava: File = listOf(
        File("src/main/java/com/vibevault/app"),
        File("app/src/main/java/com/vibevault/app")
    ).first { it.isDirectory }

    private val sharedCommon: File = listOf(
        File("../shared/src/commonMain/kotlin/com/vibevault/app"),
        File("shared/src/commonMain/kotlin/com/vibevault/app")
    ).first { it.isDirectory }

    @Test
    fun similarVibesAndVaultStats_liveInCoreDiscovery() {
        val similar = File(mainJava, "core/discovery/SimilarVibesEngine.kt")
        val stats = File(sharedCommon, "core/discovery/VaultStatsCalculator.kt")
        assertTrue(similar.isFile)
        assertTrue(
            "VaultStatsCalculator.kt must live in shared/src/commonMain/kotlin/com/vibevault/app/core/discovery/VaultStatsCalculator.kt",
            stats.isFile
        )
        assertTrue(similar.readText().contains("package com.vibevault.app.core.discovery"))
        assertTrue(stats.readText().contains("package com.vibevault.app.core.discovery"))
        assertFalse(File(mainJava, "feature/discovery/SimilarVibesEngine.kt").exists())
        assertFalse(File(mainJava, "feature/discovery/VaultStatsCalculator.kt").exists())
        assertFalse(File(mainJava, "core/discovery/VaultStatsCalculator.kt").exists())
        assertTrue(
            stats.path.replace('\\', '/').endsWith(
                "shared/src/commonMain/kotlin/com/vibevault/app/core/discovery/VaultStatsCalculator.kt"
            )
        )
    }

    @Test
    fun coreSources_haveZeroFeatureImports() {
        val coreRoot = File(mainJava, "core")
        val offenders = coreRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { idx, line ->
                    if (line.contains("import com.vibevault.app.feature")) {
                        file.relativeTo(mainJava).path + ":" + (idx + 1) + ": " + line.trim()
                    } else {
                        null
                    }
                }
            }
            .toList()
        assertEquals("core imports feature: " + offenders, emptyList<String>(), offenders)
    }

    @Test
    fun vibeAgentEngine_importsDiscoveryEnginesFromCore() {
        val engine = File(mainJava, "core/agent/VibeAgentEngine.kt").readText()
        assertTrue(engine.contains("import com.vibevault.app.core.discovery.SimilarVibesEngine"))
        assertTrue(engine.contains("import com.vibevault.app.core.discovery.VaultStatsCalculator"))
        assertFalse(engine.contains("import com.vibevault.app.feature.discovery"))
    }
}
