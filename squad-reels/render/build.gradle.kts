import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The game's own code (../../shared) built for the desktop JVM only, plus src/: no Android SDK needed.
// Versions follow the root build and shared/build.gradle.kts.
plugins { id("org.jetbrains.kotlin.multiplatform") version "2.1.21" }

val skiko = "0.9.4.2"
val game = "../../shared/src"

kotlin {
    jvm("desktop") { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    sourceSets {
        getByName("commonMain").kotlin.srcDir("$game/commonMain/kotlin")
        getByName("desktopMain") {
            kotlin.srcDirs("$game/skiaMain/kotlin", "$game/desktopMain/kotlin", "src")
            dependencies {
                implementation("org.jetbrains.skiko:skiko:$skiko")
                implementation("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:$skiko")
            }
        }
    }
}

tasks.register<JavaExec>("film") {
    group = "squad reels"
    val main = kotlin.jvm("desktop").compilations.getByName("main")
    dependsOn(main.compileTaskProvider)
    classpath = files(main.output.allOutputs, main.runtimeDependencyFiles)
    mainClass.set("com.breachline.game.SquadReelKt")
    // The game looks for its weapon pictures in ../app, from shared/.
    workingDir = file("../../shared")
    jvmArgs("-Xmx3g")
}
