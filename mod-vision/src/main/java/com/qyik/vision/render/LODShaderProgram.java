package com.qyik.vision.render;

import com.qyik.vision.QyikVision;
import com.qyik.vision.config.VisionConfig;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.FloatBuffer;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;

/**
 * Custom shader program for LOD terrain rendering.
 * Handles fog, atmospheric scattering, biome color interpolation,
 * distance-based detail fadeout, sky color matching, and time-of-day tinting.
 */
public class LODShaderProgram {

    private int programId = 0;
    private int vertexShaderId = 0;
    private int fragmentShaderId = 0;

    // Uniform locations (cached after linking)
    private int uModelViewProj = -1;
    private int uModelView = -1;
    private int uCameraPos = -1;
    private int uSkyColor = -1;
    private int uSunDirection = -1;
    private int uSunColor = -1;
    private int uFogDensity = -1;
    private int uFogStart = -1;
    private int uFogEnd = -1;
    private int uTimeOfDay = -1;
    private int uAtmosphericEnabled = -1;
    private int uCloudShadowEnabled = -1;
    private int uTransitionRange = -1;
    private int uVanillaRenderDist = -1;
    private int uMaxLodDist = -1;

    private boolean compiled = false;
    private final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);

    /**
     * Compile and link the LOD shader program.
     *
     * @return true if successful
     */
    public boolean compile() {
        if (compiled) return true;

        try {
            String vertexSource = loadShaderSource("assets/qyik-vision/shaders/lod_terrain.vsh");
            String fragmentSource = loadShaderSource("assets/qyik-vision/shaders/lod_terrain.fsh");

            vertexShaderId = compileShader(GL20.GL_VERTEX_SHADER, vertexSource);
            fragmentShaderId = compileShader(GL20.GL_FRAGMENT_SHADER, fragmentSource);

            if (vertexShaderId == 0 || fragmentShaderId == 0) {
                cleanup();
                return false;
            }

            programId = GL20.glCreateProgram();
            GL20.glAttachShader(programId, vertexShaderId);
            GL20.glAttachShader(programId, fragmentShaderId);

            // Bind attribute locations before linking
            GL20.glBindAttribLocation(programId, 0, "aPosition");
            GL20.glBindAttribLocation(programId, 1, "aColor");
            GL20.glBindAttribLocation(programId, 2, "aNormal");
            GL20.glBindAttribLocation(programId, 3, "aFogWeight");

            GL20.glLinkProgram(programId);

            if (GL20.glGetProgrami(programId, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                String log = GL20.glGetProgramInfoLog(programId);
                QyikVision.LOGGER.error("[QyikVision] Shader link failed: {}", log);
                cleanup();
                return false;
            }

            // Cache uniform locations
            cacheUniforms();

            compiled = true;
            QyikVision.LOGGER.info("[QyikVision] LOD shader program compiled successfully");
            return true;

        } catch (Exception e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to compile LOD shaders", e);
            cleanup();
            return false;
        }
    }

    /**
     * Bind this shader program for rendering.
     */
    public void bind() {
        if (compiled) {
            GL20.glUseProgram(programId);
        }
    }

    /**
     * Unbind the shader program.
     */
    public void unbind() {
        GL20.glUseProgram(0);
    }

    // --- Uniform setters ---

    public void setModelViewProjection(Matrix4f matrix) {
        if (uModelViewProj < 0) return;
        matrix.get(matrixBuffer);
        GL20.glUniformMatrix4fv(uModelViewProj, false, matrixBuffer);
    }

    public void setModelView(Matrix4f matrix) {
        if (uModelView < 0) return;
        matrix.get(matrixBuffer);
        GL20.glUniformMatrix4fv(uModelView, false, matrixBuffer);
    }

    public void setCameraPosition(float x, float y, float z) {
        if (uCameraPos >= 0) GL20.glUniform3f(uCameraPos, x, y, z);
    }

    public void setSkyColor(float r, float g, float b) {
        if (uSkyColor >= 0) GL20.glUniform3f(uSkyColor, r, g, b);
    }

    public void setSunDirection(float x, float y, float z) {
        if (uSunDirection >= 0) GL20.glUniform3f(uSunDirection, x, y, z);
    }

    public void setSunColor(float r, float g, float b) {
        if (uSunColor >= 0) GL20.glUniform3f(uSunColor, r, g, b);
    }

    public void setFogDensity(float density) {
        if (uFogDensity >= 0) GL20.glUniform1f(uFogDensity, density);
    }

    public void setFogRange(float start, float end) {
        if (uFogStart >= 0) GL20.glUniform1f(uFogStart, start);
        if (uFogEnd >= 0) GL20.glUniform1f(uFogEnd, end);
    }

    public void setTimeOfDay(float timeNormalized) {
        if (uTimeOfDay >= 0) GL20.glUniform1f(uTimeOfDay, timeNormalized);
    }

    public void setAtmosphericEnabled(boolean enabled) {
        if (uAtmosphericEnabled >= 0) GL20.glUniform1i(uAtmosphericEnabled, enabled ? 1 : 0);
    }

    public void setCloudShadowEnabled(boolean enabled) {
        if (uCloudShadowEnabled >= 0) GL20.glUniform1i(uCloudShadowEnabled, enabled ? 1 : 0);
    }

    public void setTransitionRange(float vanillaDist, float maxLodDist) {
        if (uTransitionRange >= 0) GL20.glUniform1f(uTransitionRange, vanillaDist);
        if (uVanillaRenderDist >= 0) GL20.glUniform1f(uVanillaRenderDist, vanillaDist);
        if (uMaxLodDist >= 0) GL20.glUniform1f(uMaxLodDist, maxLodDist);
    }

    /**
     * Set all rendering uniforms from current state.
     */
    public void applyConfig(VisionConfig config, float vanillaRenderDistBlocks) {
        setFogDensity(config.getFogDensity());
        setFogRange(vanillaRenderDistBlocks, config.getLodRenderDistanceBlocks());
        setAtmosphericEnabled(config.isAtmosphericScattering());
        setCloudShadowEnabled(config.isCloudShadows());
        setTransitionRange(vanillaRenderDistBlocks, config.getLodRenderDistanceBlocks());
    }

    /**
     * Check if the shader is compiled and ready.
     */
    public boolean isReady() {
        return compiled;
    }

    /**
     * Clean up shader resources.
     */
    public void cleanup() {
        if (programId != 0) {
            GL20.glDeleteProgram(programId);
            programId = 0;
        }
        if (vertexShaderId != 0) {
            GL20.glDeleteShader(vertexShaderId);
            vertexShaderId = 0;
        }
        if (fragmentShaderId != 0) {
            GL20.glDeleteShader(fragmentShaderId);
            fragmentShaderId = 0;
        }
        compiled = false;
    }

    // --- Internal ---

    private void cacheUniforms() {
        uModelViewProj = GL20.glGetUniformLocation(programId, "uModelViewProj");
        uModelView = GL20.glGetUniformLocation(programId, "uModelView");
        uCameraPos = GL20.glGetUniformLocation(programId, "uCameraPos");
        uSkyColor = GL20.glGetUniformLocation(programId, "uSkyColor");
        uSunDirection = GL20.glGetUniformLocation(programId, "uSunDirection");
        uSunColor = GL20.glGetUniformLocation(programId, "uSunColor");
        uFogDensity = GL20.glGetUniformLocation(programId, "uFogDensity");
        uFogStart = GL20.glGetUniformLocation(programId, "uFogStart");
        uFogEnd = GL20.glGetUniformLocation(programId, "uFogEnd");
        uTimeOfDay = GL20.glGetUniformLocation(programId, "uTimeOfDay");
        uAtmosphericEnabled = GL20.glGetUniformLocation(programId, "uAtmosphericEnabled");
        uCloudShadowEnabled = GL20.glGetUniformLocation(programId, "uCloudShadowEnabled");
        uTransitionRange = GL20.glGetUniformLocation(programId, "uTransitionRange");
        uVanillaRenderDist = GL20.glGetUniformLocation(programId, "uVanillaRenderDist");
        uMaxLodDist = GL20.glGetUniformLocation(programId, "uMaxLodDist");
    }

    private int compileShader(int type, String source) {
        int shaderId = GL20.glCreateShader(type);
        GL20.glShaderSource(shaderId, source);
        GL20.glCompileShader(shaderId);

        if (GL20.glGetShaderi(shaderId, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shaderId);
            String typeName = (type == GL20.GL_VERTEX_SHADER) ? "vertex" : "fragment";
            QyikVision.LOGGER.error("[QyikVision] {} shader compile error: {}", typeName, log);
            GL20.glDeleteShader(shaderId);
            return 0;
        }

        return shaderId;
    }

    private String loadShaderSource(String resourcePath) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("Shader resource not found: " + resourcePath);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
