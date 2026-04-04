#pragma once

#include <vulkan/vulkan.h>

#include <vector>
#include <mutex>
#include <cstdint>

namespace qyik {

class VulkanAllocator;

/// A ring buffer for per-frame uniform/dynamic data.
/// Each frame-in-flight gets its own region of the ring.
class RingBuffer {
public:
    RingBuffer() = default;
    ~RingBuffer() = default;

    /// Initialise the ring buffer.
    /// @param totalSize   Total byte size of the ring (split across frames).
    /// @param framesInFlight  Number of concurrent frames.
    void init(VulkanAllocator& allocator, VkDeviceSize totalSize, uint32_t framesInFlight);
    void destroy(VulkanAllocator& allocator);

    /// Reset the write offset for the given frame.
    void resetFrame(uint32_t frameIndex);

    /// Allocate bytes from this frame's region and return the offset.
    /// Writes data into the persistently mapped pointer.
    VkDeviceSize allocate(uint32_t frameIndex, const void* data, VkDeviceSize size,
                          VkDeviceSize alignment = 256);

    [[nodiscard]] VkBuffer     buffer()     const { return buffer_; }
    [[nodiscard]] VkDeviceSize frameSize()  const { return frameSize_; }
    [[nodiscard]] void*        mappedPtr()  const { return mappedPtr_; }

private:
    VkBuffer       buffer_    = VK_NULL_HANDLE;
    void*          mappedPtr_ = nullptr;
    VkDeviceSize   totalSize_ = 0;
    VkDeviceSize   frameSize_ = 0;
    uint32_t       framesInFlight_ = 0;

    // Per-frame write cursors.
    std::vector<VkDeviceSize> frameOffsets_;
};

/// Sub-allocator for chunk geometry buffers.
/// Manages a large VkBuffer and hands out sub-regions.
struct SubAllocation {
    VkDeviceSize offset = 0;
    VkDeviceSize size   = 0;
    bool         free   = true;
};

class ChunkBufferPool {
public:
    ChunkBufferPool() = default;
    ~ChunkBufferPool() = default;

    /// Create the pool with a fixed maximum size.
    void init(VulkanAllocator& allocator, VkDeviceSize poolSize, VkBufferUsageFlags usage);
    void destroy(VulkanAllocator& allocator);

    /// Sub-allocate a region. Returns offset into the pool buffer.
    /// Returns UINT64_MAX on failure (pool exhausted).
    VkDeviceSize allocate(VkDeviceSize size, VkDeviceSize alignment = 16);

    /// Free a previously allocated region.
    void free(VkDeviceSize offset);

    [[nodiscard]] VkBuffer buffer() const { return buffer_; }

    /// Defragmentation hint: returns the fragmentation ratio [0,1].
    [[nodiscard]] float fragmentationRatio() const;

private:
    void coalesce();

    VkBuffer                   buffer_   = VK_NULL_HANDLE;
    VkDeviceSize               poolSize_ = 0;
    std::vector<SubAllocation>  blocks_;
    std::mutex                  mutex_;
};

} // namespace qyik
