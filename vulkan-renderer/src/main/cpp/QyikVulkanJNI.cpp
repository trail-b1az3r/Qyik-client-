#include <jni.h>
#include <cstring>
#include <iostream>
#include <memory>
#include <chrono>

#include "core/VulkanContext.h"
#include "core/Swapchain.h"
#include "core/RenderPass.h"
#include "core/CommandPool.h"
#include "pipeline/ChunkPipeline.h"
#include "pipeline/EntityPipeline.h"
#include "pipeline/TranslucentPipeline.h"
#include "pipeline/ShaderManager.h"
#include "memory/VulkanAllocator.h"
#include "memory/BufferPool.h"
#include "util/FrustumCuller.h"
#include "util/TextureAtlas.h"

#include <GLFW/glfw3.h>
#include <glm/glm.hpp>
#include <glm/gtc/matrix_transform.hpp>

// ---------------------------------------------------------------------------
// Global renderer state
// ---------------------------------------------------------------------------

namespace {

struct RendererState {
    qyik::VulkanContext      context;
    qyik::Swapchain          swapchain;
    qyik::RenderPass         renderPass;
    qyik::CommandPool        commandPool;
    qyik::ShaderManager      shaderManager;
    qyik::VulkanAllocator    allocator;
    qyik::ChunkPipeline      chunkPipeline;
    qyik::EntityPipeline     entityPipeline;
    qyik::TranslucentPipeline translucentPipeline;
    qyik::FrustumCuller      frustumCuller;
    qyik::TextureAtlas       textureAtlas;
    qyik::RingBuffer         ringBuffer;

    // Synchronization objects.
    static constexpr uint32_t MAX_FRAMES_IN_FLIGHT = 3;
    std::array<VkSemaphore, MAX_FRAMES_IN_FLIGHT> imageAvailableSemaphores{};
    std::array<VkSemaphore, MAX_FRAMES_IN_FLIGHT> renderFinishedSemaphores{};
    std::array<VkFence, MAX_FRAMES_IN_FLIGHT>     inFlightFences{};

    uint32_t currentFrame = 0;
    uint32_t currentImageIndex = 0;
    uint32_t maxFramesInFlight = 2;
    bool     vsync = true;
    bool     tripleBuffering = true;
    float    renderScale = 1.0f;
    int      renderDistance = 12;

    // Camera.
    glm::vec3 cameraPos   = {0.0f, 64.0f, 0.0f};
    float     cameraYaw   = 0.0f;
    float     cameraPitch = 0.0f;

    // Frame timing.
    std::chrono::high_resolution_clock::time_point frameStart;
    double lastFrameTimeMs = 0.0;
    double fps = 0.0;
    uint64_t frameCount = 0;
    std::chrono::high_resolution_clock::time_point fpsTimerStart;

    GLFWwindow* window = nullptr;
    bool initialized = false;
};

std::unique_ptr<RendererState> g_renderer;

// Throw a Java exception from native code.
void throwJavaException(JNIEnv* env, const char* className, const char* message) {
    jclass exClass = env->FindClass(className);
    if (exClass) {
        env->ThrowNew(exClass, message);
    }
}

} // anonymous namespace

// ---------------------------------------------------------------------------
// JNI_OnLoad / JNI_OnUnload
// ---------------------------------------------------------------------------

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_8) != JNI_OK) {
        return JNI_ERR;
    }

    std::cout << "[QyikVulkan] JNI_OnLoad: native library loaded.\n";
    return JNI_VERSION_1_8;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* /*vm*/, void* /*reserved*/) {
    g_renderer.reset();
    std::cout << "[QyikVulkan] JNI_OnUnload: native library unloaded.\n";
}

// ---------------------------------------------------------------------------
// Native method implementations
// ---------------------------------------------------------------------------
// Java class: com.qyik.vulkan.QyikVulkanRenderer

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeInit(JNIEnv* env, jclass /*cls*/,
                                                     jlong windowHandle) {
    try {
        g_renderer = std::make_unique<RendererState>();
        auto& r = *g_renderer;

        r.window = reinterpret_cast<GLFWwindow*>(windowHandle);
        if (!r.window) {
            throwJavaException(env, "java/lang/IllegalArgumentException",
                               "Window handle is null.");
            return;
        }

        // Initialise Vulkan context.
        r.context.init(r.window);

        // Determine window size.
        int width = 0, height = 0;
        glfwGetFramebufferSize(r.window, &width, &height);

        // Create swapchain.
        r.swapchain.init(r.context, static_cast<uint32_t>(width),
                         static_cast<uint32_t>(height),
                         r.vsync, r.tripleBuffering, r.renderScale);

        // Render pass.
        VkFormat depthFormat = qyik::RenderPass::findDepthFormat(r.context.physicalDevice());
        r.renderPass.init(r.context, r.swapchain.imageFormat(), depthFormat,
                          VK_SAMPLE_COUNT_1_BIT);

        // Command pool.
        r.commandPool.init(r.context, r.maxFramesInFlight);

        // Allocator.
        r.allocator.init(r.context, r.commandPool);

        // Ring buffer for per-frame data (8 MiB).
        r.ringBuffer.init(r.allocator, 8 * 1024 * 1024, r.maxFramesInFlight);

        // Create sync objects.
        VkSemaphoreCreateInfo semInfo{};
        semInfo.sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO;
        VkFenceCreateInfo fenceInfo{};
        fenceInfo.sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO;
        fenceInfo.flags = VK_FENCE_CREATE_SIGNALED_BIT;

        for (uint32_t i = 0; i < r.maxFramesInFlight; ++i) {
            if (vkCreateSemaphore(r.context.device(), &semInfo, nullptr,
                                  &r.imageAvailableSemaphores[i]) != VK_SUCCESS ||
                vkCreateSemaphore(r.context.device(), &semInfo, nullptr,
                                  &r.renderFinishedSemaphores[i]) != VK_SUCCESS ||
                vkCreateFence(r.context.device(), &fenceInfo, nullptr,
                              &r.inFlightFences[i]) != VK_SUCCESS) {
                throwJavaException(env, "java/lang/RuntimeException",
                                   "Failed to create synchronization objects.");
                return;
            }
        }

        // Frustum culler.
        qyik::AABB worldBounds;
        worldBounds.min = glm::vec3(-30000.0f, -64.0f, -30000.0f);
        worldBounds.max = glm::vec3( 30000.0f, 320.0f,  30000.0f);
        r.frustumCuller.init(worldBounds);

        r.fpsTimerStart = std::chrono::high_resolution_clock::now();
        r.initialized = true;

        std::cout << "[QyikVulkan] Renderer initialized successfully.\n";
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeShutdown(JNIEnv* env, jclass /*cls*/) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        auto& r = *g_renderer;

        vkDeviceWaitIdle(r.context.device());

        for (uint32_t i = 0; i < r.maxFramesInFlight; ++i) {
            vkDestroySemaphore(r.context.device(), r.imageAvailableSemaphores[i], nullptr);
            vkDestroySemaphore(r.context.device(), r.renderFinishedSemaphores[i], nullptr);
            vkDestroyFence(r.context.device(), r.inFlightFences[i], nullptr);
        }

        r.ringBuffer.destroy(r.allocator);
        r.chunkPipeline.destroy(r.context.device());
        r.entityPipeline.destroy(r.context.device());
        r.translucentPipeline.destroy(r.context.device());
        r.shaderManager.destroyAll(r.context.device());
        r.textureAtlas.destroy(r.context.device(), r.allocator);
        r.allocator.destroy();
        r.renderPass.destroy(r.context.device());
        r.commandPool.destroy(r.context.device());
        r.swapchain.destroy(r.context.device());
        r.context.destroy();

        r.initialized = false;
        g_renderer.reset();

        std::cout << "[QyikVulkan] Renderer shut down.\n";
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeBeginFrame(JNIEnv* env, jclass /*cls*/) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        auto& r = *g_renderer;

        r.frameStart = std::chrono::high_resolution_clock::now();

        // Wait for the fence of this frame slot.
        vkWaitForFences(r.context.device(), 1, &r.inFlightFences[r.currentFrame],
                        VK_TRUE, UINT64_MAX);

        // Acquire next swapchain image.
        VkResult result = r.swapchain.acquireNextImage(
            r.context.device(),
            r.imageAvailableSemaphores[r.currentFrame],
            r.currentImageIndex);

        if (result == VK_ERROR_OUT_OF_DATE_KHR) {
            int w = 0, h = 0;
            glfwGetFramebufferSize(r.window, &w, &h);
            r.swapchain.recreate(r.context, static_cast<uint32_t>(w),
                                 static_cast<uint32_t>(h),
                                 r.vsync, r.tripleBuffering, r.renderScale);
            return;
        }
        if (result != VK_SUCCESS && result != VK_SUBOPTIMAL_KHR) {
            throwJavaException(env, "java/lang/RuntimeException",
                               "Failed to acquire swapchain image.");
            return;
        }

        vkResetFences(r.context.device(), 1, &r.inFlightFences[r.currentFrame]);
        r.commandPool.resetFrame(r.context.device(), r.currentFrame);
        r.ringBuffer.resetFrame(r.currentFrame);

        // Begin command buffer recording.
        VkCommandBuffer cmd = r.commandPool.primary(r.currentFrame);
        VkCommandBufferBeginInfo beginInfo{};
        beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
        beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        vkBeginCommandBuffer(cmd, &beginInfo);

        // Set viewport and scissor.
        VkViewport viewport{};
        viewport.x        = 0.0f;
        viewport.y        = 0.0f;
        viewport.width    = static_cast<float>(r.swapchain.extent().width);
        viewport.height   = static_cast<float>(r.swapchain.extent().height);
        viewport.minDepth = 0.0f;
        viewport.maxDepth = 1.0f;
        vkCmdSetViewport(cmd, 0, 1, &viewport);

        VkRect2D scissor{};
        scissor.offset = {0, 0};
        scissor.extent = r.swapchain.extent();
        vkCmdSetScissor(cmd, 0, 1, &scissor);

    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeEndFrame(JNIEnv* env, jclass /*cls*/) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        auto& r = *g_renderer;

        VkCommandBuffer cmd = r.commandPool.primary(r.currentFrame);
        vkEndCommandBuffer(cmd);

        // Submit.
        VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        VkSubmitInfo submitInfo{};
        submitInfo.sType                = VK_STRUCTURE_TYPE_SUBMIT_INFO;
        submitInfo.waitSemaphoreCount   = 1;
        submitInfo.pWaitSemaphores      = &r.imageAvailableSemaphores[r.currentFrame];
        submitInfo.pWaitDstStageMask    = &waitStage;
        submitInfo.commandBufferCount   = 1;
        submitInfo.pCommandBuffers      = &cmd;
        submitInfo.signalSemaphoreCount = 1;
        submitInfo.pSignalSemaphores    = &r.renderFinishedSemaphores[r.currentFrame];

        VkResult result = vkQueueSubmit(r.context.graphicsQueue(), 1, &submitInfo,
                                        r.inFlightFences[r.currentFrame]);
        if (result != VK_SUCCESS) {
            throwJavaException(env, "java/lang/RuntimeException",
                               "Failed to submit draw command buffer.");
            return;
        }

        // Present.
        result = r.swapchain.present(r.context.presentQueue(),
                                     r.renderFinishedSemaphores[r.currentFrame],
                                     r.currentImageIndex);

        if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR) {
            int w = 0, h = 0;
            glfwGetFramebufferSize(r.window, &w, &h);
            r.swapchain.recreate(r.context, static_cast<uint32_t>(w),
                                 static_cast<uint32_t>(h),
                                 r.vsync, r.tripleBuffering, r.renderScale);
        }

        r.currentFrame = (r.currentFrame + 1) % r.maxFramesInFlight;

        // Frame timing.
        auto now = std::chrono::high_resolution_clock::now();
        r.lastFrameTimeMs = std::chrono::duration<double, std::milli>(now - r.frameStart).count();
        r.frameCount++;

        double elapsed = std::chrono::duration<double>(now - r.fpsTimerStart).count();
        if (elapsed >= 1.0) {
            r.fps = static_cast<double>(r.frameCount) / elapsed;
            r.frameCount = 0;
            r.fpsTimerStart = now;
        }

    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeSubmitChunkGeometry(
        JNIEnv* env, jclass /*cls*/,
        jint chunkX, jint chunkZ,
        jbyteArray vertexData, jbyteArray indexData) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        auto& r = *g_renderer;

        jsize vertexLen = env->GetArrayLength(vertexData);
        jsize indexLen  = env->GetArrayLength(indexData);

        jbyte* vertexPtr = env->GetByteArrayElements(vertexData, nullptr);
        jbyte* indexPtr  = env->GetByteArrayElements(indexData, nullptr);

        if (!vertexPtr || !indexPtr) {
            throwJavaException(env, "java/lang/OutOfMemoryError",
                               "Failed to pin JNI byte arrays.");
            return;
        }

        uint32_t indexCount = static_cast<uint32_t>(indexLen) / sizeof(uint32_t);

        r.chunkPipeline.submitChunk(
            r.context, r.allocator,
            chunkX, chunkZ,
            vertexPtr, static_cast<uint32_t>(vertexLen),
            indexPtr, static_cast<uint32_t>(indexLen),
            indexCount);

        env->ReleaseByteArrayElements(vertexData, vertexPtr, JNI_ABORT);
        env->ReleaseByteArrayElements(indexData, indexPtr, JNI_ABORT);
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeRemoveChunk(JNIEnv* env, jclass /*cls*/,
                                                            jint chunkX, jint chunkZ) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        g_renderer->chunkPipeline.removeChunk(g_renderer->allocator, chunkX, chunkZ);
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeRenderEntities(JNIEnv* env, jclass /*cls*/,
                                                               jbyteArray entityData) {
    try {
        if (!g_renderer || !g_renderer->initialized) return;
        // Entity data is a serialised array of entity render commands.
        // The format is defined by the Java side and parsed here.
        // For now, this is a placeholder -- the full implementation would
        // deserialise the byte array into EntityPushConstants + buffer references.
        (void)entityData;
    } catch (const std::exception& e) {
        throwJavaException(env, "java/lang/RuntimeException", e.what());
    }
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeSetCamera(JNIEnv* /*env*/, jclass /*cls*/,
                                                          jfloat x, jfloat y, jfloat z,
                                                          jfloat yaw, jfloat pitch) {
    if (!g_renderer || !g_renderer->initialized) return;
    g_renderer->cameraPos   = glm::vec3(x, y, z);
    g_renderer->cameraYaw   = yaw;
    g_renderer->cameraPitch = pitch;
}

JNIEXPORT void JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeSetRenderDistance(JNIEnv* /*env*/, jclass /*cls*/,
                                                                  jint distance) {
    if (!g_renderer || !g_renderer->initialized) return;
    g_renderer->renderDistance = distance;
}

JNIEXPORT jdouble JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeGetFrameTimeMs(JNIEnv* /*env*/, jclass /*cls*/) {
    if (!g_renderer) return 0.0;
    return g_renderer->lastFrameTimeMs;
}

JNIEXPORT jdouble JNICALL
Java_com_qyik_vulkan_QyikVulkanRenderer_nativeGetFps(JNIEnv* /*env*/, jclass /*cls*/) {
    if (!g_renderer) return 0.0;
    return g_renderer->fps;
}

} // extern "C"
