plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral {
        mavenContent { releasesOnly() }
    }
    maven("https://maven.fabricmc.net/")
    maven("https://maven.architectury.dev/")
}

dependencies {
    implementation("net.fabricmc:access-widener:2.1.0")
    implementation("dev.architectury:at:1.0.1")
    implementation("com.gradleup.shadow:com.gradleup.shadow.gradle.plugin:9.6.1")
    implementation("me.modmuss50.mod-publish-plugin:me.modmuss50.mod-publish-plugin.gradle.plugin:2.2.1")
    implementation("xyz.jpenilla.resource-factory:xyz.jpenilla.resource-factory.gradle.plugin:1.5.0")
}
