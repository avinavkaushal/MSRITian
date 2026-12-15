buildscript { dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") } }
plugins {
    id("com.android.application") version "9.3.2"
}
android {
    namespace = "dev.msritian.geckoprivate"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 34
        targetSdk = 37
        ndk { abiFilters += "arm64-v8a" }
    }
}
dependencies {
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453")
}
