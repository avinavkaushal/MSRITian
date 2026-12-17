import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.3.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("com.google.devtools.ksp") version "2.3.9"
}

android {
    namespace = "dev.msritian"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "dev.acadence.sessioncheck"
        minSdk = 34
        targetSdk = 34
        versionCode = 41
        versionName = "1.0.12"
        ndk { abiFilters += "arm64-v8a" }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Explicit local upgrades only. Normal release builds remain unsigned.
            if (providers.gradleProperty("localUpgrade").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    packaging {
        dex.useLegacyPackaging = true
        // Native compression trades a smaller transfer for an extra extracted copy on disk.
        jniLibs.useLegacyPackaging = providers.gradleProperty("compactApk")
            .map { it.toBooleanStrict() }.orElse(false).get()
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
}

abstract class SyncSharedSourcesTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val root = outputDir.get().asFile
        val destination = root.apply {
            deleteRecursively()
            mkdirs()
        }
        sourceFiles.files.forEach { src ->
            src.copyTo(File(destination, if (src.extension == "js") "extension/${src.name}" else src.name), overwrite = true)
        }
    }
}

val syncExtensionScripts = tasks.register<SyncSharedSourcesTask>("syncExtensionScripts") {
    val extDir = layout.projectDirectory.dir("../lab/geckocourse/src/main/assets/extension")
    sourceFiles.from(
        extDir.file("parse.js"),
        extDir.file("bridge.js"),
    )
    outputDir.set(layout.buildDirectory.dir("generated/extensionAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncExtensionScripts,
            SyncSharedSourcesTask::outputDir,
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

// Reuse the lab's loopback server and fictional pages only in the instrumentation APK.

val courseFixtureSources = tasks.register<SyncSharedSourcesTask>("courseFixtureSources") {
    val lab = layout.projectDirectory.dir("../lab/geckocourse/src/main/java/dev/msritian/geckocourse")
    sourceFiles.from(lab.file("PrivateCoursePolicy.kt"), lab.file("SyntheticFixtureServer.kt"))
    outputDir.set(layout.buildDirectory.dir("generated/courseFixtureSources"))
}
androidComponents.onVariants { variant ->
    variant.androidTest?.sources?.apply {
        java?.addGeneratedSourceDirectory(courseFixtureSources, SyncSharedSourcesTask::outputDir)
        assets?.addStaticSourceDirectory("../lab/geckocourse/src/main/assets")
    }
}
