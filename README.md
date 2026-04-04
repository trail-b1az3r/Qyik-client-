# Qyik Client

High-performance Minecraft client with a custom Vulkan renderer, optimization mods, and a full-featured JavaFX launcher.

## Features

- **Custom Vulkan Renderer** - Native JNI-based renderer using Vulkan for significantly improved graphics performance over the default OpenGL pipeline
- **Optimization Mod** - Fabric mod that improves frame rates, reduces memory usage, and optimizes chunk rendering
- **Qyik 20:20 Vision** - Distant Horizons/Voxy-style LOD mod with atmospheric scattering, seamless terrain transitions, and render distances up to 512 chunks
- **Water Wave Physics** - Reactive client-side water simulation with real wave propagation, reflections, caustics, foam, and custom GLSL shaders
- **Water Entity Physics** - Physics Mod Pro-style open-source addon: boats ride waves, items float and drift, entities get pushed by currents
- **Hacks Module** - Gameplay utility mod with configurable keybinds and modules (see disclaimer below)
- **Launcher** - JavaFX-based launcher with Modrinth mod browser, profile management, and mod configuration
- **Multi-version Support** - Compatible with Minecraft 1.20.1-1.20.4 and 1.21.1-1.21.10

## Project Structure

```
qyik-client/
├── launcher/           # JavaFX launcher application
├── mod-optimize/       # Fabric optimization mod (Sodium-like)
├── mod-hacks/          # Fabric gameplay utilities mod
├── mod-vision/         # Qyik 20:20 Vision - LOD terrain rendering
├── mod-water-physics/  # Reactive water wave simulation + shaders
├── mod-water-entity/   # Water entity physics (boats, items, mobs)
├── vulkan-renderer/    # Vulkan renderer (C++/JNI + Java bindings)
├── flatpak/            # Flatpak packaging manifest and metadata
└── packaging/deb/      # Debian packaging scripts
```

## Building from Source

### Prerequisites

- JDK 17 or later (Temurin recommended)
- Gradle (wrapper included)
- CMake 3.16+
- Vulkan SDK / development headers
- GLFW3 development libraries
- GLM (header-only math library)

### Install dependencies (Ubuntu/Debian)

```bash
sudo apt-get install openjdk-17-jdk libvulkan-dev libglfw3-dev libglm-dev cmake build-essential
```

### Build

```bash
# Build everything (Java modules + native Vulkan library)
./gradlew build

# Build only the launcher
./gradlew :launcher:build

# Build only mods
./gradlew :mod-optimize:build :mod-hacks:build

# Run tests
./gradlew test
```

The native Vulkan renderer is built automatically via CMake as part of the `vulkan-renderer` Gradle module.

## Installation

### Debian / Ubuntu (.deb)

Download the `.deb` package from [Releases](https://github.com/qyik/qyik-client/releases), then:

```bash
sudo dpkg -i qyik-client_*.deb
sudo apt-get install -f   # resolve dependencies if needed
```

Or build the package locally:

```bash
./gradlew build
bash packaging/deb/build-deb.sh
sudo dpkg -i dist/qyik-client_*.deb
```

### Flatpak

```bash
flatpak-builder --install --user flatpak-build flatpak/com.qyik.Client.yml
flatpak run com.qyik.Client
```

### Run directly

```bash
./gradlew :launcher:run
```

## Screenshots

<!-- Replace with actual screenshots -->
*Screenshots coming soon.*

## License

See [LICENSE](LICENSE) for details.

## Disclaimer

The **hacks module** (`mod-hacks`) is provided strictly for use in singleplayer worlds and on servers where you have explicit authorization from the server owner. Using gameplay modification tools on public servers without permission may violate server rules and Minecraft's Terms of Service. The authors of Qyik Client are not responsible for any misuse of this module.
