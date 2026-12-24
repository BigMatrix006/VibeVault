import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val youtubeApiKey: String = localProps.getProperty("YOUTUBE_API_KEY")
    ?: System.getenv("YOUTUBE_API_KEY")
    ?: ""

fun firstNonBlank(vararg values: String?): String? =
    values.firstOrNull { !it.isNullOrBlank() }?.trim()

val releaseKeystorePath = firstNonBlank(
    System.getenv("VIBEVAULT_KEYSTORE_PATH"),
    localProps.getProperty("VIBEVAULT_KEYSTORE_PATH")
)
val releaseKeystorePassword = firstNonBlank(
    System.getenv("VIBEVAULT_KEYSTORE_PASSWORD"),
    localProps.getProperty("VIBEVAULT_KEYSTORE_PASSWORD")
)
val releaseKeyAlias = firstNonBlank(
    System.getenv("VIBEVAULT_KEY_ALIAS"),
    localProps.getProperty("VIBEVAULT_KEY_ALIAS")
)
val releaseKeyPassword = firstNonBlank(
    System.getenv("VIBEVAULT_KEY_PASSWORD"),
    localProps.getProperty("VIBEVAULT_KEY_PASSWORD")
)
val releaseKeystoreFile = releaseKeystorePath?.let { path ->
    sequenceOf(File(path), rootProject.file(path), file(path)).firstOrNull { it.isFile }
}
val useReleaseKeystore =
    releaseKeystoreFile != null &&
        !releaseKeystorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.vibevault.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vibevault.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$youtubeApiKey\"")
    }

    signingConfigs {
        if (useReleaseKeystore) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (useReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = false
        renderScript = false
        shaders = false
        resValues = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        disable += setOf(
            "GradleDependency",
            "AndroidGradlePluginVersion",
            "ObsoleteLintCustomCheck",
            // Depends on whichever SDK platforms are installed on the machine/CI runner.
            "OldTargetApi"
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.androidx.palette.ktx)
    implementation(libs.youtube.player.core)
    implementation(libs.billing.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.session)
    implementation(project(":shared"))

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Project integrity verification (wrapper, manifest, resources, Room schemas, secrets, stubs, leftovers).
// Runs automatically before unit tests and as part of the Gradle `check` lifecycle.
val verifyProjectIntegrity = tasks.register<Exec>("verifyProjectIntegrity") {
    group = "verification"
    description = "Runs scripts/verify_project_integrity.sh"
    workingDir = rootProject.projectDir
    commandLine("bash", "scripts/verify_project_integrity.sh")
}

tasks.withType<Test>().configureEach {
    dependsOn(verifyProjectIntegrity)
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn(verifyProjectIntegrity)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}
