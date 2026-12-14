pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central answers 429 for the 158 MB Robolectric native-runtime jar often enough to
        // break CI; the Google-run mirror serves the same artifacts and is used as a fallback.
        maven("https://maven-central.storage-download.googleapis.com/maven2") {
            content {
                includeGroupByRegex("org\\.robolectric.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "UltraGitUploader"
include(":app")
