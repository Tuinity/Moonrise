pluginManagement {
    includeBuild("build-logic")
    repositories {
        mavenCentral {
            mavenContent { releasesOnly() }
        }
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        maven("https://maven.neoforged.net/releases/") {
            name = "NeoForged"
        }
        maven("https://repo.papermc.io/repository/maven-public/") {
            name = "PaperMC"
        }
        maven("https://repo.jpenilla.xyz/snapshots") {
            name = "jmp"
        }
        maven("https://maven.architectury.dev/") {
            name = "architectury"
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("xyz.jpenilla.quiet-fabric-loom-repositories") version "1.19.350"
    // https://projects.neoforged.net/neoforged/moddevgradle
    id("net.neoforged.moddev.repositories") version "2.0.149"
}

dependencyResolutionManagement {
    repositories {
        maven("https://api.modrinth.com/maven") {
            mavenContent {
                includeGroup("maven.modrinth")
            }
        }
        mavenCentral {
            mavenContent { releasesOnly() }
        }
        maven("https://repo.papermc.io/repository/maven-public/") {
            name = "PaperMC"
        }
        maven("https://maven.shedaniel.me/")
        maven("https://maven.terraformersmc.com/releases/")
        maven("https://maven.architectury.dev/") {
            name = "architectury"
        }
        // NeoForge 26.4 port PR builds: https://github.com/neoforged/NeoForge/pull/3748
        maven("https://prmaven.neoforged.net/NeoForge/pr3748") {
            name = "NeoForge PR 3748"
            mavenContent {
                includeModule("net.neoforged", "neoforge")
            }
        }
    }
    versionCatalogs {
        create("fabricApiLibs") {
            from("net.fabricmc.fabric-api:fabric-api-catalog:${providers.gradleProperty("fabric_api_version").get()}")
        }
    }
}

rootProject.name = "Moonrise"

include("fabric")
findProject(":fabric")!!.name = "Moonrise-Fabric"
include("neoforge")
findProject(":neoforge")!!.name = "Moonrise-NeoForge"

// includeBuild("../YamlConfig") // Uncomment to use local YamlConfig
// includeBuild("../ConcurrentUtil") // Uncomment to use local ConcurrentUtil
