#pragma once

#include <vulkan/vulkan.h>
#include <glm/glm.hpp>

#include <vector>
#include <cstdint>

namespace qyik {

class VulkanContext;
class RenderPass;
class ShaderManager;

/// Weighted Blended Order-Independent Transparency (OIT).
/// Uses two render targets:
///   - accumulation: sum of (color * weight)
///   - revealage:    product of (1 - alpha)
/// Composited in a fullscreen pass afterwards.
class TranslucentPipeline {
public:
    TranslucentPipeline() = default;
    ~TranslucentPipeline() = default;

    void init(VulkanContext& ctx, RenderPass& renderPass, ShaderManager& shaderMgr,
              VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);
    void destroy(VkDevice device);

    /// Record translucent draw commands (water, glass, etc.).
    void recordCommands(VkCommandBuffer cmd, VkDescriptorSet globalDesc,
                        VkBuffer vertexBuffer, VkBuffer indexBuffer,
                        uint32_t indexCount, const glm::mat4& model);

    [[nodiscard]] VkPipeline       pipeline()       const { return pipeline_; }
    [[nodiscard]] VkPipelineLayout pipelineLayout() const { return pipelineLayout_; }

private:
    void createPipeline(VkDevice device, RenderPass& renderPass, ShaderManager& shaderMgr,
                        VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);

    VkPipeline       pipeline_       = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;
};

} // namespace qyik
