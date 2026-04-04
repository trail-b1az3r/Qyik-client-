plugins {
    id("fabric-loom") version "1.9-SNAPSHOT"
    id("java")
}

version = "1.0.0"
group = "com.qyik.waterentity"

val minecraftVersion: String = property("minecraft_version") as String
val yarnMappings: String = property("yarn_mappings") as String
val loaderVersion: String = property("loader_version") as String
val fabricApiVersion: String = property("fabric_version") as String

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
