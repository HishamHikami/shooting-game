plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

/**
 * The iPhone app's Kotlin side: a Compose view that runs the shared [com.breachline.game.Game] (frames,
 * touches, a Skia canvas), with the iPhone's sound, storage, files and haptics behind its Platform. It
 * builds the SiegelineCore framework the Xcode project (iosApp) links; only on a Mac.
 */
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "SiegelineCore"
            isStatic = true
        }
    }
    sourceSets {
        all { languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi") }
        iosMain.dependencies {
            implementation(project(":shared"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
        }
    }
}

// The game ships its own files (the assets folder, bundled by Xcode); there are no Compose resources to copy,
// and this step fails to read Xcode's settings when it runs from the build script.
tasks.matching { it.name == "syncComposeResourcesForIos" }.configureEach { enabled = false }
