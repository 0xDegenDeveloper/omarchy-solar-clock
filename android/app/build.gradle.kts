import com.android.build.api.artifact.SingleArtifact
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
        versionCode = 29
        versionName = "0.12.0"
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

/** The app says it has no internet access. A library can add it without a
 *  word, so every build is checked. */
abstract class CheckPermissions : DefaultTask() {
    @get:InputFile abstract val manifest: RegularFileProperty
    @get:Input abstract val allowed: SetProperty<String>
    @get:Input abstract val own: Property<String>

    @TaskAction fun check() {
        val asked = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest.get().asFile.readText())
            .map { it.groupValues[1] }.filterNot { it.startsWith(own.get() + ".") }.toSet()
        val extra = asked - allowed.get()
        if (extra.isNotEmpty()) throw GradleException("The app would ask for ${extra.joinToString()}. See android/app/build.gradle.kts.")
        logger.lifecycle("Asks for: ${asked.joinToString()}")
    }
}

androidComponents.onVariants { variant ->
    val name = variant.name.replaceFirstChar { it.uppercase() }
    val check = tasks.register<CheckPermissions>("check${name}Permissions") {
        manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        allowed.set(setOf("android.permission.ACCESS_COARSE_LOCATION", "com.android.vending.BILLING"))
        own.set("io.novemberfork.hippiewidgets")
    }
    tasks.matching { it.name == "assemble$name" || it.name == "bundle$name" }.configureEach { dependsOn(check) }
}

tasks.named("preBuild") {
    dependsOn(copyEngine, ":core:licenses")
}

dependencies {
    implementation(project(":core"))
    implementation("com.android.billingclient:billing:9.2.1")
}
