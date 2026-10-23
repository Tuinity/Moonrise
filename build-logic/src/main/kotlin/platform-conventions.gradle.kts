import me.modmuss50.mpp.ReleaseType

plugins {
    id("common-conventions")
    id("com.gradleup.shadow")
    id("me.modmuss50.mod-publish-plugin")
}

extensions.create<RunConfigCommon>("runConfigCommon")
extensions.configure<RunConfigCommon>("runConfigCommon") {
    systemProperties.put("mixin.debug", "true")
    systemProperties.put("Moonrise.MaxViewDistance", "128")
    jvmArgs.addAll(listOf("-XX:+UseZGC", "-XX:+ZGenerational", "-XX:+UseDynamicNumberOfGCThreads", "-XX:-ZUncommit"))
}

configurations.create("libs")
configurations.named("shadow") {
    extendsFrom(configurations.getByName("libs"))
}
configurations.named("implementation") {
    extendsFrom(configurations.getByName("libs"))
}

tasks.shadowJar {
    dependencies {
        // Do not bundle these Minecraft-provided dependencies of LeafPile
        exclude(dependency("it.unimi.dsi:fastutil:.*"))
        exclude(dependency("org.slf4j:slf4j-api:.*"))
        exclude(dependency("net.java.dev.jna:jna:.*"))
    }
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
}

publishMods {
    val version = project.version.toString()
    type = when {
        version.contains("-alpha.") -> ReleaseType.ALPHA
        version.contains("-beta.") -> ReleaseType.BETA
        else -> ReleaseType.STABLE
    }
    changelog = providers.environmentVariable("RELEASE_NOTES")

    val supportedMcVersions = providers.gradleProperty("supported_minecraft_versions").get().split(',')
    // CurseForge does not list individual snapshot/pre-release versions, so only publish there for full releases
    val allMcReleases = supportedMcVersions.all { it.matches(Regex("""\d+(\.\d+)+""")) }

    modrinth {
        projectId = "KOHu7RCS"
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        minecraftVersions = supportedMcVersions
        environment = CLIENT_OR_SERVER_PREFERS_BOTH
    }

    if (allMcReleases) {
        curseforge {
            projectId = "1096335"
            accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
            minecraftVersions = supportedMcVersions
            client = true
            server = true
        }
    }
}
