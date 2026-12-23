import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "io.novemberfork.hippiewidgets"
    compileSdk = 36

    defaultConfig {
        // Permanent once the app is on Google Play.
        applicationId = "io.novemberfork.hippiewidgets"
        minSdk = 26
        targetSdk = 36
        versionCode = 38
        versionName = "0.17.0"
        // The emulator's walk through the app (src/androidTest).
        testInstrumentationRunner = "io.novemberfork.hippiewidgets.Tour"
    }

    // One debug key for every build, so each APK installs over the last.
    // CI decodes it from the ANDROID_DEBUG_KEYSTORE secret and passes its
    // path in HIPPIE_WIDGETS_DEBUG_KEYSTORE; without it, Android's default
    // debug key is used.
    signingConfigs {
        getByName("debug") {
            val shared = System.getenv("HIPPIE_WIDGETS_DEBUG_KEYSTORE")?.let { file(it) }
            if (shared != null && shared.exists()) {
                storeFile = shared
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // For trying it out. Google Play refuses this key, so the real one
            // has to take its place before a release.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The engine ships as assets, copied from ../../engine at build time, so
    // there is still one copy of the astronomy.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/engineAssets"))
    // And the licenses its credits page shows, which core collects.
    sourceSets["main"].assets.srcDir(rootProject.file("core/build/generated/licenses"))
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val copyEngine by tasks.registering(Copy::class) {
    from(rootProject.file("../engine")) {
        include("*.js")
    }
    into(layout.buildDirectory.dir("generated/engineAssets/engine"))
}

tasks.named("preBuild") {
    dependsOn(copyEngine, ":core:licenses")
}

dependencies {
    implementation(project(":core"))
}
