#pragma once

#include <vulkan/vulkan.h>
#include <glm/glm.hpp>

#include <vector>
#include <cstdint>

namespace qyik {

class VulkanContext;
class RenderPass;
class ShaderManager;

/// Per-vertex data for entity meshes (skeletal animation ready).
struct EntityVertex {
    glm::vec3 position;
    glm::vec3 normal;
    glm::vec2 texCoord;
    glm::ivec4 boneIndices;   // up to 4 bone influences
    glm::vec4  boneWeights;

    static VkVertexInputBindingDescription bindingDescription();
    static std::vector<VkVertexInputAttributeDescription> attributeDescriptions();
};

/// Push constants for per-entity data.
struct EntityPushConstants {
    glm::mat4 model;       // model transform
    glm::vec4 tintColor;   // entity tint / damage flash
};

class EntityPipeline {
public:
    EntityPipeline() = default;
    ~EntityPipeline() = default;

    void init(VulkanContext& ctx, RenderPass& renderPass, ShaderManager& shaderMgr,
              VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);
    void destroy(VkDevice device);

    /// Record draw commands for a batch of entities.
    /// entityData is an array of (vertexBuffer, indexBuffer, indexCount, pushConstants) tuples
    /// managed by the caller.
    void recordCommands(VkCommandBuffer cmd, VkDescriptorSet globalDesc,
                        const std::vector<std::tuple<VkBuffer, VkBuffer, uint32_t, EntityPushConstants>>& entities);

    [[nodiscard]] VkPipeline       pipeline()       const { return pipeline_; }
    [[nodiscard]] VkPipelineLayout pipelineLayout() const { return pipelineLayout_; }

private:
    void createPipeline(VkDevice device, RenderPass& renderPass, ShaderManager& shaderMgr,
                        VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);

    VkPipeline       pipeline_       = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;
};

} // namespace qyik
