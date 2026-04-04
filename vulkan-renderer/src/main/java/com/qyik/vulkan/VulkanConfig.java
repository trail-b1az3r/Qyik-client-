package com.qyik.vulkan;

/**
 * Configuration for the QyikVulkan renderer.
 *
 * <p>All fields have sensible defaults. Modify before calling
 * {@link QyikVulkanRenderer#init(long)} to customise behaviour.</p>
 *
 * <pre>{@code
 * VulkanConfig config = new VulkanConfig();
 * config.setMsaaSamples(4);
 * config.setVsync(false);
 * config.setRenderScale(0.75f);
 * }</pre>
 */
public final class VulkanConfig {

    /** MSAA sample count (1, 2, 4, or 8). Default: 1 (no MSAA). */
    private int msaaSamples = 1;

    /** Whether vertical sync is enabled. Default: true. */
    private boolean vsync = true;

    /**
     * Render scale factor in the range (0, 1].
     * Values below 1.0 enable dynamic resolution scaling for higher FPS.
     * Default: 1.0 (native resolution).
     */
    private float renderScale = 1.0f;

    /**
     * Maximum number of frames that can be in-flight simultaneously.
     * Higher values reduce CPU stalls but increase latency.
     * Default: 2.
     */
    private int maxFramesInFlight = 2;

    /** Whether triple buffering is enabled. Default: true. */
    private boolean tripleBuffering = true;

    /**
     * Maximum anisotropic filtering level (1.0 to 16.0).
     * Set to 1.0 to disable anisotropic filtering.
     * Default: 16.0.
     */
    private float anisotropy = 16.0f;

    // -----------------------------------------------------------------------
    // Constructors
    // -----------------------------------------------------------------------

    /** Create a configuration with default values. */
    public VulkanConfig() {
    }

    /**
     * Create a configuration tuned for the given quality preset.
     *
     * @param preset one of "low", "medium", "high", "ultra"
     */
    public VulkanConfig(String preset) {
        switch (preset.toLowerCase()) {
            case "low":
                msaaSamples = 1;
                vsync = true;
                renderScale = 0.5f;
                maxFramesInFlight = 2;
                tripleBuffering = false;
                anisotropy = 1.0f;
                break;
            case "medium":
                msaaSamples = 2;
                vsync = true;
                renderScale = 0.75f;
                maxFramesInFlight = 2;
                tripleBuffering = true;
                anisotropy = 4.0f;
                break;
            case "high":
                msaaSamples = 4;
                vsync = false;
                renderScale = 1.0f;
                maxFramesInFlight = 2;
                tripleBuffering = true;
                anisotropy = 8.0f;
                break;
            case "ultra":
                msaaSamples = 8;
                vsync = false;
                renderScale = 1.0f;
                maxFramesInFlight = 3;
                tripleBuffering = true;
                anisotropy = 16.0f;
                break;
            default:
                // Keep defaults.
                break;
        }
    }

    // -----------------------------------------------------------------------
    // Getters and setters
    // -----------------------------------------------------------------------

    public int getMsaaSamples() {
        return msaaSamples;
    }

    /**
     * Set the MSAA sample count. Must be 1, 2, 4, or 8.
     *
     * @param msaaSamples sample count
     * @throws IllegalArgumentException if the value is not a valid sample count
     */
    public void setMsaaSamples(int msaaSamples) {
        if (msaaSamples != 1 && msaaSamples != 2 && msaaSamples != 4 && msaaSamples != 8) {
            throw new IllegalArgumentException("MSAA samples must be 1, 2, 4, or 8.");
        }
        this.msaaSamples = msaaSamples;
    }

    public boolean isVsync() {
        return vsync;
    }

    public void setVsync(boolean vsync) {
        this.vsync = vsync;
    }

    public float getRenderScale() {
        return renderScale;
    }

    /**
     * Set the render scale. Must be in the range (0, 1].
     *
     * @param renderScale scale factor
     * @throws IllegalArgumentException if the value is out of range
     */
    public void setRenderScale(float renderScale) {
        if (renderScale <= 0.0f || renderScale > 1.0f) {
            throw new IllegalArgumentException("Render scale must be in (0, 1].");
        }
        this.renderScale = renderScale;
    }

    public int getMaxFramesInFlight() {
        return maxFramesInFlight;
    }

    /**
     * Set the maximum frames in flight. Must be 1, 2, or 3.
     *
     * @param maxFramesInFlight number of frames
     * @throws IllegalArgumentException if the value is out of range
     */
    public void setMaxFramesInFlight(int maxFramesInFlight) {
        if (maxFramesInFlight < 1 || maxFramesInFlight > 3) {
            throw new IllegalArgumentException("Max frames in flight must be 1, 2, or 3.");
        }
        this.maxFramesInFlight = maxFramesInFlight;
    }

    public boolean isTripleBuffering() {
        return tripleBuffering;
    }

    public void setTripleBuffering(boolean tripleBuffering) {
        this.tripleBuffering = tripleBuffering;
    }

    public float getAnisotropy() {
        return anisotropy;
    }

    /**
     * Set the maximum anisotropic filtering level.
     *
     * @param anisotropy filtering level (1.0 to 16.0)
     * @throws IllegalArgumentException if the value is out of range
     */
    public void setAnisotropy(float anisotropy) {
        if (anisotropy < 1.0f || anisotropy > 16.0f) {
            throw new IllegalArgumentException("Anisotropy must be in [1.0, 16.0].");
        }
        this.anisotropy = anisotropy;
    }

    @Override
    public String toString() {
        return "VulkanConfig{" +
                "msaaSamples=" + msaaSamples +
                ", vsync=" + vsync +
                ", renderScale=" + renderScale +
                ", maxFramesInFlight=" + maxFramesInFlight +
                ", tripleBuffering=" + tripleBuffering +
                ", anisotropy=" + anisotropy +
                '}';
    }
}
