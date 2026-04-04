#include "memory/VulkanAllocator.h"
#include "core/VulkanContext.h"
#include "core/CommandPool.h"

#include <cstring>
#include <iostream>
#include <stdexcept>

namespace qyik {

void VulkanAllocator::init(VulkanContext& ctx, CommandPool& cmdPool) {
    device_        = ctx.device();
    cmdPool_       = &cmdPool;
    transferQueue_ = ctx.transferQueue() ? ctx.transferQueue() : ctx.graphicsQueue();
    memProperties_ = ctx.memoryProperties();
}

void VulkanAllocator::destroy() {
    // Destroy any remaining staging buffers.
    {
        std::lock_guard<std::mutex> lock(stagingMutex_);
        for (auto& s : stagingPool_) {
            if (s.mapped) vkUnmapMemory(device_, s.memory);
            vkDestroyBuffer(device_, s.buffer, nullptr);
            vkFreeMemory(device_, s.memory, nullptr);
        }
        stagingPool_.clear();
    }

    // Destroy any tracked buffers that were not explicitly freed.
    {
        std::lock_guard<std::mutex> lock(bufferMutex_);
        for (auto& [handle, rec] : bufferRecords_) {
            vkDestroyBuffer(device_, rec.buffer, nullptr);
            vkFreeMemory(device_, rec.memory, nullptr);
        }
        bufferRecords_.clear();
    }

    totalAllocated_ = 0;
}

AllocatedBuffer VulkanAllocator::createBuffer(VkDeviceSize size,
                                               VkBufferUsageFlags usage,
                                               VkMemoryPropertyFlags memProps) {
    VkBufferCreateInfo bufferInfo{};
    bufferInfo.sType       = VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO;
    bufferInfo.size        = size;
    bufferInfo.usage       = usage;
    bufferInfo.sharingMode = VK_SHARING_MODE_EXCLUSIVE;

    VkBuffer buffer;
    VkResult result = vkCreateBuffer(device_, &bufferInfo, nullptr, &buffer);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create buffer.");
    }

    VkMemoryRequirements memReqs;
    vkGetBufferMemoryRequirements(device_, buffer, &memReqs);

    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType           = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize  = memReqs.size;
    allocInfo.memoryTypeIndex = findMemoryType(memReqs.memoryTypeBits, memProps);

    VkDeviceMemory memory;
    result = vkAllocateMemory(device_, &allocInfo, nullptr, &memory);
    if (result != VK_SUCCESS) {
        vkDestroyBuffer(device_, buffer, nullptr);
        throw std::runtime_error("[QyikVulkan] Failed to allocate buffer memory.");
    }

    vkBindBufferMemory(device_, buffer, memory, 0);

    AllocatedBuffer ab{};
    ab.buffer = buffer;
    ab.memory = memory;
    ab.size   = size;

    // Persistently map host-visible buffers.
    if (memProps & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) {
        vkMapMemory(device_, memory, 0, size, 0, &ab.mappedData);
    }

    {
        std::lock_guard<std::mutex> lock(bufferMutex_);
        bufferRecords_[buffer] = {buffer, memory, size};
        totalAllocated_ += memReqs.size;
    }

    return ab;
}

void VulkanAllocator::destroyBuffer(VkBuffer buffer) {
    std::lock_guard<std::mutex> lock(bufferMutex_);
    auto it = bufferRecords_.find(buffer);
    if (it == bufferRecords_.end()) return;

    vkDestroyBuffer(device_, it->second.buffer, nullptr);
    vkFreeMemory(device_, it->second.memory, nullptr);
    totalAllocated_ -= it->second.size;
    bufferRecords_.erase(it);
}

void VulkanAllocator::uploadToBuffer(VulkanContext& ctx, VkBuffer dstBuffer,
                                      const void* data, VkDeviceSize size) {
    auto staging = acquireStaging(size);

    std::memcpy(staging.mapped, data, static_cast<size_t>(size));

    // Record a copy command.
    VkCommandBuffer cmd = cmdPool_->beginTransient(device_);

    VkBufferCopy copyRegion{};
    copyRegion.size = size;
    vkCmdCopyBuffer(cmd, staging.buffer, dstBuffer, 1, &copyRegion);

    cmdPool_->endTransient(device_, transferQueue_, cmd);

    releaseStaging(staging);
}

AllocatedImage VulkanAllocator::createImage(uint32_t width, uint32_t height,
                                             uint32_t mipLevels,
                                             VkSampleCountFlagBits samples,
                                             VkFormat format,
                                             VkImageTiling tiling,
                                             VkImageUsageFlags usage,
                                             VkMemoryPropertyFlags memProps) {
    VkImageCreateInfo imageInfo{};
    imageInfo.sType         = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
    imageInfo.imageType     = VK_IMAGE_TYPE_2D;
    imageInfo.extent.width  = width;
    imageInfo.extent.height = height;
    imageInfo.extent.depth  = 1;
    imageInfo.mipLevels     = mipLevels;
    imageInfo.arrayLayers   = 1;
    imageInfo.format        = format;
    imageInfo.tiling        = tiling;
    imageInfo.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    imageInfo.usage         = usage;
    imageInfo.samples       = samples;
    imageInfo.sharingMode   = VK_SHARING_MODE_EXCLUSIVE;

    AllocatedImage result{};
    VkResult vr = vkCreateImage(device_, &imageInfo, nullptr, &result.image);
    if (vr != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create image.");
    }

    VkMemoryRequirements memReqs;
    vkGetImageMemoryRequirements(device_, result.image, &memReqs);

    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType           = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize  = memReqs.size;
    allocInfo.memoryTypeIndex = findMemoryType(memReqs.memoryTypeBits, memProps);

    vr = vkAllocateMemory(device_, &allocInfo, nullptr, &result.memory);
    if (vr != VK_SUCCESS) {
        vkDestroyImage(device_, result.image, nullptr);
        throw std::runtime_error("[QyikVulkan] Failed to allocate image memory.");
    }

    vkBindImageMemory(device_, result.image, result.memory, 0);
    totalAllocated_ += memReqs.size;
    return result;
}

void VulkanAllocator::destroyImage(AllocatedImage& img) {
    if (img.view != VK_NULL_HANDLE)   vkDestroyImageView(device_, img.view, nullptr);
    if (img.image != VK_NULL_HANDLE)  vkDestroyImage(device_, img.image, nullptr);
    if (img.memory != VK_NULL_HANDLE) vkFreeMemory(device_, img.memory, nullptr);
    img = {};
}

void VulkanAllocator::logBudget() const {
    std::cerr << "[QyikVulkan] Total GPU memory allocated: "
              << (totalAllocated_ / (1024 * 1024)) << " MiB\n";

    for (uint32_t i = 0; i < memProperties_.memoryHeapCount; ++i) {
        auto& heap = memProperties_.memoryHeaps[i];
        std::cerr << "  Heap " << i << ": "
                  << (heap.size / (1024 * 1024)) << " MiB"
                  << ((heap.flags & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) ? " [device-local]" : "")
                  << "\n";
    }
}

// --- Private ----------------------------------------------------------------

uint32_t VulkanAllocator::findMemoryType(uint32_t typeFilter,
                                          VkMemoryPropertyFlags properties) const {
    for (uint32_t i = 0; i < memProperties_.memoryTypeCount; ++i) {
        if ((typeFilter & (1 << i)) &&
            (memProperties_.memoryTypes[i].propertyFlags & properties) == properties) {
            return i;
        }
    }
    throw std::runtime_error("[QyikVulkan] Failed to find suitable memory type.");
}

VulkanAllocator::StagingBuffer VulkanAllocator::acquireStaging(VkDeviceSize size) {
    {
        std::lock_guard<std::mutex> lock(stagingMutex_);
        for (auto& s : stagingPool_) {
            if (!s.inUse && s.size >= size) {
                s.inUse = true;
                return s;
            }
        }
    }

    // Create a new staging buffer.
    VkDeviceSize allocSize = std::max(size, static_cast<VkDeviceSize>(4 * 1024 * 1024)); // min 4 MiB

    VkBufferCreateInfo bufferInfo{};
    bufferInfo.sType       = VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO;
    bufferInfo.size        = allocSize;
    bufferInfo.usage       = VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
    bufferInfo.sharingMode = VK_SHARING_MODE_EXCLUSIVE;

    StagingBuffer staging{};
    staging.size  = allocSize;
    staging.inUse = true;

    VkResult result = vkCreateBuffer(device_, &bufferInfo, nullptr, &staging.buffer);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create staging buffer.");
    }

    VkMemoryRequirements memReqs;
    vkGetBufferMemoryRequirements(device_, staging.buffer, &memReqs);

    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType           = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize  = memReqs.size;
    allocInfo.memoryTypeIndex = findMemoryType(
        memReqs.memoryTypeBits,
        VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);

    result = vkAllocateMemory(device_, &allocInfo, nullptr, &staging.memory);
    if (result != VK_SUCCESS) {
        vkDestroyBuffer(device_, staging.buffer, nullptr);
        throw std::runtime_error("[QyikVulkan] Failed to allocate staging memory.");
    }

    vkBindBufferMemory(device_, staging.buffer, staging.memory, 0);
    vkMapMemory(device_, staging.memory, 0, allocSize, 0, &staging.mapped);

    {
        std::lock_guard<std::mutex> lock(stagingMutex_);
        stagingPool_.push_back(staging);
    }

    return staging;
}

void VulkanAllocator::releaseStaging(StagingBuffer& staging) {
    std::lock_guard<std::mutex> lock(stagingMutex_);
    for (auto& s : stagingPool_) {
        if (s.buffer == staging.buffer) {
            s.inUse = false;
            return;
        }
    }
}

} // namespace qyik
