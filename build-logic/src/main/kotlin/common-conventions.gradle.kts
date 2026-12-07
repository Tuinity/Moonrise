plugins {
    id("java-library")
}

val getGitCommit = providers.exec {
    commandLine("git", "rev-parse", "--short", "HEAD")
}.standardOutput.asText.map { it.trim() }

version = version.toString() + "+" + getGitCommit.get()

java {
    withSourcesJar()

    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:${providers.gradleProperty("junit_version").get()}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// make build reproducible
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}

tasks.named<Jar>("jar").configure {
    val archivesBaseName = isolated.rootProject.name
    val licenseFile = isolated.rootProject.projectDirectory.file("LICENSE.md")
    from(licenseFile) {
        rename { "${it}_${archivesBaseName}" }
    }
}
