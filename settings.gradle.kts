pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven(url = "https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(url = "https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven(url = "https://jitpack.io")
    }
}

rootProject.name = "OdinDeck"
include(":app", ":plugin-api", ":viture-beast-plugin")
project(":app").projectDir = file("android/app")
project(":plugin-api").projectDir = file("android/plugin-api")
project(":viture-beast-plugin").projectDir = file("plugins/viture-beast-plugin")
