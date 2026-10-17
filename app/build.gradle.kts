plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.breachline.game"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.breachline.game"
        minSdk = 26
        targetSdk = 34
        // CI run number, so every new build installs over the previous one.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
    }

    signingConfigs {
        // Development key committed to the repo so every CI build can be
        // installed over the previous one. Not for store releases.
        create("dev") {
            storeFile = rootProject.file("keystore/dev.jks")
            storePassword = "breachline"
            keyAlias = "dev"
            keyPassword = "breachline"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("dev")
        }
        debug {
            signingConfig = signingConfigs.getByName("dev")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.environment("SCREENSHOT_DIR", rootProject.file("build/screenshots").absolutePath)
            // Rendering screenshots needs a large Robolectric download; only do it when asked.
            if (System.getenv("SCREENSHOTS") != "1") {
                it.exclude("**/ScreenshotTest*")
                it.exclude("**/Render3DTest*")
            }
            it.environment("DISPLAY", System.getenv("DISPLAY") ?: "")
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    // Desktop OpenGL ES (via Mesa) so tests can render real 3D frames to PNG.
    for (m in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengles")) {
        testImplementation("org.lwjgl:$m:3.3.4")
        testRuntimeOnly("org.lwjgl:$m:3.3.4:natives-linux")
    }
    testImplementation("org.lwjgl:lwjgl-egl:3.3.4")
}
