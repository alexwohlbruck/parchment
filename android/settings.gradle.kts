pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // The Parchment fork of MapLibre Native, built by its `scripts/parchment/build-android.sh`.
        maven {
            url = uri(providers.gradleProperty("parchment.maplibreMaven").getOrElse(
                "${System.getProperty("user.home")}/Documents/code/maplibre-native/dist-parchment/android/maven",
            ))
            content { includeVersionByRegex("org\\.maplibre\\.gl", "android-sdk.*", ".*-parchment.*") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "parchment"
include(":app")
include(":core")
include(":wear")
