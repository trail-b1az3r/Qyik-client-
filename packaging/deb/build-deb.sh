#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# build-deb.sh - Build a .deb package for Qyik Client
# =============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

# Package metadata
PKG_NAME="qyik-client"
PKG_VERSION="${QYIK_VERSION:-0.1.0}"
PKG_ARCH="amd64"
PKG_MAINTAINER="Qyik Team <dev@qyik.com>"
PKG_DESCRIPTION="High-performance Minecraft client with custom Vulkan renderer"

# Build paths
BUILD_DIR="${PROJECT_ROOT}/dist/deb-build"
PKG_DIR="${BUILD_DIR}/${PKG_NAME}_${PKG_VERSION}_${PKG_ARCH}"
OUTPUT_DIR="${PROJECT_ROOT}/dist"

echo "=== Building Qyik Client .deb package ==="
echo "Version: ${PKG_VERSION}"
echo "Architecture: ${PKG_ARCH}"

# Clean previous build
rm -rf "${BUILD_DIR}"
mkdir -p "${OUTPUT_DIR}"

# Create directory structure
mkdir -p "${PKG_DIR}/DEBIAN"
mkdir -p "${PKG_DIR}/opt/qyik-client"
mkdir -p "${PKG_DIR}/opt/qyik-client/lib"
mkdir -p "${PKG_DIR}/opt/qyik-client/mods"
mkdir -p "${PKG_DIR}/usr/share/applications"
mkdir -p "${PKG_DIR}/usr/share/icons/hicolor/256x256/apps"
mkdir -p "${PKG_DIR}/usr/local/bin"

# --- Install launcher JAR ---
LAUNCHER_JAR="$(find "${PROJECT_ROOT}/launcher/build/libs" -name '*.jar' -not -name '*-sources.jar' | head -1)"
if [ -z "${LAUNCHER_JAR}" ]; then
    echo "ERROR: Launcher JAR not found. Run './gradlew build' first." >&2
    exit 1
fi
cp "${LAUNCHER_JAR}" "${PKG_DIR}/opt/qyik-client/qyik-launcher.jar"
echo "Installed launcher: $(basename "${LAUNCHER_JAR}")"

# --- Install mod JARs ---
for mod_dir in mod-optimize mod-hacks mod-vision mod-water-physics mod-water-entity; do
    MOD_JAR="$(find "${PROJECT_ROOT}/${mod_dir}/build/libs" -name '*.jar' -not -name '*-sources.jar' -not -name '*-dev.jar' 2>/dev/null | head -1)"
    if [ -n "${MOD_JAR}" ]; then
        cp "${MOD_JAR}" "${PKG_DIR}/opt/qyik-client/mods/"
        echo "Installed mod: $(basename "${MOD_JAR}")"
    else
        echo "WARNING: No JAR found for ${mod_dir}, skipping."
    fi
done

# --- Install vulkan renderer JAR ---
VK_JAR="$(find "${PROJECT_ROOT}/vulkan-renderer/build/libs" -name '*.jar' -not -name '*-sources.jar' 2>/dev/null | head -1)"
if [ -n "${VK_JAR}" ]; then
    cp "${VK_JAR}" "${PKG_DIR}/opt/qyik-client/qyik-vulkan-renderer.jar"
    echo "Installed vulkan renderer JAR: $(basename "${VK_JAR}")"
fi

# --- Install native Vulkan library ---
NATIVE_LIB="$(find "${PROJECT_ROOT}/vulkan-renderer/build" -name 'libqyik_vulkan.so' 2>/dev/null | head -1)"
if [ -n "${NATIVE_LIB}" ]; then
    cp "${NATIVE_LIB}" "${PKG_DIR}/opt/qyik-client/lib/"
    echo "Installed native library: libqyik_vulkan.so"
else
    echo "WARNING: Native Vulkan library not found."
fi

# --- Create launcher wrapper script ---
cat > "${PKG_DIR}/opt/qyik-client/qyik-client" <<'WRAPPER'
#!/usr/bin/env bash
exec java \
    -Djava.library.path=/opt/qyik-client/lib \
    --add-opens javafx.graphics/javafx.scene=ALL-UNNAMED \
    --add-opens javafx.controls/javafx.scene.control.skin=ALL-UNNAMED \
    -jar /opt/qyik-client/qyik-launcher.jar "$@"
WRAPPER
chmod 755 "${PKG_DIR}/opt/qyik-client/qyik-client"

# --- Create symlink in /usr/local/bin ---
ln -sf /opt/qyik-client/qyik-client "${PKG_DIR}/usr/local/bin/qyik-client"

# --- Create desktop entry ---
cat > "${PKG_DIR}/usr/share/applications/qyik-client.desktop" <<'DESKTOP'
[Desktop Entry]
Type=Application
Name=Qyik Client
GenericName=Minecraft Client
Comment=High-performance Minecraft client with custom Vulkan renderer
Exec=/opt/qyik-client/qyik-client
Icon=qyik-client
Terminal=false
Categories=Game;
Keywords=minecraft;client;launcher;vulkan;
StartupWMClass=com-qyik-launcher-QyikLauncher
MimeType=x-scheme-handler/qyik;
DESKTOP

# --- Install icon (if available) ---
if [ -f "${PROJECT_ROOT}/assets/icon.png" ]; then
    cp "${PROJECT_ROOT}/assets/icon.png" "${PKG_DIR}/usr/share/icons/hicolor/256x256/apps/qyik-client.png"
fi

# --- DEBIAN control file ---
INSTALLED_SIZE="$(du -sk "${PKG_DIR}" | cut -f1)"
cat > "${PKG_DIR}/DEBIAN/control" <<CONTROL
Package: ${PKG_NAME}
Version: ${PKG_VERSION}
Section: games
Priority: optional
Architecture: ${PKG_ARCH}
Depends: openjdk-17-jre | openjdk-21-jre, libvulkan1, libglfw3
Recommends: vulkan-tools, mesa-vulkan-drivers
Installed-Size: ${INSTALLED_SIZE}
Maintainer: ${PKG_MAINTAINER}
Homepage: https://github.com/qyik/qyik-client
Description: ${PKG_DESCRIPTION}
 Qyik Client is a feature-rich Minecraft client and launcher featuring
 a custom Vulkan-based renderer for improved graphics performance,
 optimization mods, and additional gameplay modules.
 .
 Supports Minecraft versions 1.20.1-1.20.4 and 1.21.1-1.21.10.
CONTROL

# --- Post-install script ---
cp "${SCRIPT_DIR}/postinst" "${PKG_DIR}/DEBIAN/postinst"
chmod 755 "${PKG_DIR}/DEBIAN/postinst"

# --- Build the .deb ---
echo "Building .deb package..."
dpkg-deb --build --root-owner-group "${PKG_DIR}" "${OUTPUT_DIR}/${PKG_NAME}_${PKG_VERSION}_${PKG_ARCH}.deb"

echo "=== Package built successfully ==="
echo "Output: ${OUTPUT_DIR}/${PKG_NAME}_${PKG_VERSION}_${PKG_ARCH}.deb"

# Verify
dpkg-deb --info "${OUTPUT_DIR}/${PKG_NAME}_${PKG_VERSION}_${PKG_ARCH}.deb"
