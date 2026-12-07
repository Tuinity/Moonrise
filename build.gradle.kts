plugins {
    id("common-conventions")
    id("net.neoforged.moddev")
    id("xyz.jpenilla.quiet-fabric-loom-companion")
}

val aw2at = Aw2AtTask.configureDefault(
    project,
    layout.projectDirectory.file("src/main/resources/moonrise.accesswidener").asFile,
    sourceSets.main.get()
)

sourceSets.create("lithium")
sourceSets.create("architectury")

neoForge {
    neoFormVersion = libs.versions.neoform.get()
    validateAccessTransformers = true
    accessTransformers.files.setFrom(aw2at.flatMap { t -> t.outputFile })
    addModdingDependenciesTo(sourceSets.getByName("lithium"))
    addModdingDependenciesTo(sourceSets.getByName("architectury"))
}

dependencies {
    compileOnly(libs.mixin)
    compileOnly(libs.mixinExtras)
    compileOnly(libs.asm)

    api(libs.leafpile.common)
    api(libs.leafpile.concurrentutil)
    api(libs.leafpile.profiler)
    api(libs.leafpile.sampler)
    api(libs.leafpile.yamlconfig)
    api(libs.leafpile.ioutil)

    compileOnly(libs.clothConfig.common)

    "lithiumCompileOnly"(libs.lithium.neoforge)
    "architecturyCompileOnly"(libs.architectury)
    compileOnly(sourceSets.getByName("lithium").output)
}
