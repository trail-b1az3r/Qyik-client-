plugins {
    id("fabric-loom") version "1.9-SNAPSHOT"
    id("java")
}

version = "1.0.0"
group = "com.qyik.waterentity"

val minecraftVersion = "1.21.4"
val yarnMappings = "1.21.4+build.8"
val loaderVersion = "0.16.10"
val fabricApiVersion = "0.114.0+1.21.4"

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings("net.fabricmc:yarn:$yarnMappings:v2")
    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    modImplementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    // Depend on the qyik-water-physics module for wave simulation access
    implementation(project(":mod-water-physics"))
}

loom {
    runs {
        named("client") {
            client()
            configName = "Fabric Client"
            ideConfigGenerated(true)
            runDir("run")
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
    withSourcesJar()
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}
