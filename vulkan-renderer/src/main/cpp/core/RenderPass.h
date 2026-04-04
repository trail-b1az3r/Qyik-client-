#pragma once

#include <vulkan/vulkan.h>
#include <vector>
#include <cstdint>

namespace qyik {

class VulkanContext;
class Swapchain;

/// Subpass indices used throughout the renderer.
enum SubpassIndex : uint32_t {
    SUBPASS_TERRAIN     = 0,
    SUBPASS_ENTITIES    = 1,
    SUBPASS_TRANSLUCENT = 2,
    SUBPASS_UI          = 3,
    SUBPASS_COUNT       = 4
};

class RenderPass {
public:
    RenderPass() = default;
    ~RenderPass() = default;

    /// Create the main render pass with color + depth, MSAA resolve, and 4 subpasses.
    void init(VulkanContext& ctx, VkFormat colorFormat, VkFormat depthFormat,
              VkSampleCountFlagBits msaaSamples);
    void destroy(VkDevice device);

    /// Create framebuffers for each swapchain image.
    void createFramebuffers(VkDevice device, const Swapchain& swapchain,
                            VkImageView depthView, VkImageView colorResolveView,
                            VkSampleCountFlagBits msaaSamples);
    void destroyFramebuffers(VkDevice device);

    [[nodiscard]] VkRenderPass   handle()                    const { return renderPass_; }
    [[nodiscard]] VkFramebuffer  framebuffer(uint32_t index) const { return framebuffers_[index]; }
    [[nodiscard]] uint32_t       framebufferCount()          const { return static_cast<uint32_t>(framebuffers_.size()); }

    /// Find a suitable depth format.
    static VkFormat findDepthFormat(VkPhysicalDevice physicalDevice);

private:
    static VkFormat findSupportedFormat(VkPhysicalDevice physicalDevice,
                                        const std::vector<VkFormat>& candidates,
                                        VkImageTiling tiling,
                                        VkFormatFeatureFlags features);

    VkRenderPass              renderPass_ = VK_NULL_HANDLE;
    std::vector<VkFramebuffer> framebuffers_;
};

} // namespace qyik
