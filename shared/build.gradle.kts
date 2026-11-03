import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** Skia for Kotlin: the version Compose Multiplatform 1.8.2 uses (the iPhone app's host). */
val skiko = "0.9.4.2"

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
}

/**
 * Everything that isn't tied to one platform: the game itself (core), and in time the drawing, menus
 * and sound. Built for Android, for iPhone, and for the desktop JVM (where the iPhone's drawing code is
 * tested on Linux).
 */
kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    // Skia draws for the iPhone and the desktop: a source set the two share.
    applyDefaultHierarchyTemplate()
    sourceSets {
        val skiaMain by creating {
            dependsOn(commonMain.get())
            dependencies { implementation("org.jetbrains.skiko:skiko:$skiko") }
        }
        getByName("desktopMain").dependsOn(skiaMain)
        iosMain.get().dependsOn(skiaMain)
        getByName("desktopTest").dependencies {
            implementation(kotlin("test-junit"))
            implementation("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:$skiko")
        }
    }
}

android {
    namespace = "com.siegeline.shared"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The desktop tests read the app's assets (the weapon pictures) from ../app.
tasks.withType<Test>().configureEach {
    environment("SCREENSHOT_DIR", rootProject.file("build/screenshots").absolutePath)
}
