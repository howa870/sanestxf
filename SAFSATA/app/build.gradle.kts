import java.io.File

plugins {
    alias(libs.plugins.android.application)
}

// Keep package and namespace identical to venista.app so devvv's Patcher
// (CreateIflZip.kt / CopyInstafelSources.kt / AddInitInstafel.kt) stays 100% compatible.
group = "venista.app"

val gitShortHash: String = providers.exec {
    commandLine("git", "rev-parse", "--short", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "dev" } }.orElse("dev").get()

val releaseKeystorePath: String? = System.getenv("SAFSATA_KEYSTORE_PATH")
val releaseKeystorePass: String? = System.getenv("SAFSATA_KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("SAFSATA_KEY_ALIAS")
val releaseKeyPass: String? = System.getenv("SAFSATA_KEY_PASSWORD")
val hasReleaseSigning: Boolean = !releaseKeystorePath.isNullOrBlank() &&
    !releaseKeystorePass.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPass.isNullOrBlank() &&
    File(releaseKeystorePath).isFile

android {
    namespace = "venista.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "venista.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "safsata-$gitShortHash"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(releaseKeystorePath!!)
                storePassword = releaseKeystorePass
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPass
            }
        }
    }

    buildTypes {
        debug {
            // Kept unminified so Patcher's csrc Smali extractor matches every hook verbatim.
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            // Never shrink resources so Patcher-merged ifl_resources.zip / ifl_data.xml entries stay intact.
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "DebugProbesKt.bin",
                "META-INF/*.kotlin_module",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.version"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = false
            isReturnDefaultValues = true
        }
    }
}

tasks.register("generate-app-debug") {
    group = "safsata"
    description = "Builds debug APK and copies it to .output/ as ifl-app-<hash>-debug.apk for Patcher compatibility"
    dependsOn("assembleDebug")
    doLast {
        val outputName = "ifl-app-$gitShortHash-debug.apk"
        val outDir = file("${rootProject.projectDir}/.output")
        outDir.mkdirs()
        file("${project.projectDir}/build/outputs/apk/debug/app-debug.apk")
            .copyTo(File(outDir, outputName), overwrite = true)
        println("Debug APK ready for Patcher: .output/$outputName")
    }
}

tasks.register("generate-app-release") {
    group = "safsata"
    description = "Builds release APK and copies it to .output/ as ifl-app-<hash>-release.apk for Patcher compatibility"
    dependsOn("assembleRelease")
    doLast {
        val outputName = "ifl-app-$gitShortHash-release.apk"
        val outDir = file("${rootProject.projectDir}/.output")
        outDir.mkdirs()
        val releaseApk = file("${project.projectDir}/build/outputs/apk/release/app-release.apk")
        val sourceApk = if (releaseApk.exists()) {
            releaseApk
        } else {
            file("${project.projectDir}/build/outputs/apk/release/app-release-unsigned.apk")
        }
        sourceApk.copyTo(File(outDir, outputName), overwrite = true)
        println("Release APK ready for Patcher: .output/$outputName")
    }
}

dependencies {
    implementation(libs.android.appcompat)
    implementation(libs.android.material)
    implementation(libs.android.activity)
    implementation(libs.android.constraintlayout)
}
