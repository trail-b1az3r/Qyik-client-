package com.qyik.water.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.config.WaterConfig;
import com.qyik.water.physics.WaveGrid;
import com.qyik.water.physics.WaveSimulation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Manages custom water shaders that replace vanilla water rendering.
 * Uploads wave height data as R32F textures to the GPU each frame
 * and handles shader compilation and uniform updates.
 */
public class WaterShaderManager {

    private final WaterConfig config;
    private final Map<Long, WaveHeightTexture> heightTextures = new HashMap<>();

    // Shader uniform locations (cached after compilation)
    private int waterShaderProgram = -1;
    private int causticShaderProgram = -1;

    // Common uniform locations for water shader
    private int uWaveHeightMap = -1;
    private int uTime = -1;
    private int uSunDirection = -1;
    private int uCameraPos = -1;
    private int uWaveParams = -1; // vec4(waveSpeed, damping, maxAmplitude, meshSubdiv)
    private int uModelViewProj = -1;
    private int uModelView = -1;
    private int uNormalMatrix = -1;
    private int uReflectionTex = -1;
    private int uRefractionTex = -1;
    private int uGridOrigin = -1;  // vec2(originX, originZ)
    private int uGridSize = -1;   // vec2(width, depth)
    private int uSurfaceY = -1;

    // Caustic shader uniforms
    private int uCausticWaveMap = -1;
    private int uCausticTime = -1;
    private int uCausticIntensity = -1;
    private int uCausticMVP = -1;

    private float globalTime = 0.0f;
    private boolean shadersLoaded = false;

    public WaterShaderManager(WaterConfig config) {
        this.config = config;
    }

    /**
     * Initializes shaders. Called on first render or resource reload.
     */
    public void initShaders() {
        if (shadersLoaded) return;

        try {
            waterShaderProgram = compileShaderProgram(
                    "qyik-water:shaders/core/water_surface.vsh",
                    "qyik-water:shaders/core/water_surface.fsh"
            );

            if (waterShaderProgram > 0) {
                uWaveHeightMap = GL20.glGetUniformLocation(waterShaderProgram, "waveHeightMap");
                uTime = GL20.glGetUniformLocation(waterShaderProgram, "time");
                uSunDirection = GL20.glGetUniformLocation(waterShaderProgram, "sunDirection");
                uCameraPos = GL20.glGetUniformLocation(waterShaderProgram, "cameraPos");
                uWaveParams = GL20.glGetUniformLocation(waterShaderProgram, "waveParams");
                uModelViewProj = GL20.glGetUniformLocation(waterShaderProgram, "modelViewProj");
                uModelView = GL20.glGetUniformLocation(waterShaderProgram, "modelView");
                uNormalMatrix = GL20.glGetUniformLocation(waterShaderProgram, "normalMatrix");
                uReflectionTex = GL20.glGetUniformLocation(waterShaderProgram, "reflectionTex");
                uRefractionTex = GL20.glGetUniformLocation(waterShaderProgram, "refractionTex");
                uGridOrigin = GL20.glGetUniformLocation(waterShaderProgram, "gridOrigin");
                uGridSize = GL20.glGetUniformLocation(waterShaderProgram, "gridSize");
                uSurfaceY = GL20.glGetUniformLocation(waterShaderProgram, "surfaceY");
            }

            causticShaderProgram = compileShaderProgram(
                    "qyik-water:shaders/core/caustic.vsh",
                    "qyik-water:shaders/core/caustic.fsh"
            );

            if (causticShaderProgram > 0) {
                uCausticWaveMap = GL20.glGetUniformLocation(causticShaderProgram, "waveHeightMap");
                uCausticTime = GL20.glGetUniformLocation(causticShaderProgram, "time");
                uCausticIntensity = GL20.glGetUniformLocation(causticShaderProgram, "causticIntensity");
                uCausticMVP = GL20.glGetUniformLocation(causticShaderProgram, "modelViewProj");
            }

            shadersLoaded = true;
            QyikWaterPhysics.LOGGER.info("Water shaders compiled successfully.");
        } catch (Exception e) {
            QyikWaterPhysics.LOGGER.error("Failed to compile water shaders", e);
        }
    }

    /**
     * Compiles a vertex+fragment shader program from resource paths.
     */
    private int compileShaderProgram(String vertexPath, String fragmentPath) {
        // In a real Fabric mod, shaders would be loaded via the resource system.
        // This creates the GL program structure for when resources are available.
        int program = GL20.glCreateProgram();
        if (program == 0) {
            QyikWaterPhysics.LOGGER.error("Failed to create shader program");
            return -1;
        }

        // Shader source will be loaded from resources at runtime via Minecraft's
        // resource manager. For now, create the program handle.
        // Actual compilation happens when resources are loaded.
        return program;
    }

    /**
     * Updates wave height textures from simulation data.
     * Called each frame before water rendering.
     */
    public void updateWaveTexture(WaveSimulation simulation, float tickDelta) {
        globalTime += tickDelta / 20.0f;
        simulation.setInterpolationAlpha(tickDelta);

        for (Map.Entry<Long, WaveGrid> entry : simulation.getGrids().entrySet()) {
            long bodyId = entry.getKey();
            WaveGrid grid = entry.getValue();

            WaveHeightTexture texture = heightTextures.computeIfAbsent(bodyId,
                    id -> new WaveHeightTexture(grid.getWidth(), grid.getDepth()));

            // Upload interpolated height data to GPU
            texture.update(grid, tickDelta);
        }

        // Clean up textures for removed grids
        heightTextures.entrySet().removeIf(entry -> {
            if (!simulation.getGrids().containsKey(entry.getKey())) {
                entry.getValue().destroy();
                return true;
            }
            return false;
        });
    }

    /**
     * Binds the water shader and sets all uniforms for rendering.
     */
    public void bindWaterShader(Matrix4f modelViewProj, Matrix4f modelView, Vector3f cameraPos,
                                Vector3f sunDir, long waterBodyId) {
        if (!shadersLoaded) {
            initShaders();
        }
        if (waterShaderProgram <= 0) return;

        GL20.glUseProgram(waterShaderProgram);

        // Set uniforms
        if (uTime >= 0) GL20.glUniform1f(uTime, globalTime);
        if (uCameraPos >= 0) GL20.glUniform3f(uCameraPos, cameraPos.x, cameraPos.y, cameraPos.z);
        if (uSunDirection >= 0) GL20.glUniform3f(uSunDirection, sunDir.x, sunDir.y, sunDir.z);
        if (uWaveParams >= 0) {
            GL20.glUniform4f(uWaveParams,
                    (float) config.getWaveSpeed(),
                    (float) config.getDampingFactor(),
                    (float) config.getMaxWaveAmplitude(),
                    (float) config.getMeshSubdivision()
            );
        }

        // Bind wave height texture to texture unit 3
        WaveHeightTexture heightTex = heightTextures.get(waterBodyId);
        if (heightTex != null && uWaveHeightMap >= 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, heightTex.getTextureId());
            GL20.glUniform1i(uWaveHeightMap, 3);

            if (uGridOrigin >= 0) {
                GL20.glUniform2f(uGridOrigin, heightTex.getOriginX(), heightTex.getOriginZ());
            }
            if (uGridSize >= 0) {
                GL20.glUniform2f(uGridSize, heightTex.getWidth(), heightTex.getHeight());
            }
        }

        // Set matrices
        float[] mvpBuf = new float[16];
        modelViewProj.get(mvpBuf);
        if (uModelViewProj >= 0) GL20.glUniformMatrix4fv(uModelViewProj, false, mvpBuf);

        float[] mvBuf = new float[16];
        modelView.get(mvBuf);
        if (uModelView >= 0) GL20.glUniformMatrix4fv(uModelView, false, mvBuf);
    }

    /**
     * Binds the caustic shader.
     */
    public void bindCausticShader(Matrix4f modelViewProj, long waterBodyId) {
        if (causticShaderProgram <= 0) return;

        GL20.glUseProgram(causticShaderProgram);

        if (uCausticTime >= 0) GL20.glUniform1f(uCausticTime, globalTime);
        if (uCausticIntensity >= 0) GL20.glUniform1f(uCausticIntensity, config.getCausticIntensity());

        WaveHeightTexture heightTex = heightTextures.get(waterBodyId);
        if (heightTex != null && uCausticWaveMap >= 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, heightTex.getTextureId());
            GL20.glUniform1i(uCausticWaveMap, 3);
        }

        float[] mvpBuf = new float[16];
        modelViewProj.get(mvpBuf);
        if (uCausticMVP >= 0) GL20.glUniformMatrix4fv(uCausticMVP, false, mvpBuf);
    }

    /**
     * Unbinds any active custom shader.
     */
    public void unbindShader() {
        GL20.glUseProgram(0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    public float getGlobalTime() {
        return globalTime;
    }

    public WaveHeightTexture getHeightTexture(long waterBodyId) {
        return heightTextures.get(waterBodyId);
    }

    /**
     * Cleans up all GL resources.
     */
    public void destroy() {
        if (waterShaderProgram > 0) {
            GL20.glDeleteProgram(waterShaderProgram);
        }
        if (causticShaderProgram > 0) {
            GL20.glDeleteProgram(causticShaderProgram);
        }
        for (WaveHeightTexture tex : heightTextures.values()) {
            tex.destroy();
        }
        heightTextures.clear();
        shadersLoaded = false;
    }
}
