plugins {
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

val javafxVersion: String by rootProject.extra(property("javafx_version") as String)
val gsonVersion: String by rootProject.extra(property("gson_version") as String)
val httpclient5Version: String by rootProject.extra(property("httpclient5_version") as String)
val controlsfxVersion: String by rootProject.extra(property("controlsfx_version") as String)
val launcherVersion: String by rootProject.extra(property("launcher_version") as String)

version = launcherVersion

javafx {
    version = property("javafx_version") as String
    modules("javafx.controls", "javafx.fxml", "javafx.web")
}

application {
    mainClass.set("com.qyik.launcher.QyikLauncher")
    applicationDefaultJvmArgs = listOf(
        "--add-opens", "javafx.graphics/javafx.scene=ALL-UNNAMED",
        "--add-opens", "javafx.controls/javafx.scene.control.skin=ALL-UNNAMED",
        "-Dprism.order=sw"
    )
}

dependencies {
    implementation("com.google.code.gson:gson:${gsonVersion}")
    implementation("org.apache.httpcomponents.client5:httpclient5:${httpclient5Version}")
    implementation("org.controlsfx:controlsfx:${controlsfxVersion}")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.jar {
    manifest {
        attributes(
            "Main-Class" to "com.qyik.launcher.QyikLauncher",
            "Implementation-Title" to "Qyik Launcher",
            "Implementation-Version" to version
        )
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) })
}

tasks.register<Exec>("packageDeb") {
    group = "distribution"
    description = "Build a .deb package using jpackage"
    dependsOn(tasks.jar)

    val jpackageOutputDir = layout.buildDirectory.dir("jpackage")
    val jarFile = tasks.jar.get().archiveFile.get().asFile

    doFirst {
        jpackageOutputDir.get().asFile.mkdirs()
    }

    commandLine(
        "jpackage",
        "--type", "deb",
        "--input", jarFile.parentFile.absolutePath,
        "--main-jar", jarFile.name,
        "--main-class", "com.qyik.launcher.QyikLauncher",
        "--name", "qyik-launcher",
        "--app-version", version.toString(),
        "--vendor", "Qyik",
        "--description", "Qyik Minecraft Client Launcher",
        "--dest", jpackageOutputDir.get().asFile.absolutePath,
        "--linux-shortcut",
        "--linux-menu-group", "Game",
        "--linux-deb-maintainer", "dev@qyik.com",
        "--java-options", "--add-opens javafx.graphics/javafx.scene=ALL-UNNAMED",
        "--java-options", "--add-opens javafx.controls/javafx.scene.control.skin=ALL-UNNAMED"
    )
}
