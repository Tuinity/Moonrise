import me.modmuss50.mpp.platforms.curseforge.Curseforge
import net.fabricmc.loom.task.RunGameTask
import xyz.jpenilla.resourcefactory.fabric.Environment

plugins {
    id("xyz.jpenilla.quiet-fabric-loom")
    `maven-publish`
    id("platform-conventions")
    id("xyz.jpenilla.resource-factory-fabric-convention")
}

val gui = providers.gradleProperty("enable_gui").get() == "true"
if (gui) {
    sourceSets.create("gui")
}

dependencies {
    minecraft(libs.fabricMinecraft)
    implementation(libs.fabricLoader)
    testImplementation(libs.fabricLoader.junit)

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
        add("guiCompileOnly", project(":"))
        runtimeOnly(sourceSets.named("gui").get().output)
        shadow(sourceSets.named("gui").get().output)
        add("guiImplementation", libs.clothConfig.fabric)
        runtimeOnly(libs.clothConfig.fabric)
        include(libs.clothConfig.fabric)
        add("guiImplementation", libs.modmenu)
        runtimeOnly(libs.modmenu)
    }

    implementation(platform(fabricApiLibs.bom))
    implementation(fabricApiLibs.command.api.v2)
    implementation(fabricApiLibs.lifecycle.events.v1)
    include(fabricApiLibs.command.api.v2)
    include(fabricApiLibs.base)
}

if (gui) {
    afterEvaluate {
        configurations.named("guiCompileOnly") {
            extendsFrom(configurations.getByName("minecraftNamedCompile"))
        }
    }
}

fabricModJson {
    val githubUrl = providers.gradleProperty("github_url").get()
    id = "moonrise"
    name = isolated.rootProject.name
    author("Spottedleaf")
    contact {
        issues = "$githubUrl/issues"
        sources = githubUrl
        homepage = "https://www.curseforge.com/minecraft/mc-mods/moonrise"
        extra.put("discord", "https://discord.gg/tuinity")
    }
    license("GPL-3.0-only")
    icon("assets/moonrise/icon.png")
    environment = Environment.ANY
    entrypoint("modmenu", "ca.spottedleaf.moonrise.fabric.MoonriseModMenuHook")
    mainEntrypoint("ca.spottedleaf.moonrise.fabric.MoonriseFabric")
    clientEntrypoint("ca.spottedleaf.moonrise.fabric.MoonriseFabricClient")
    mixin("moonrise.mixins.json")
    mixin("moonrise-fabric.mixins.json")
    accessWidener = "moonrise.accesswidener"

    depends("fabricloader", ">=${libs.versions.fabricLoader.get()}")
    depends("minecraft", "26.4-alpha.10")
    depends("fabric-command-api-v2", "*")

    breaks("notenoughcrashes", "*")
    breaks("starlight", "*")
    breaks("scalablelux", "*")
    breaks("c2me", "*")

    custom("lithium:options", simpleCustomValueMap(ModMetadata.disabledLithiumOptions.associateWith { false }))
    custom("ferritecore:disabled_options", simpleCustomValueList(ModMetadata.disabledFerriteCoreOptions))
}

tasks.jar {
    archiveClassifier = "slim"
}

tasks.shadowJar {
    archiveClassifier.set("")
    configurations = listOf(project.configurations.getByName("shadow"))
    relocate("ca.spottedleaf.concurrentutil", "ca.spottedleaf.moonrise.libs.ca.spottedleaf.concurrentutil")
    relocate("ca.spottedleaf.yamlconfig", "ca.spottedleaf.moonrise.libs.ca.spottedleaf.yamlconfig")
    relocate("org.yaml.snakeyaml", "ca.spottedleaf.moonrise.libs.org.yaml.snakeyaml")
}

publishMods {
    file = tasks.shadowJar.flatMap { it.archiveFile }
    modLoaders = listOf("fabric")

    modrinth {
        incompatible(
            "notenoughcrashes",
            "starlight",
            "scalablelux",
            "c2me-fabric"
        )
    }
    // only registered by the root project for full MC releases
    platforms.withType<Curseforge>().configureEach {
        incompatible(
            "not-enough-crashes",
            "starlight",
            "scalablelux",
            "c2me"
        )
    }
}

loom {
    accessWidenerPath.set(isolated.rootProject.projectDirectory.file("src/main/resources/moonrise.accesswidener"))
    runs.configureEach {
        generateRunConfig = true
    }
    mods {
        create("main") {
            sourceSet("main")
            sourceSet("main", ":")
            sourceSet("lithium", ":")
            sourceSet("architectury", ":")
        }
    }
}

loom.runs.configureEach {
    runConfigCommon.systemProperties.get().forEach { (key, value) ->
        systemProperties.put(key, value)
    }
    runConfigCommon.jvmArgs.get().forEach {
        jvmArguments.add(it)
    }
}

// Compatibility-testing runs: each mod is only loaded in its dedicated client/server run.
fun Project.compatRuns(name: String, dependency: Any) {
    val mods = configurations.create(name)
    dependencies.add(name, dependency)
    val suffix = name.replaceFirstChar { it.uppercase() }
    loom {
        runs {
            register("${name}Client") {
                client()
            }
            register("${name}Server") {
                server()
            }
        }
    }
    for (runName in listOf("run${suffix}Client", "run${suffix}Server")) {
        tasks.named(runName, RunGameTask::class.java) {
            (classpath as ConfigurableFileCollection).from(mods)
        }
    }
}

compatRuns("lithium", libs.lithium.fabric)
compatRuns("architectury", libs.architectury.fabric)
