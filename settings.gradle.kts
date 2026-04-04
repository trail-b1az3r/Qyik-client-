pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "qyik-client"

include("launcher")
include("mod-optimize")
include("mod-hacks")
include("mod-vision")
include("mod-water-physics")
include("mod-water-entity")
include("vulkan-renderer")
