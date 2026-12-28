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
        mavenCentral()
    }
}

rootProject.name = providers.gradleProperty("peekitAppName").get()

include(":app")
include(":core-ui")
include(":core-data")
include(":core-media")
include(":engine-speech")
include(":engine-ocr")
include(":feature-onboarding")
include(":feature-search")
include(":feature-player")
include(":feature-processing")
include(":feature-settings")
include(":feature-year")
