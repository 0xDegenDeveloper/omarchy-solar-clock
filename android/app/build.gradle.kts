import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "io.github.oxdegendeveloper.solarclock"
    compileSdk = 35

    defaultConfig {
        // Android ids can't start a segment with a digit, so 0x becomes ox.
        applicationId = "io.github.oxdegendeveloper.solarclock"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.1.2"
    }

    // One debug key for every build, so each APK installs over the last.
    // CI decodes it from the ANDROID_DEBUG_KEYSTORE secret and passes its
    // path in SOLAR_CLOCK_DEBUG_KEYSTORE; without it, Android's default
    // debug key is used.
    signingConfigs {
        getByName("debug") {
            val shared = System.getenv("SOLAR_CLOCK_DEBUG_KEYSTORE")?.let { file(it) }
            if (shared != null && shared.exists()) {
                storeFile = shared
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The engine ships as assets, copied from ../../engine at build time, so
    // there is still one copy of the astronomy.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/engineAssets"))
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val copyEngine by tasks.registering(Copy::class) {
    from(rootProject.file("../engine")) {
        include("*.js", "cities.json")
    }
    into(layout.buildDirectory.dir("generated/engineAssets/engine"))
}

tasks.named("preBuild") {
    dependsOn(copyEngine)
}

dependencies {
    implementation(project(":core"))
}
