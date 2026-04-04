#include "core/CommandPool.h"
#include "core/VulkanContext.h"

#include <stdexcept>
#include <string>

namespace qyik {

void CommandPool::init(VulkanContext& ctx, uint32_t maxFramesInFlight) {
    VkDevice device = ctx.device();
    uint32_t graphicsFamily = ctx.queueFamilies().graphics.value();

    framePools_.resize(maxFramesInFlight);
    primaryBuffers_.resize(maxFramesInFlight);
    secondaryPools_.resize(maxFramesInFlight);
    secondaryMutexes_ = std::vector<std::mutex>(maxFramesInFlight);

    for (uint32_t i = 0; i < maxFramesInFlight; ++i) {
        // Primary command pool (resettable per frame).
        VkCommandPoolCreateInfo poolInfo{};
        poolInfo.sType            = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
        poolInfo.queueFamilyIndex = graphicsFamily;
        poolInfo.flags            = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;

        VkResult result = vkCreateCommandPool(device, &poolInfo, nullptr, &framePools_[i]);
        if (result != VK_SUCCESS) {
            throw std::runtime_error("[QyikVulkan] Failed to create frame command pool.");
        }

        // Allocate the primary command buffer.
        VkCommandBufferAllocateInfo allocInfo{};
        allocInfo.sType              = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
        allocInfo.commandPool        = framePools_[i];
        allocInfo.level              = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocInfo.commandBufferCount = 1;

        result = vkAllocateCommandBuffers(device, &allocInfo, &primaryBuffers_[i]);
        if (result != VK_SUCCESS) {
            throw std::runtime_error("[QyikVulkan] Failed to allocate primary command buffer.");
        }

        // Secondary command pool for multi-threaded recording.
        VkCommandPoolCreateInfo secondaryPoolInfo{};
        secondaryPoolInfo.sType            = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
        secondaryPoolInfo.queueFamilyIndex = graphicsFamily;
        secondaryPoolInfo.flags            = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;

        result = vkCreateCommandPool(device, &secondaryPoolInfo, nullptr, &secondaryPools_[i]);
        if (result != VK_SUCCESS) {
            throw std::runtime_error("[QyikVulkan] Failed to create secondary command pool.");
        }
    }

    // Transient pool for one-shot transfers.
    VkCommandPoolCreateInfo transientInfo{};
    transientInfo.sType            = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
    transientInfo.queueFamilyIndex = graphicsFamily;
    transientInfo.flags            = VK_COMMAND_POOL_CREATE_TRANSIENT_BIT;

    VkResult result = vkCreateCommandPool(device, &transientInfo, nullptr, &transientPool_);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create transient command pool.");
    }
}

void CommandPool::destroy(VkDevice device) {
    if (transientPool_ != VK_NULL_HANDLE) {
        vkDestroyCommandPool(device, transientPool_, nullptr);
        transientPool_ = VK_NULL_HANDLE;
    }
    for (auto pool : secondaryPools_) {
        if (pool != VK_NULL_HANDLE)
            vkDestroyCommandPool(device, pool, nullptr);
    }
    secondaryPools_.clear();

    for (auto pool : framePools_) {
        if (pool != VK_NULL_HANDLE)
            vkDestroyCommandPool(device, pool, nullptr);
    }
    framePools_.clear();
    primaryBuffers_.clear();
}

void CommandPool::resetFrame(VkDevice device, uint32_t frameIndex) {
    vkResetCommandPool(device, framePools_[frameIndex], 0);
    vkResetCommandPool(device, secondaryPools_[frameIndex], 0);
}

VkCommandBuffer CommandPool::allocateSecondary(VkDevice device, uint32_t frameIndex) {
    std::lock_guard<std::mutex> lock(secondaryMutexes_[frameIndex]);

    VkCommandBufferAllocateInfo allocInfo{};
    allocInfo.sType              = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
    allocInfo.commandPool        = secondaryPools_[frameIndex];
    allocInfo.level              = VK_COMMAND_BUFFER_LEVEL_SECONDARY;
    allocInfo.commandBufferCount = 1;

    VkCommandBuffer buffer;
    VkResult result = vkAllocateCommandBuffers(device, &allocInfo, &buffer);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to allocate secondary command buffer.");
    }
    return buffer;
}

VkCommandBuffer CommandPool::beginTransient(VkDevice device) {
    std::lock_guard<std::mutex> lock(transientMutex_);

    VkCommandBufferAllocateInfo allocInfo{};
    allocInfo.sType              = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
    allocInfo.commandPool        = transientPool_;
    allocInfo.level              = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    allocInfo.commandBufferCount = 1;

    VkCommandBuffer cmdBuffer;
    VkResult result = vkAllocateCommandBuffers(device, &allocInfo, &cmdBuffer);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to allocate transient command buffer.");
    }

    VkCommandBufferBeginInfo beginInfo{};
    beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
    beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;

    vkBeginCommandBuffer(cmdBuffer, &beginInfo);
    return cmdBuffer;
}

void CommandPool::endTransient(VkDevice device, VkQueue queue, VkCommandBuffer cmdBuffer) {
    vkEndCommandBuffer(cmdBuffer);

    VkSubmitInfo submitInfo{};
    submitInfo.sType              = VK_STRUCTURE_TYPE_SUBMIT_INFO;
    submitInfo.commandBufferCount = 1;
    submitInfo.pCommandBuffers    = &cmdBuffer;

    VkFence fence;
    VkFenceCreateInfo fenceInfo{};
    fenceInfo.sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO;
    vkCreateFence(device, &fenceInfo, nullptr, &fence);

    vkQueueSubmit(queue, 1, &submitInfo, fence);
    vkWaitForFences(device, 1, &fence, VK_TRUE, UINT64_MAX);

    vkDestroyFence(device, fence, nullptr);

    std::lock_guard<std::mutex> lock(transientMutex_);
    vkFreeCommandBuffers(device, transientPool_, 1, &cmdBuffer);
}

} // namespace qyik
