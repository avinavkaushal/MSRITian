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
    id("com.google.devtools.ksp") version "2.3.9"
}

abstract class SyncAppSharedSourcesTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dataFiles: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val portalFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val root = outputDir.get().asFile
        root.deleteRecursively()
        val dataOut = File(root, "dev/msritian/data").apply { mkdirs() }
        val portalOut = File(root, "dev/msritian/portal").apply { mkdirs() }
        dataFiles.files.forEach { src -> src.copyTo(File(dataOut, src.name), overwrite = true) }
        portalFiles.files.forEach { src -> src.copyTo(File(portalOut, src.name), overwrite = true) }
    }
}

val sharedAppDir = layout.buildDirectory.dir("sharedAppSources")

val syncAppSharedSources = tasks.register<SyncAppSharedSourcesTask>("syncAppSharedSources") {
    val appDir = layout.projectDirectory.dir("../../app/src")
    dataFiles.from(
        appDir.file("main/java/dev/msritian/data/AcademicDatabase.kt"),
        appDir.file("main/java/dev/msritian/data/AcademicCalculations.kt"),
        appDir.file("main/java/dev/msritian/data/AcademicRepository.kt"),
    )
    portalFiles.from(
        appDir.file("main/java/dev/msritian/portal/PortalPreview.kt"),
    )
    outputDir.set(sharedAppDir)
}

android {
    namespace = "dev.msritian.geckocourse"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "dev.msritian.geckocourse"
        minSdk = 34
        targetSdk = 37
        ndk { abiFilters += "arm64-v8a" }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets {
        getByName("main") {
            kotlin.directories.add(sharedAppDir.get().asFile.absolutePath)
        }
    }
}

tasks.configureEach {
    if (name.startsWith("ksp") || name.startsWith("compile") || name.startsWith("lint") || name.startsWith("generate")) {
        if (name != "syncAppSharedSources") {
            dependsOn(syncAppSharedSources)
        }
    }
}

ksp {
    arg("room.schemaLocation", layout.buildDirectory.dir("room-schemas").get().asFile.absolutePath)
}

dependencies {
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453")
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    constraints {
        implementation("androidx.annotation:annotation:1.11.0")
        implementation("androidx.lifecycle:lifecycle-common:2.11.0")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
        androidTestImplementation("androidx.annotation:annotation:1.11.0")
        androidTestImplementation("androidx.lifecycle:lifecycle-common:2.11.0")
        androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    }
}
