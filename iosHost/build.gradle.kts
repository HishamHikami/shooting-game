plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

/**
 * The iPhone app's Kotlin side: a Compose view that runs the shared [com.breachline.game.Game] (frames,
 * touches, a Skia canvas), with the iPhone's sound, storage, files and haptics behind its Platform. It
 * builds the Siegeline framework the Xcode project (iosApp) links; only on a Mac.
 */
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Siegeline"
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
