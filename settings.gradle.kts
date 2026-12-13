// Tells Gradle where to download tools and libraries from, and which modules the project has.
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

rootProject.name = "RideAssistant"
include(":app")
