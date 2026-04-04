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
include("vulkan-renderer")
