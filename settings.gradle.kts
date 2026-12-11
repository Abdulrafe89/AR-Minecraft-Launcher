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
rootProject.name = "AR-Minecraft-Launcher"
include(":app", ":launcher-core", ":version-manager", ":downloads", ":auth", ":runtime", ":renderer")
