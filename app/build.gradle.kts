import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.breachline.game"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hishamhikami.siegeline"
        minSdk = 26
        targetSdk = 36
        // CI run number, so every new build installs over the previous one.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
    }

    // The Play upload key: never committed. Either keystore/upload.properties (storeFile,
    // storePassword, keyAlias, keyPassword) next to the .jks, or the same four as UPLOAD_*
    // environment variables (for CI secrets). Without it, everything is signed with the dev key.
    val uploadProps = Properties().apply {
        rootProject.file("keystore/upload.properties").takeIf { it.exists() }?.reader()?.use { load(it) }
    }
    fun upload(key: String) = System.getenv("UPLOAD_" + key.replace(Regex("([A-Z])"), "_$1").uppercase()) ?: uploadProps.getProperty(key)
    val hasUploadKey = upload("storeFile") != null

    signingConfigs {
        // Development key committed to the repo so every CI build can be
        // installed over the previous one. Not for store releases.
        create("dev") {
            storeFile = rootProject.file("keystore/dev.jks")
            storePassword = "breachline"
            keyAlias = "dev"
            keyPassword = "breachline"
        }
        if (hasUploadKey) create("upload") {
            storeFile = rootProject.file(upload("storeFile")!!)
            storePassword = upload("storePassword")
            keyAlias = upload("keyAlias")
            keyPassword = upload("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (hasUploadKey) "upload" else "dev")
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
            if (System.getenv("SCREENSHOTS") != "1") it.exclude("**/ScreenshotTest*")
        }
    }
}

dependencies {
    implementation(project(":shared"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
}
