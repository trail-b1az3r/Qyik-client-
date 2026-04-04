#pragma once

#include <vulkan/vulkan.h>

#include <vector>
#include <mutex>
#include <unordered_map>
#include <cstdint>

namespace qyik {

class VulkanContext;
class CommandPool;

/// Allocation result from the allocator.
struct AllocatedBuffer {
    VkBuffer       buffer     = VK_NULL_HANDLE;
    VkDeviceMemory memory     = VK_NULL_HANDLE;
    VkDeviceSize   size       = 0;
    VkDeviceSize   offset     = 0;   // offset within the memory block
    void*          mappedData = nullptr;
};

struct AllocatedImage {
    VkImage        image  = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView    view   = VK_NULL_HANDLE;
};

/// Simplified VMA-style allocator with memory pools, staging buffer management,
/// and budget tracking.
class VulkanAllocator {
public:
    VulkanAllocator() = default;
    ~VulkanAllocator() = default;

    void init(VulkanContext& ctx, CommandPool& cmdPool);
    void destroy();

    /// Create a buffer with dedicated memory allocation.
    AllocatedBuffer createBuffer(VkDeviceSize size,
                                  VkBufferUsageFlags usage,
                                  VkMemoryPropertyFlags memProps);

    /// Destroy a buffer previously created by this allocator.
    void destroyBuffer(VkBuffer buffer);

    /// Upload data to a device-local buffer via a staging buffer.
    void uploadToBuffer(VulkanContext& ctx, VkBuffer dstBuffer,
                        const void* data, VkDeviceSize size);

    /// Create an image with dedicated memory.
    AllocatedImage createImage(uint32_t width, uint32_t height,
                                uint32_t mipLevels,
                                VkSampleCountFlagBits samples,
                                VkFormat format,
                                VkImageTiling tiling,
                                VkImageUsageFlags usage,
                                VkMemoryPropertyFlags memProps);

    /// Destroy an image (and its view if any).
    void destroyImage(AllocatedImage& img);

    /// Get total allocated bytes.
    [[nodiscard]] VkDeviceSize totalAllocated() const { return totalAllocated_; }

    /// Log a budget summary to stderr (debug).
    void logBudget() const;

private:
    uint32_t findMemoryType(uint32_t typeFilter, VkMemoryPropertyFlags properties) const;

    /// Reusable staging buffer pool.
    struct StagingBuffer {
        VkBuffer       buffer = VK_NULL_HANDLE;
        VkDeviceMemory memory = VK_NULL_HANDLE;
        VkDeviceSize   size   = 0;
        void*          mapped = nullptr;
        bool           inUse  = false;
    };

    StagingBuffer acquireStaging(VkDeviceSize size);
    void releaseStaging(StagingBuffer& staging);

    VkDevice         device_  = VK_NULL_HANDLE;
    CommandPool*     cmdPool_ = nullptr;
    VkQueue          transferQueue_ = VK_NULL_HANDLE;

    VkPhysicalDeviceMemoryProperties memProperties_{};

    // Tracking all allocations for cleanup.
    struct BufferRecord {
        VkBuffer       buffer;
        VkDeviceMemory memory;
        VkDeviceSize   size;
    };
    std::unordered_map<VkBuffer, BufferRecord> bufferRecords_;
    std::mutex bufferMutex_;

    // Staging buffer pool.
    std::vector<StagingBuffer> stagingPool_;
    std::mutex stagingMutex_;

    VkDeviceSize totalAllocated_ = 0;
};

} // namespace qyik
