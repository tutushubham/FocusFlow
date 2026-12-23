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

rootProject.name = "keep-or-toss"
include(":app", ":core:ui", ":feature:onboarding", ":feature:albums", ":feature:settings", ":feature:deck", ":feature:review", ":core:decisions")

// android-libs is built from source until its first release (docs/architecture.md, Building).
val factoryLibs =
    providers.gradleProperty("factoryLibs.path").orNull
        ?: error("Set factoryLibs.path to an android-libs clone (absolute path), in ~/.gradle/gradle.properties or with -P.")
check(file(factoryLibs).resolve("settings.gradle.kts").isFile) { "factoryLibs.path=$factoryLibs is not an android-libs clone" }
includeBuild(factoryLibs)

val pinned = providers.gradleProperty("factoryLibs.commit").orNull
val head =
    runCatching {
        providers.exec { commandLine("git", "-C", factoryLibs, "rev-parse", "HEAD") }.standardOutput.asText.get().trim()
    }.getOrNull()
if (pinned != null && head != null && head != pinned) {
    logger.warn("android-libs at $factoryLibs is at $head, not the pinned factoryLibs.commit $pinned")
}
