pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "hippie-widgets-android"

// core: the shared engine (the .js files in ../engine, run in Rhino) and what each view
// shows. Pure JVM, so its tests run anywhere, including ARM Linux.
include(":core")

// app: the widget and its screen. Needs the Android SDK; pass -PcoreOnly to
// build and test core where there is none.
if (!providers.gradleProperty("coreOnly").isPresent) {
    include(":app")
}
