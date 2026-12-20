import me.modmuss50.mpp.platforms.curseforge.Curseforge

plugins {
    id("net.neoforged.moddev")
    `maven-publish`
    id("platform-conventions")
    id("xyz.jpenilla.resource-factory-neoforge-convention")
}

val aw2at = Aw2AtTask.configureDefault(
    getProject(),
    isolated.rootProject.projectDirectory.file("src/main/resources/moonrise.accesswidener").asFile,
    sourceSets.main.get()
)

neoForge {
    version = libs.versions.neoforge.get()
    validateAccessTransformers = true
    accessTransformers.files.setFrom(aw2at.flatMap { t -> t.getOutputFile() })
    mods {
        register("moonrise") {
            sourceSet(sourceSets.main.get())
            sourceSet(rootProject.sourceSets.main.get())
            sourceSet(rootProject.sourceSets.getByName("lithium"))
            sourceSet(rootProject.sourceSets.getByName("architectury"))
        }
    }
    runs {
        register("client") {
            client()
        }
        register("server") {
            server()
        }
    }
    unitTest {
        enable()
        testedMod = mods.named("moonrise")
    }
}

val gui = providers.gradleProperty("enable_gui").get() == "true"

dependencies {
    runtimeOnly(rootProject.sourceSets.main.get().output)
    runtimeOnly(rootProject.sourceSets.getByName("lithium").output)
    runtimeOnly(rootProject.sourceSets.getByName("architectury").output)
    shadow(project(":"))
    shadow(rootProject.sourceSets.getByName("lithium").output)
    shadow(rootProject.sourceSets.getByName("architectury").output)
    compileOnly(project(":"))

    libs(libs.leafpile.profiler)
    libs(libs.leafpile.sampler)
    libs(libs.leafpile.yamlconfig)
    libs(libs.leafpile.ioutil)

    if (gui) {
        implementation(libs.clothConfig.neoforge)
        jarJar(libs.clothConfig.neoforge)
    } else {
        compileOnly(libs.clothConfig.neoforge)
    }
}

neoForgeModsToml {
    val githubUrl = providers.gradleProperty("github_url").get()
    license = "GPLv3"
    issueTrackerUrl = githubUrl
    showAsResourcePack = false
    iconFile = "assets/moonrise/icon.png"

    conventionMod("moonrise") {
        displayName = isolated.rootProject.name
        displayUrl = githubUrl
        authors = "Spottedleaf"
        custom.put("displayTest", simpleCustomValue("IGNORE_ALL_VERSION"))
        custom.put("ferritecore:disabled_options", simpleCustomValueList(ModMetadata.disabledFerriteCoreOptions))

        dependencies {
            required("neoforge", "[${libs.versions.neoforge.get()},)")
            required("minecraft", "[26.4.1,26.5)")

            incompatible("notenoughcrashes")
            incompatible("starlight")
            incompatible("scalablelux") // Starlight fork
            incompatible("canary") // unofficial Lithium port
            incompatible("c2me")
        }
    }

    mixins("moonrise.mixins.json", "moonrise-neoforge.mixins.json")

    custom.put("lithium:options", simpleCustomValueMap(ModMetadata.disabledLithiumOptions.associateWith { false }))
}

tasks.jar {
    archiveClassifier = "slim"
}

tasks.shadowJar {
    archiveClassifier = "all"
    destinationDirectory = layout.buildDirectory.dir("libs")
    configurations = listOf(project.configurations.getByName("shadow"))
    relocate("ca.spottedleaf.concurrentutil", "ca.spottedleaf.moonrise.libs.ca.spottedleaf.concurrentutil")
    relocate("ca.spottedleaf.yamlconfig", "ca.spottedleaf.moonrise.libs.ca.spottedleaf.yamlconfig")
    relocate("org.yaml.snakeyaml", "ca.spottedleaf.moonrise.libs.org.yaml.snakeyaml")
}

val productionJar = tasks.register<Zip>("productionJar") {
    archiveClassifier = ""
    archiveExtension = "jar"
    destinationDirectory = layout.buildDirectory.dir("libs")
    from(tasks.jarJar)
    from(zipTree(tasks.shadowJar.flatMap { it.archiveFile }))
}

tasks.assemble {
    dependsOn(productionJar)
}

publishMods {
    file = productionJar.flatMap { it.archiveFile }
    modLoaders = listOf("neoforge")

    modrinth {
        incompatible(
            "notenoughcrashes",
            "starlight-neoforge",
            "scalablelux",
            "canary",
            "c2me-neoforge"
        )
    }
    // only registered by the root project for full MC releases
    platforms.withType<Curseforge>().configureEach {
        incompatible(
            "not-enough-crashes-forge",
            "starlight-neoforge",
            "scalablelux",
            "canary",
            "c2me"
        )
    }
}

neoForge.runs.configureEach {
    runConfigCommon.systemProperties.get().forEach { (k, v) ->
        systemProperties.put(k, v)
    }
    runConfigCommon.jvmArgs.get().forEach {
        jvmArguments.add(it)
    }
}

// MDG run tasks don't forward stdin by default; attach it so the server console accepts commands.
tasks.withType<JavaExec>().configureEach {
    standardInput = System.`in`
}

// Compatibility-testing runs: each mod is only loaded in its dedicated client/server run.
fun Project.compatRuns(name: String, dependency: Any) {
    val compatSourceSet = sourceSets.create("${name}Compat")
    configurations.named(compatSourceSet.runtimeClasspathConfigurationName) {
        extendsFrom(configurations.getByName(sourceSets.main.get().runtimeClasspathConfigurationName))
    }
    dependencies.add(compatSourceSet.runtimeOnlyConfigurationName, dependency)
    neoForge {
        runs {
            register("${name}Client") {
                client()
                disableIdeRun()
                sourceSet = compatSourceSet
            }
            register("${name}Server") {
                server()
                disableIdeRun()
                sourceSet = compatSourceSet
            }
        }
    }
}

compatRuns("lithium", libs.lithium.neoforge)
compatRuns("architectury", libs.architectury.neoforge)
