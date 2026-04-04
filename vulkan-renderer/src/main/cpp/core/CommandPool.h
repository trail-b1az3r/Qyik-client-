#pragma once

#include <vulkan/vulkan.h>
#include <vector>
#include <mutex>
#include <cstdint>

namespace qyik {

class VulkanContext;

class CommandPool {
public:
    CommandPool() = default;
    ~CommandPool() = default;

    /// Create per-frame command pools and a transient pool for one-shot uploads.
    /// @param maxFramesInFlight  Number of frames that can be recorded simultaneously.
    void init(VulkanContext& ctx, uint32_t maxFramesInFlight);
    void destroy(VkDevice device);

    /// Reset the command pool for the given frame index (called at frame start).
    void resetFrame(VkDevice device, uint32_t frameIndex);

    /// Get the primary command buffer for the given frame.
    [[nodiscard]] VkCommandBuffer primary(uint32_t frameIndex) const { return primaryBuffers_[frameIndex]; }

    /// Allocate a secondary command buffer for multi-threaded recording.
    /// Thread-safe: uses per-frame secondary pools with a mutex.
    VkCommandBuffer allocateSecondary(VkDevice device, uint32_t frameIndex);

    /// Begin and end a single-use command buffer on the transient pool.
    VkCommandBuffer beginTransient(VkDevice device);
    void endTransient(VkDevice device, VkQueue queue, VkCommandBuffer cmdBuffer);

private:
    std::vector<VkCommandPool>   framePools_;       // one per frame-in-flight
    std::vector<VkCommandBuffer> primaryBuffers_;    // one per frame-in-flight
    std::vector<VkCommandPool>   secondaryPools_;    // per-frame secondary pools
    VkCommandPool                transientPool_ = VK_NULL_HANDLE;
    std::mutex                   transientMutex_;
    std::vector<std::mutex>      secondaryMutexes_;  // per-frame locks
};

} // namespace qyik
