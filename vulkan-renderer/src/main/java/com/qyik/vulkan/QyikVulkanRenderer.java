package com.qyik.vulkan;

/**
 * JNI bridge to the QyikVulkan native renderer.
 *
 * <p>This class provides the Java-side API for initialising and driving the
 * custom Vulkan renderer that replaces the default OpenGL pipeline. All
 * rendering work is performed on the native side; this class simply
 * marshals data across the JNI boundary.</p>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * // During startup (on the render thread):
 * QyikVulkanRenderer.init(glfwWindowHandle);
 *
 * // Each frame:
 * QyikVulkanRenderer.beginFrame();
 * QyikVulkanRenderer.setCamera(x, y, z, yaw, pitch);
 * // ... submit chunks, entities, etc.
 * QyikVulkanRenderer.endFrame();
 *
 * // On shutdown:
 * QyikVulkanRenderer.shutdown();
 * }</pre>
 */
public final class QyikVulkanRenderer {

    // -----------------------------------------------------------------------
    // Native library loading
    // -----------------------------------------------------------------------

    private static boolean nativeLoaded = false;

    static {
        try {
            System.loadLibrary("qyik_vulkan");
            nativeLoaded = true;
        } catch (UnsatisfiedLinkError e) {
            System.err.println("[QyikVulkan] Failed to load native library: " + e.getMessage());
            nativeLoaded = false;
        }
    }

    private QyikVulkanRenderer() {
        // Static utility class -- not instantiable.
    }

    /**
     * Returns {@code true} if the native library was loaded successfully.
     */
    public static boolean isAvailable() {
        return nativeLoaded;
    }

    // -----------------------------------------------------------------------
    // Lifecycle
    // -----------------------------------------------------------------------

    /**
     * Initialise the Vulkan renderer for the given GLFW window.
     *
     * @param windowHandle a valid GLFW window pointer cast to {@code long}
     * @throws RuntimeException if Vulkan initialisation fails
     */
    public static void init(long windowHandle) {
        checkAvailable();
        nativeInit(windowHandle);
    }

    /**
     * Shut down the renderer and release all Vulkan resources.
     * Must be called before the GLFW window is destroyed.
     */
    public static void shutdown() {
        if (!nativeLoaded) return;
        nativeShutdown();
    }

    // -----------------------------------------------------------------------
    // Frame control
    // -----------------------------------------------------------------------

    /**
     * Begin a new frame. Acquires a swapchain image and starts command
     * buffer recording. Must be paired with {@link #endFrame()}.
     */
    public static void beginFrame() {
        checkAvailable();
        nativeBeginFrame();
    }

    /**
     * End the current frame. Submits the command buffer and presents the
     * rendered image to the screen.
     */
    public static void endFrame() {
        checkAvailable();
        nativeEndFrame();
    }

    // -----------------------------------------------------------------------
    // Chunk geometry
    // -----------------------------------------------------------------------

    /**
     * Upload or replace chunk geometry on the GPU.
     *
     * @param chunkX     chunk X coordinate (in chunk space)
     * @param chunkZ     chunk Z coordinate (in chunk space)
     * @param vertexData raw vertex data (matches the native ChunkVertex layout)
     * @param indexData  raw index data (uint32 indices)
     */
    public static void submitChunkGeometry(int chunkX, int chunkZ,
                                           byte[] vertexData, byte[] indexData) {
        checkAvailable();
        nativeSubmitChunkGeometry(chunkX, chunkZ, vertexData, indexData);
    }

    /**
     * Remove a chunk's geometry from the GPU.
     *
     * @param chunkX chunk X coordinate
     * @param chunkZ chunk Z coordinate
     */
    public static void removeChunk(int chunkX, int chunkZ) {
        checkAvailable();
        nativeRemoveChunk(chunkX, chunkZ);
    }

    // -----------------------------------------------------------------------
    // Entity rendering
    // -----------------------------------------------------------------------

    /**
     * Submit entity render data for the current frame.
     *
     * @param entityData serialised entity render commands
     */
    public static void renderEntities(byte[] entityData) {
        checkAvailable();
        nativeRenderEntities(entityData);
    }

    // -----------------------------------------------------------------------
    // Camera
    // -----------------------------------------------------------------------

    /**
     * Update the camera position and orientation.
     *
     * @param x     world X
     * @param y     world Y
     * @param z     world Z
     * @param yaw   horizontal rotation in degrees
     * @param pitch vertical rotation in degrees
     */
    public static void setCamera(float x, float y, float z, float yaw, float pitch) {
        checkAvailable();
        nativeSetCamera(x, y, z, yaw, pitch);
    }

    // -----------------------------------------------------------------------
    // Settings
    // -----------------------------------------------------------------------

    /**
     * Set the render distance in chunks.
     *
     * @param distance render distance (e.g. 12)
     */
    public static void setRenderDistance(int distance) {
        checkAvailable();
        nativeSetRenderDistance(distance);
    }

    // -----------------------------------------------------------------------
    // Performance metrics
    // -----------------------------------------------------------------------

    /**
     * Returns the duration of the last frame in milliseconds.
     */
    public static double getFrameTimeMs() {
        if (!nativeLoaded) return 0.0;
        return nativeGetFrameTimeMs();
    }

    /**
     * Returns the current frames-per-second estimate.
     */
    public static double getFps() {
        if (!nativeLoaded) return 0.0;
        return nativeGetFps();
    }

    // -----------------------------------------------------------------------
    // Native method declarations
    // -----------------------------------------------------------------------

    private static native void   nativeInit(long windowHandle);
    private static native void   nativeShutdown();
    private static native void   nativeBeginFrame();
    private static native void   nativeEndFrame();
    private static native void   nativeSubmitChunkGeometry(int chunkX, int chunkZ,
                                                           byte[] vertexData, byte[] indexData);
    private static native void   nativeRemoveChunk(int chunkX, int chunkZ);
    private static native void   nativeRenderEntities(byte[] entityData);
    private static native void   nativeSetCamera(float x, float y, float z,
                                                  float yaw, float pitch);
    private static native void   nativeSetRenderDistance(int distance);
    private static native double nativeGetFrameTimeMs();
    private static native double nativeGetFps();

    // -----------------------------------------------------------------------
    // Internal helpers
    // -----------------------------------------------------------------------

    private static void checkAvailable() {
        if (!nativeLoaded) {
            throw new IllegalStateException(
                    "[QyikVulkan] Native library not loaded. " +
                    "Ensure libqyik_vulkan.so / qyik_vulkan.dll is on java.library.path.");
        }
    }
}
