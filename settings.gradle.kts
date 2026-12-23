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
        google()
        mavenCentral()
        maven("https://ahxn00.github.io/OwnTV_Core/maven")
    }
}

rootProject.name = "MpvIptvPlayer"
include(":app")
