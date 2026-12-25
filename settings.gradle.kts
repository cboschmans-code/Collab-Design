pluginManagement {
    includeBuild("build-logic")
}

plugins {
    // Downloads the JDK in the version catalog when it is not installed.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        maven("https://packages.confluent.io/maven/") {
            content { includeGroupByRegex("io\\.confluent.*") }
        }
    }
}

rootProject.name = "collab"

include("app", "contracts")
