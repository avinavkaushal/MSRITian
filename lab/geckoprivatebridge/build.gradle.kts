buildscript { dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") } }
plugins {
    id("com.android.application") version "9.3.2"
}
android {
    namespace = "dev.msritian.geckoprivatebridge"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 34
        targetSdk = 37
        ndk { abiFilters += "arm64-v8a" }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}
dependencies {
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    constraints {
        androidTestImplementation("androidx.annotation:annotation:1.11.0")
        androidTestImplementation("androidx.lifecycle:lifecycle-common:2.11.0")
        androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    }
}
