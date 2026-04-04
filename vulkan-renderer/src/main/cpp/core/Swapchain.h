#pragma once

#include <vulkan/vulkan.h>
#include <vector>
#include <cstdint>

namespace qyik {

class VulkanContext;

struct SwapchainSupportDetails {
    VkSurfaceCapabilitiesKHR        capabilities{};
    std::vector<VkSurfaceFormatKHR> formats;
    std::vector<VkPresentModeKHR>   presentModes;
};

class Swapchain {
public:
    Swapchain() = default;
    ~Swapchain();

    Swapchain(const Swapchain&) = delete;
    Swapchain& operator=(const Swapchain&) = delete;

    /// Create (or recreate) the swapchain for the given context.
    /// @param renderScale  A multiplier in (0,1] for dynamic resolution.
    void init(VulkanContext& ctx, uint32_t width, uint32_t height,
              bool vsync, bool tripleBuffering, float renderScale = 1.0f);
    void destroy(VkDevice device);

    /// Recreate the swapchain (e.g. on window resize).
    void recreate(VulkanContext& ctx, uint32_t width, uint32_t height,
                  bool vsync, bool tripleBuffering, float renderScale = 1.0f);

    /// Acquire the next image. Returns VK_SUCCESS, VK_SUBOPTIMAL_KHR, or VK_ERROR_OUT_OF_DATE_KHR.
    VkResult acquireNextImage(VkDevice device, VkSemaphore semaphore, uint32_t& imageIndex);

    /// Present the rendered image.
    VkResult present(VkQueue presentQueue, VkSemaphore waitSemaphore, uint32_t imageIndex);

    // --- Accessors --------------------------------------------------------
    [[nodiscard]] VkSwapchainKHR   handle()       const { return swapchain_; }
    [[nodiscard]] VkFormat         imageFormat()   const { return imageFormat_; }
    [[nodiscard]] VkExtent2D       extent()        const { return extent_; }
    [[nodiscard]] uint32_t         imageCount()    const { return static_cast<uint32_t>(images_.size()); }
    [[nodiscard]] VkImageView      imageView(uint32_t i) const { return imageViews_[i]; }
    [[nodiscard]] const std::vector<VkImageView>& imageViews() const { return imageViews_; }

    /// Query swapchain support details for a given physical device / surface.
    static SwapchainSupportDetails querySupport(VkPhysicalDevice device, VkSurfaceKHR surface);

private:
    VkSurfaceFormatKHR chooseFormat(const std::vector<VkSurfaceFormatKHR>& available);
    VkPresentModeKHR   choosePresentMode(const std::vector<VkPresentModeKHR>& available, bool vsync);
    VkExtent2D         chooseExtent(const VkSurfaceCapabilitiesKHR& caps,
                                    uint32_t width, uint32_t height, float renderScale);

    void createImageViews(VkDevice device);

    VkSwapchainKHR             swapchain_   = VK_NULL_HANDLE;
    VkFormat                   imageFormat_  = VK_FORMAT_UNDEFINED;
    VkExtent2D                 extent_       = {0, 0};
    std::vector<VkImage>       images_;
    std::vector<VkImageView>   imageViews_;
};

} // namespace qyik
