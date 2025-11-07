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
        maven("https://maven.aliyun.com/repository/public")
        maven("https://jitpack.io")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.aliyun.com/repository/public")
        maven("https://jitpack.io")
    }
}
rootProject.name = "TalktoBotAR"
include(":app")
include(":core-model")
include(":core-util")
include(":core-data")
include(":core-android-util")
include(":core-ui-permissions")
include(":feature-api")
include(":feature-chat")
include(":core-realtime")
include(":core-lang")
include(":feature-home-impl")
include(":core-designsystem")
include(":core-assets")
include(":core-ui-toolbar")
include(":core-contracts")
include(":cap-media-sceneview")
