plugins {
    id("fabric-loom") version "1.9-SNAPSHOT"
}

val minecraftVersion: String = property("minecraft_version") as String
val yarnMappings: String = property("yarn_mappings") as String
val loaderVersion: String = property("loader_version") as String
val fabricVersion: String = property("fabric_version") as String

base {
    archivesName.set("qyik-vision")
}

dependencies {
    minecraft("com.mojang:minecraft:${minecraftVersion}")
    mappings("net.fabricmc:yarn:${yarnMappings}:v2")
    modImplementation("net.fabricmc:fabric-loader:${loaderVersion}")

    // Fabric API modules
    modImplementation("net.fabricmc.fabric-api:fabric-api:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-rendering-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-lifecycle-events-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-resource-loader-v0:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-events-interaction-v0:${fabricVersion}")

    // Sister module dependency (compileOnly so it's optional at runtime)
    compileOnly(project(":mod-optimize"))
}

loom {
    splitEnvironmentSourceSets()

    mods {
        register("qyik-vision") {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }

    runs {
        named("client") {
            ideConfigGenerated(true)
            vmArgs("-Xmx4G")
        }
        named("server") {
            ideConfigGenerated(true)
        }
    }
}

tasks.processResources {
    inputs.property("version", project.version)

    filesMatching("fabric.mod.json") {
        expand(
            "version" to project.version,
            "minecraft_version" to minecraftVersion,
            "loader_version" to loaderVersion
        )
    }
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

tasks.jar {
    from("LICENSE") {
        rename { "${it}_${base.archivesName.get()}" }
    }
}
