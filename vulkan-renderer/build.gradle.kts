plugins {
    java
}

val lwjglVersion: String = property("lwjgl_version") as String

// Detect OS for native library classifier
val lwjglNatives: String = run {
    val osName = System.getProperty("os.name").lowercase()
    val osArch = System.getProperty("os.arch")
    when {
        osName.contains("linux") -> if (osArch == "aarch64") "natives-linux-arm64" else "natives-linux"
        osName.contains("windows") -> if (osArch.contains("64")) "natives-windows" else "natives-windows-x86"
        osName.contains("mac") || osName.contains("darwin") ->
            if (osArch == "aarch64") "natives-macos-arm64" else "natives-macos"
        else -> throw GradleException("Unsupported OS: $osName")
    }
}

base {
    archivesName.set("qyik-vulkan-renderer")
}

// Source sets for JNI Java classes
sourceSets {
    main {
        java {
            srcDir("src/main/java")
        }
        resources {
            srcDir("src/main/resources")
            // Include compiled native libraries in the jar
            srcDir(layout.buildDirectory.dir("natives"))
        }
    }
}

dependencies {
    // LWJGL core + Vulkan bindings
    implementation(platform("org.lwjgl:lwjgl-bom:${lwjglVersion}"))
    implementation("org.lwjgl:lwjgl")
    implementation("org.lwjgl:lwjgl-vulkan")
    implementation("org.lwjgl:lwjgl-shaderc")
    implementation("org.lwjgl:lwjgl-glfw")
    implementation("org.lwjgl:lwjgl-stb")
    implementation("org.lwjgl:lwjgl-vma")

    // Native runtimes
    runtimeOnly("org.lwjgl:lwjgl::${lwjglNatives}")
    runtimeOnly("org.lwjgl:lwjgl-shaderc::${lwjglNatives}")
    runtimeOnly("org.lwjgl:lwjgl-glfw::${lwjglNatives}")
    runtimeOnly("org.lwjgl:lwjgl-stb::${lwjglNatives}")
    runtimeOnly("org.lwjgl:lwjgl-vma::${lwjglNatives}")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// ---------------------------------------------------------------------------
// JNI header generation
// ---------------------------------------------------------------------------
val jniHeaderDir = layout.buildDirectory.dir("generated/jni-headers")

tasks.register<JavaCompile>("generateJniHeaders") {
    group = "build"
    description = "Compile JNI Java classes and generate C/C++ header files"

    source = sourceSets["main"].java
    classpath = sourceSets["main"].compileClasspath
    destinationDirectory.set(layout.buildDirectory.dir("classes/jni"))

    options.compilerArgs.addAll(listOf(
        "-h", jniHeaderDir.get().asFile.absolutePath
    ))
}

// ---------------------------------------------------------------------------
// Native CMake build
// ---------------------------------------------------------------------------
val nativeSrcDir = file("src/main/cpp")
val nativeBuildDir = layout.buildDirectory.dir("cmake-build")
val nativeOutputDir = layout.buildDirectory.dir("natives/com/qyik/vulkan/native")

tasks.register<Exec>("cmakeConfigure") {
    group = "native"
    description = "Configure the native Vulkan renderer with CMake"
    dependsOn("generateJniHeaders")

    doFirst {
        nativeBuildDir.get().asFile.mkdirs()
    }

    workingDir(nativeBuildDir)
    commandLine(
        "cmake",
        nativeSrcDir.absolutePath,
        "-DCMAKE_BUILD_TYPE=Release",
        "-DJNI_HEADER_DIR=${jniHeaderDir.get().asFile.absolutePath}",
        "-DJAVA_HOME=${System.getProperty("java.home")}"
    )
}

tasks.register<Exec>("cmakeBuild") {
    group = "native"
    description = "Compile Vulkan C++ code into a shared library"
    dependsOn("cmakeConfigure")

    workingDir(nativeBuildDir)
    commandLine("cmake", "--build", ".", "--config", "Release", "--parallel")

    doLast {
        // Copy built .so / .dll / .dylib into resources so it ends up on the classpath
        val outputDir = nativeOutputDir.get().asFile
        outputDir.mkdirs()
        val buildDir = nativeBuildDir.get().asFile
        buildDir.walkTopDown()
            .filter { it.extension in listOf("so", "dll", "dylib") }
            .forEach { lib ->
                lib.copyTo(outputDir.resolve(lib.name), overwrite = true)
                logger.lifecycle("Copied native library: ${lib.name} -> ${outputDir.absolutePath}")
            }
    }
}

// Wire native build into the normal Java build lifecycle
tasks.named("processResources") {
    dependsOn("cmakeBuild")
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "Qyik Vulkan Renderer",
            "Implementation-Version" to version
        )
    }
}
