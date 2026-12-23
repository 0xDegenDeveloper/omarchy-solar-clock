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

tasks.test {
    // The tests load the same engine files the app ships.
    systemProperty("engineDir", rootProject.projectDir.resolve("../engine").absolutePath)
    systemProperty("towns", rootProject.projectDir.resolve("app/src/main/assets/towns.txt").absolutePath)
}
