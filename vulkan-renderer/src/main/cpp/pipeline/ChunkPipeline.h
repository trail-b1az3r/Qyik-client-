#pragma once

#include <vulkan/vulkan.h>
#include <glm/glm.hpp>

#include <vector>
#include <unordered_map>
#include <cstdint>
#include <mutex>

namespace qyik {

class VulkanContext;
class RenderPass;
class ShaderManager;
class VulkanAllocator;

/// Packed chunk vertex: position encoded as a single uint32, plus texcoord,
/// normal index, light level, and ambient occlusion.
struct ChunkVertex {
    uint32_t packedPosition;  // x:5 | y:9 | z:5 | face:3 | ao:2 | light:4 | pad:4
    uint16_t texU;
    uint16_t texV;
    uint8_t  normalIndex;     // index into a normal LUT (6 faces)
    uint8_t  lightSky;
    uint8_t  lightBlock;
    uint8_t  ao;              // ambient occlusion 0-3

    static VkVertexInputBindingDescription bindingDescription();
    static std::vector<VkVertexInputAttributeDescription> attributeDescriptions();
};

/// Key for chunk storage: (chunkX, chunkZ).
struct ChunkKey {
    int32_t x;
    int32_t z;
    bool operator==(const ChunkKey& o) const { return x == o.x && z == o.z; }
};

struct ChunkKeyHash {
    size_t operator()(const ChunkKey& k) const {
        return std::hash<int64_t>()(static_cast<int64_t>(k.x) << 32 | static_cast<uint32_t>(k.z));
    }
};

/// GPU-side chunk data: buffer offsets for vertex/index data + indirect draw command.
struct ChunkGPUData {
    VkBuffer     vertexBuffer = VK_NULL_HANDLE;
    VkBuffer     indexBuffer  = VK_NULL_HANDLE;
    VkDeviceSize vertexOffset = 0;
    VkDeviceSize indexOffset  = 0;
    uint32_t     indexCount   = 0;
    uint32_t     vertexCount  = 0;
};

/// Push constants for per-draw chunk data.
struct ChunkPushConstants {
    glm::ivec4 chunkOrigin;   // world-space origin (x * 16, 0, z * 16, 0)
};

class ChunkPipeline {
public:
    ChunkPipeline() = default;
    ~ChunkPipeline() = default;

    void init(VulkanContext& ctx, RenderPass& renderPass, ShaderManager& shaderMgr,
              VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);
    void destroy(VkDevice device);

    /// Upload chunk geometry to the GPU. Thread-safe.
    void submitChunk(VulkanContext& ctx, VulkanAllocator& allocator,
                     int32_t chunkX, int32_t chunkZ,
                     const void* vertexData, uint32_t vertexDataSize,
                     const void* indexData, uint32_t indexDataSize,
                     uint32_t indexCount);

    /// Remove a chunk from GPU memory.
    void removeChunk(VulkanAllocator& allocator, int32_t chunkX, int32_t chunkZ);

    /// Build indirect draw commands for all visible chunks.
    void buildDrawCommands(VkCommandBuffer cmd, VkDescriptorSet globalDesc,
                           const glm::mat4& viewProj);

    [[nodiscard]] VkPipeline       pipeline()       const { return pipeline_; }
    [[nodiscard]] VkPipelineLayout pipelineLayout() const { return pipelineLayout_; }

private:
    void createPipeline(VkDevice device, RenderPass& renderPass, ShaderManager& shaderMgr,
                        VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa);

    VkPipeline       pipeline_       = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;

    // Indirect draw buffer for all chunks.
    VkBuffer       indirectBuffer_       = VK_NULL_HANDLE;
    VkDeviceMemory indirectBufferMemory_ = VK_NULL_HANDLE;

    std::unordered_map<ChunkKey, ChunkGPUData, ChunkKeyHash> chunks_;
    std::mutex chunkMutex_;
};

} // namespace qyik
