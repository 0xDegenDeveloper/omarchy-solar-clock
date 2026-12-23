import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // A JavaScript engine in plain Java: runs engine/*.js unchanged, on the
    // JVM for tests and on Android in its interpreter.
    api("org.mozilla:rhino:1.7.15")
    testImplementation(kotlin("test-junit"))
}

// The licenses of everything the app ships, from the files they came in, for
// its credits page. The app packs this folder as assets.
val licenses by tasks.registering(Sync::class) {
    from(rootProject.file("../LICENSE.omarchy")) { rename { "omarchy.txt" } }
    from(rootProject.file("licenses"))
    from({ zipTree(configurations.runtimeClasspath.get().single { it.name.startsWith("rhino-") }) }) {
        include("META-INF/LICENSE.txt", "META-INF/NOTICE.txt", "META-INF/NOTICE-tools.txt")
        eachFile { path = "rhino" + name.lowercase().removePrefix("license").replace("notice", "-notice") }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("generated/licenses/licenses"))
}

tasks.test {
    inputs.files(licenses)
    systemProperty("licenses", layout.buildDirectory.dir("generated/licenses/licenses").get().asFile.absolutePath)
    // The tests load the same engine files the app ships.
    systemProperty("engineDir", rootProject.projectDir.resolve("../engine").absolutePath)
    systemProperty("towns", rootProject.projectDir.resolve("app/src/main/assets/towns.txt").absolutePath)
}
