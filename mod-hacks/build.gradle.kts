plugins {
    id("fabric-loom") version "1.9-SNAPSHOT"
}

val minecraftVersion: String = property("minecraft_version") as String
val yarnMappings: String = property("yarn_mappings") as String
val loaderVersion: String = property("loader_version") as String
val fabricVersion: String = property("fabric_version") as String

base {
    archivesName.set("qyik-hacks")
}

dependencies {
    minecraft("com.mojang:minecraft:${minecraftVersion}")
    mappings("net.fabricmc:yarn:${yarnMappings}:v2")
    modImplementation("net.fabricmc:fabric-loader:${loaderVersion}")

    // Fabric API
    modImplementation("net.fabricmc.fabric-api:fabric-api:${fabricVersion}")

    // Fabric API modules used by hacks
    modImplementation("net.fabricmc.fabric-api:fabric-networking-api-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-key-binding-api-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-rendering-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-lifecycle-events-v1:${fabricVersion}")
    modImplementation("net.fabricmc.fabric-api:fabric-command-api-v2:${fabricVersion}")

    // Depend on mod-optimize for shared utilities and base classes
    implementation(project(":mod-optimize"))
}

loom {
    splitEnvironmentSourceSets()

    mods {
        register("qyik-hacks") {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }

    runs {
        named("client") {
            ideConfigGenerated(true)
            vmArgs("-Xmx2G")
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
    options.release.set(17)
}

tasks.jar {
    from("LICENSE") {
        rename { "${it}_${base.archivesName.get()}" }
    }
}
