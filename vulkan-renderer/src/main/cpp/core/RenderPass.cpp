#include "core/RenderPass.h"
#include "core/VulkanContext.h"
#include "core/Swapchain.h"

#include <array>
#include <stdexcept>

namespace qyik {

void RenderPass::init(VulkanContext& ctx, VkFormat colorFormat, VkFormat depthFormat,
                      VkSampleCountFlagBits msaaSamples) {
    VkDevice device = ctx.device();

    // ---- Attachments --------------------------------------------------------
    // 0: MSAA color (or single-sample color if MSAA disabled)
    VkAttachmentDescription colorAttachment{};
    colorAttachment.format         = colorFormat;
    colorAttachment.samples        = msaaSamples;
    colorAttachment.loadOp         = VK_ATTACHMENT_LOAD_OP_CLEAR;
    colorAttachment.storeOp        = (msaaSamples == VK_SAMPLE_COUNT_1_BIT)
                                     ? VK_ATTACHMENT_STORE_OP_STORE
                                     : VK_ATTACHMENT_STORE_OP_DONT_CARE;
    colorAttachment.stencilLoadOp  = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    colorAttachment.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    colorAttachment.initialLayout  = VK_IMAGE_LAYOUT_UNDEFINED;
    colorAttachment.finalLayout    = (msaaSamples == VK_SAMPLE_COUNT_1_BIT)
                                     ? VK_IMAGE_LAYOUT_PRESENT_SRC_KHR
                                     : VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;

    // 1: Depth attachment
    VkAttachmentDescription depthAttachment{};
    depthAttachment.format         = depthFormat;
    depthAttachment.samples        = msaaSamples;
    depthAttachment.loadOp         = VK_ATTACHMENT_LOAD_OP_CLEAR;
    depthAttachment.storeOp        = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    depthAttachment.stencilLoadOp  = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    depthAttachment.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    depthAttachment.initialLayout  = VK_IMAGE_LAYOUT_UNDEFINED;
    depthAttachment.finalLayout    = VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;

    // 2: Resolve attachment (only used when MSAA > 1)
    VkAttachmentDescription resolveAttachment{};
    resolveAttachment.format         = colorFormat;
    resolveAttachment.samples        = VK_SAMPLE_COUNT_1_BIT;
    resolveAttachment.loadOp         = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    resolveAttachment.storeOp        = VK_ATTACHMENT_STORE_OP_STORE;
    resolveAttachment.stencilLoadOp  = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    resolveAttachment.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    resolveAttachment.initialLayout  = VK_IMAGE_LAYOUT_UNDEFINED;
    resolveAttachment.finalLayout    = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;

    std::vector<VkAttachmentDescription> attachments = {colorAttachment, depthAttachment};
    if (msaaSamples != VK_SAMPLE_COUNT_1_BIT) {
        attachments.push_back(resolveAttachment);
    }

    // ---- Attachment references ---------------------------------------------
    VkAttachmentReference colorRef{};
    colorRef.attachment = 0;
    colorRef.layout     = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;

    VkAttachmentReference depthRef{};
    depthRef.attachment = 1;
    depthRef.layout     = VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;

    VkAttachmentReference resolveRef{};
    resolveRef.attachment = 2;
    resolveRef.layout     = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;

    // ---- Subpasses ---------------------------------------------------------
    std::array<VkSubpassDescription, SUBPASS_COUNT> subpasses{};
    for (uint32_t i = 0; i < SUBPASS_COUNT; ++i) {
        subpasses[i].pipelineBindPoint       = VK_PIPELINE_BIND_POINT_GRAPHICS;
        subpasses[i].colorAttachmentCount    = 1;
        subpasses[i].pColorAttachments       = &colorRef;
        subpasses[i].pDepthStencilAttachment = &depthRef;
        subpasses[i].pResolveAttachments     = nullptr;
    }
    // Only the last subpass resolves MSAA.
    if (msaaSamples != VK_SAMPLE_COUNT_1_BIT) {
        subpasses[SUBPASS_UI].pResolveAttachments = &resolveRef;
    }

    // ---- Subpass dependencies ----------------------------------------------
    std::vector<VkSubpassDependency> dependencies;

    // External -> terrain
    {
        VkSubpassDependency dep{};
        dep.srcSubpass    = VK_SUBPASS_EXTERNAL;
        dep.dstSubpass    = SUBPASS_TERRAIN;
        dep.srcStageMask  = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                            VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT;
        dep.dstStageMask  = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                            VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT;
        dep.srcAccessMask = 0;
        dep.dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT |
                            VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
        dependencies.push_back(dep);
    }

    // Sequential subpass dependencies.
    for (uint32_t i = 0; i < SUBPASS_COUNT - 1; ++i) {
        VkSubpassDependency dep{};
        dep.srcSubpass      = i;
        dep.dstSubpass      = i + 1;
        dep.srcStageMask    = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                              VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
        dep.dstStageMask    = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT |
                              VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT;
        dep.srcAccessMask   = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT |
                              VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
        dep.dstAccessMask   = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT |
                              VK_ACCESS_COLOR_ATTACHMENT_READ_BIT |
                              VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT;
        dep.dependencyFlags = VK_DEPENDENCY_BY_REGION_BIT;
        dependencies.push_back(dep);
    }

    // ---- Create render pass ------------------------------------------------
    VkRenderPassCreateInfo renderPassInfo{};
    renderPassInfo.sType           = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
    renderPassInfo.attachmentCount = static_cast<uint32_t>(attachments.size());
    renderPassInfo.pAttachments    = attachments.data();
    renderPassInfo.subpassCount    = static_cast<uint32_t>(subpasses.size());
    renderPassInfo.pSubpasses      = subpasses.data();
    renderPassInfo.dependencyCount = static_cast<uint32_t>(dependencies.size());
    renderPassInfo.pDependencies   = dependencies.data();

    VkResult result = vkCreateRenderPass(device, &renderPassInfo, nullptr, &renderPass_);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create render pass, VkResult=" +
                                 std::to_string(static_cast<int>(result)));
    }
}

void RenderPass::destroy(VkDevice device) {
    destroyFramebuffers(device);
    if (renderPass_ != VK_NULL_HANDLE) {
        vkDestroyRenderPass(device, renderPass_, nullptr);
        renderPass_ = VK_NULL_HANDLE;
    }
}

void RenderPass::createFramebuffers(VkDevice device, const Swapchain& swapchain,
                                     VkImageView depthView, VkImageView msaaColorView,
                                     VkSampleCountFlagBits msaaSamples) {
    destroyFramebuffers(device);

    framebuffers_.resize(swapchain.imageCount());
    for (uint32_t i = 0; i < swapchain.imageCount(); ++i) {
        std::vector<VkImageView> attachments;
        if (msaaSamples != VK_SAMPLE_COUNT_1_BIT) {
            // MSAA color | depth | resolve (swapchain image)
            attachments = {msaaColorView, depthView, swapchain.imageView(i)};
        } else {
            // color (swapchain image) | depth
            attachments = {swapchain.imageView(i), depthView};
        }

        VkFramebufferCreateInfo fbInfo{};
        fbInfo.sType           = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
        fbInfo.renderPass      = renderPass_;
        fbInfo.attachmentCount = static_cast<uint32_t>(attachments.size());
        fbInfo.pAttachments    = attachments.data();
        fbInfo.width           = swapchain.extent().width;
        fbInfo.height          = swapchain.extent().height;
        fbInfo.layers          = 1;

        VkResult result = vkCreateFramebuffer(device, &fbInfo, nullptr, &framebuffers_[i]);
        if (result != VK_SUCCESS) {
            throw std::runtime_error("[QyikVulkan] Failed to create framebuffer.");
        }
    }
}

void RenderPass::destroyFramebuffers(VkDevice device) {
    for (auto fb : framebuffers_) {
        if (fb != VK_NULL_HANDLE)
            vkDestroyFramebuffer(device, fb, nullptr);
    }
    framebuffers_.clear();
}

VkFormat RenderPass::findDepthFormat(VkPhysicalDevice physicalDevice) {
    return findSupportedFormat(
        physicalDevice,
        {VK_FORMAT_D32_SFLOAT, VK_FORMAT_D32_SFLOAT_S8_UINT, VK_FORMAT_D24_UNORM_S8_UINT},
        VK_IMAGE_TILING_OPTIMAL,
        VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT);
}

VkFormat RenderPass::findSupportedFormat(VkPhysicalDevice physicalDevice,
                                          const std::vector<VkFormat>& candidates,
                                          VkImageTiling tiling,
                                          VkFormatFeatureFlags features) {
    for (VkFormat format : candidates) {
        VkFormatProperties props;
        vkGetPhysicalDeviceFormatProperties(physicalDevice, format, &props);
        if (tiling == VK_IMAGE_TILING_LINEAR &&
            (props.linearTilingFeatures & features) == features) {
            return format;
        }
        if (tiling == VK_IMAGE_TILING_OPTIMAL &&
            (props.optimalTilingFeatures & features) == features) {
            return format;
        }
    }
    throw std::runtime_error("[QyikVulkan] Failed to find supported depth format.");
}

} // namespace qyik
