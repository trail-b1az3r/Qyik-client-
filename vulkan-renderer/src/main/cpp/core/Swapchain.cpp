#include "core/Swapchain.h"
#include "core/VulkanContext.h"

#include <algorithm>
#include <limits>
#include <stdexcept>

namespace qyik {

Swapchain::~Swapchain() {
    // Caller must call destroy() before destruction with the VkDevice.
}

void Swapchain::init(VulkanContext& ctx, uint32_t width, uint32_t height,
                     bool vsync, bool tripleBuffering, float renderScale) {
    auto support = querySupport(ctx.physicalDevice(), ctx.surface());

    auto surfaceFormat = chooseFormat(support.formats);
    auto presentMode   = choosePresentMode(support.presentModes, vsync);
    auto ext           = chooseExtent(support.capabilities, width, height, renderScale);

    // Image count: prefer triple buffering if requested.
    uint32_t imageCount = support.capabilities.minImageCount + 1;
    if (tripleBuffering && imageCount < 3) {
        imageCount = 3;
    }
    if (support.capabilities.maxImageCount > 0 &&
        imageCount > support.capabilities.maxImageCount) {
        imageCount = support.capabilities.maxImageCount;
    }

    VkSwapchainCreateInfoKHR createInfo{};
    createInfo.sType            = VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR;
    createInfo.surface          = ctx.surface();
    createInfo.minImageCount    = imageCount;
    createInfo.imageFormat      = surfaceFormat.format;
    createInfo.imageColorSpace  = surfaceFormat.colorSpace;
    createInfo.imageExtent      = ext;
    createInfo.imageArrayLayers = 1;
    createInfo.imageUsage       = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;

    const auto& families = ctx.queueFamilies();
    uint32_t queueFamilyIndices[] = {families.graphics.value(), families.present.value()};

    if (families.graphics != families.present) {
        createInfo.imageSharingMode      = VK_SHARING_MODE_CONCURRENT;
        createInfo.queueFamilyIndexCount = 2;
        createInfo.pQueueFamilyIndices   = queueFamilyIndices;
    } else {
        createInfo.imageSharingMode      = VK_SHARING_MODE_EXCLUSIVE;
        createInfo.queueFamilyIndexCount = 0;
        createInfo.pQueueFamilyIndices   = nullptr;
    }

    createInfo.preTransform   = support.capabilities.currentTransform;
    createInfo.compositeAlpha = VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
    createInfo.presentMode    = presentMode;
    createInfo.clipped        = VK_TRUE;
    createInfo.oldSwapchain   = swapchain_; // VK_NULL_HANDLE on first creation.

    VkResult result = vkCreateSwapchainKHR(ctx.device(), &createInfo, nullptr, &swapchain_);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create swapchain.");
    }

    // If we recreated from an old swapchain, destroy the old one.
    if (createInfo.oldSwapchain != VK_NULL_HANDLE) {
        vkDestroySwapchainKHR(ctx.device(), createInfo.oldSwapchain, nullptr);
    }

    imageFormat_ = surfaceFormat.format;
    extent_      = ext;

    // Retrieve images.
    uint32_t count = 0;
    vkGetSwapchainImagesKHR(ctx.device(), swapchain_, &count, nullptr);
    images_.resize(count);
    vkGetSwapchainImagesKHR(ctx.device(), swapchain_, &count, images_.data());

    createImageViews(ctx.device());
}

void Swapchain::destroy(VkDevice device) {
    for (auto view : imageViews_) {
        if (view != VK_NULL_HANDLE)
            vkDestroyImageView(device, view, nullptr);
    }
    imageViews_.clear();
    images_.clear();

    if (swapchain_ != VK_NULL_HANDLE) {
        vkDestroySwapchainKHR(device, swapchain_, nullptr);
        swapchain_ = VK_NULL_HANDLE;
    }
}

void Swapchain::recreate(VulkanContext& ctx, uint32_t width, uint32_t height,
                         bool vsync, bool tripleBuffering, float renderScale) {
    vkDeviceWaitIdle(ctx.device());

    for (auto view : imageViews_) {
        vkDestroyImageView(ctx.device(), view, nullptr);
    }
    imageViews_.clear();
    images_.clear();

    // init() handles oldSwapchain handoff internally.
    init(ctx, width, height, vsync, tripleBuffering, renderScale);
}

VkResult Swapchain::acquireNextImage(VkDevice device, VkSemaphore semaphore, uint32_t& imageIndex) {
    return vkAcquireNextImageKHR(device, swapchain_,
                                 std::numeric_limits<uint64_t>::max(),
                                 semaphore, VK_NULL_HANDLE, &imageIndex);
}

VkResult Swapchain::present(VkQueue presentQueue, VkSemaphore waitSemaphore, uint32_t imageIndex) {
    VkPresentInfoKHR presentInfo{};
    presentInfo.sType              = VK_STRUCTURE_TYPE_PRESENT_INFO_KHR;
    presentInfo.waitSemaphoreCount = 1;
    presentInfo.pWaitSemaphores    = &waitSemaphore;
    presentInfo.swapchainCount     = 1;
    presentInfo.pSwapchains        = &swapchain_;
    presentInfo.pImageIndices      = &imageIndex;

    return vkQueuePresentKHR(presentQueue, &presentInfo);
}

// --- Query support ----------------------------------------------------------

SwapchainSupportDetails Swapchain::querySupport(VkPhysicalDevice device, VkSurfaceKHR surface) {
    SwapchainSupportDetails details;
    vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device, surface, &details.capabilities);

    uint32_t formatCount = 0;
    vkGetPhysicalDeviceSurfaceFormatsKHR(device, surface, &formatCount, nullptr);
    if (formatCount > 0) {
        details.formats.resize(formatCount);
        vkGetPhysicalDeviceSurfaceFormatsKHR(device, surface, &formatCount, details.formats.data());
    }

    uint32_t presentModeCount = 0;
    vkGetPhysicalDeviceSurfacePresentModesKHR(device, surface, &presentModeCount, nullptr);
    if (presentModeCount > 0) {
        details.presentModes.resize(presentModeCount);
        vkGetPhysicalDeviceSurfacePresentModesKHR(device, surface, &presentModeCount,
                                                   details.presentModes.data());
    }
    return details;
}

// --- Selection helpers ------------------------------------------------------

VkSurfaceFormatKHR Swapchain::chooseFormat(const std::vector<VkSurfaceFormatKHR>& available) {
    for (auto& fmt : available) {
        if (fmt.format == VK_FORMAT_B8G8R8A8_SRGB &&
            fmt.colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) {
            return fmt;
        }
    }
    return available[0];
}

VkPresentModeKHR Swapchain::choosePresentMode(const std::vector<VkPresentModeKHR>& available,
                                               bool vsync) {
    if (vsync) {
        return VK_PRESENT_MODE_FIFO_KHR; // guaranteed available
    }

    // Prefer mailbox (lowest latency, no tearing).
    for (auto mode : available) {
        if (mode == VK_PRESENT_MODE_MAILBOX_KHR) return mode;
    }
    // Fallback to immediate if mailbox unavailable.
    for (auto mode : available) {
        if (mode == VK_PRESENT_MODE_IMMEDIATE_KHR) return mode;
    }
    return VK_PRESENT_MODE_FIFO_KHR;
}

VkExtent2D Swapchain::chooseExtent(const VkSurfaceCapabilitiesKHR& caps,
                                    uint32_t width, uint32_t height, float renderScale) {
    if (caps.currentExtent.width != std::numeric_limits<uint32_t>::max()) {
        // Apply dynamic resolution scaling.
        VkExtent2D scaled;
        scaled.width  = static_cast<uint32_t>(caps.currentExtent.width  * renderScale);
        scaled.height = static_cast<uint32_t>(caps.currentExtent.height * renderScale);
        scaled.width  = std::clamp(scaled.width,  caps.minImageExtent.width,  caps.maxImageExtent.width);
        scaled.height = std::clamp(scaled.height, caps.minImageExtent.height, caps.maxImageExtent.height);
        return scaled;
    }

    VkExtent2D actual;
    actual.width  = static_cast<uint32_t>(width  * renderScale);
    actual.height = static_cast<uint32_t>(height * renderScale);
    actual.width  = std::clamp(actual.width,  caps.minImageExtent.width,  caps.maxImageExtent.width);
    actual.height = std::clamp(actual.height, caps.minImageExtent.height, caps.maxImageExtent.height);
    return actual;
}

void Swapchain::createImageViews(VkDevice device) {
    imageViews_.resize(images_.size());
    for (size_t i = 0; i < images_.size(); ++i) {
        VkImageViewCreateInfo viewInfo{};
        viewInfo.sType    = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
        viewInfo.image    = images_[i];
        viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
        viewInfo.format   = imageFormat_;
        viewInfo.components.r = VK_COMPONENT_SWIZZLE_IDENTITY;
        viewInfo.components.g = VK_COMPONENT_SWIZZLE_IDENTITY;
        viewInfo.components.b = VK_COMPONENT_SWIZZLE_IDENTITY;
        viewInfo.components.a = VK_COMPONENT_SWIZZLE_IDENTITY;
        viewInfo.subresourceRange.aspectMask     = VK_IMAGE_ASPECT_COLOR_BIT;
        viewInfo.subresourceRange.baseMipLevel   = 0;
        viewInfo.subresourceRange.levelCount     = 1;
        viewInfo.subresourceRange.baseArrayLayer = 0;
        viewInfo.subresourceRange.layerCount     = 1;

        VkResult result = vkCreateImageView(device, &viewInfo, nullptr, &imageViews_[i]);
        if (result != VK_SUCCESS) {
            throw std::runtime_error("[QyikVulkan] Failed to create swapchain image view.");
        }
    }
}

} // namespace qyik
