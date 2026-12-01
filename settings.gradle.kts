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

    }
}

val fdroid = providers.gradleProperty("fdroid").orNull?.trim()?.lowercase()
if (fdroid == null || fdroid in setOf("false", "0", "no")) {
    apply(from = "gradle/geckoview-repository.settings.gradle.kts")
}

rootProject.name = "M1D Build"
include(":app")
include(":shell")
include(":clone-host")
