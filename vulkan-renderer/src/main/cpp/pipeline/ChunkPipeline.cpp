#include "pipeline/ChunkPipeline.h"
#include "core/VulkanContext.h"
#include "core/RenderPass.h"
#include "pipeline/ShaderManager.h"
#include "memory/VulkanAllocator.h"

#include <glm/gtc/matrix_transform.hpp>
#include <array>
#include <cstring>
#include <stdexcept>

namespace qyik {

// --- ChunkVertex binding/attribute descriptions ---

VkVertexInputBindingDescription ChunkVertex::bindingDescription() {
    VkVertexInputBindingDescription binding{};
    binding.binding   = 0;
    binding.stride    = sizeof(ChunkVertex);
    binding.inputRate = VK_VERTEX_INPUT_RATE_VERTEX;
    return binding;
}

std::vector<VkVertexInputAttributeDescription> ChunkVertex::attributeDescriptions() {
    std::vector<VkVertexInputAttributeDescription> attrs(4);

    // packedPosition
    attrs[0].binding  = 0;
    attrs[0].location = 0;
    attrs[0].format   = VK_FORMAT_R32_UINT;
    attrs[0].offset   = offsetof(ChunkVertex, packedPosition);

    // texU, texV (packed as R16G16)
    attrs[1].binding  = 0;
    attrs[1].location = 1;
    attrs[1].format   = VK_FORMAT_R16G16_UINT;
    attrs[1].offset   = offsetof(ChunkVertex, texU);

    // normalIndex + lightSky + lightBlock + ao packed as R8G8B8A8
    attrs[2].binding  = 0;
    attrs[2].location = 2;
    attrs[2].format   = VK_FORMAT_R8G8B8A8_UINT;
    attrs[2].offset   = offsetof(ChunkVertex, normalIndex);

    // (Reserved for future use / instancing data.)
    attrs[3].binding  = 0;
    attrs[3].location = 3;
    attrs[3].format   = VK_FORMAT_R8G8B8A8_UINT;
    attrs[3].offset   = offsetof(ChunkVertex, normalIndex);

    return attrs;
}

// --- Pipeline creation ---

void ChunkPipeline::init(VulkanContext& ctx, RenderPass& renderPass, ShaderManager& shaderMgr,
                          VkDescriptorSetLayout globalDescLayout, VkSampleCountFlagBits msaa) {
    createPipeline(ctx.device(), renderPass, shaderMgr, globalDescLayout, msaa);
}

void ChunkPipeline::destroy(VkDevice device) {
    if (pipeline_ != VK_NULL_HANDLE) {
        vkDestroyPipeline(device, pipeline_, nullptr);
        pipeline_ = VK_NULL_HANDLE;
    }
    if (pipelineLayout_ != VK_NULL_HANDLE) {
        vkDestroyPipelineLayout(device, pipelineLayout_, nullptr);
        pipelineLayout_ = VK_NULL_HANDLE;
    }
    if (indirectBuffer_ != VK_NULL_HANDLE) {
        vkDestroyBuffer(device, indirectBuffer_, nullptr);
        indirectBuffer_ = VK_NULL_HANDLE;
    }
    if (indirectBufferMemory_ != VK_NULL_HANDLE) {
        vkFreeMemory(device, indirectBufferMemory_, nullptr);
        indirectBufferMemory_ = VK_NULL_HANDLE;
    }
}

void ChunkPipeline::createPipeline(VkDevice device, RenderPass& renderPass,
                                    ShaderManager& shaderMgr,
                                    VkDescriptorSetLayout globalDescLayout,
                                    VkSampleCountFlagBits msaa) {
    // --- Shader stages ---
    VkShaderModule vertModule = shaderMgr.getOrLoad(device, "chunk.vert.spv");
    VkShaderModule fragModule = shaderMgr.getOrLoad(device, "chunk.frag.spv");

    VkPipelineShaderStageCreateInfo vertStage{};
    vertStage.sType  = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
    vertStage.stage  = VK_SHADER_STAGE_VERTEX_BIT;
    vertStage.module = vertModule;
    vertStage.pName  = "main";

    VkPipelineShaderStageCreateInfo fragStage{};
    fragStage.sType  = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
    fragStage.stage  = VK_SHADER_STAGE_FRAGMENT_BIT;
    fragStage.module = fragModule;
    fragStage.pName  = "main";

    std::array<VkPipelineShaderStageCreateInfo, 2> stages = {vertStage, fragStage};

    // --- Vertex input ---
    auto bindingDesc = ChunkVertex::bindingDescription();
    auto attrDescs   = ChunkVertex::attributeDescriptions();

    VkPipelineVertexInputStateCreateInfo vertexInput{};
    vertexInput.sType                           = VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO;
    vertexInput.vertexBindingDescriptionCount   = 1;
    vertexInput.pVertexBindingDescriptions      = &bindingDesc;
    vertexInput.vertexAttributeDescriptionCount = static_cast<uint32_t>(attrDescs.size());
    vertexInput.pVertexAttributeDescriptions    = attrDescs.data();

    // --- Input assembly ---
    VkPipelineInputAssemblyStateCreateInfo inputAssembly{};
    inputAssembly.sType    = VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO;
    inputAssembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;

    // --- Dynamic viewport/scissor ---
    std::array<VkDynamicState, 2> dynamicStates = {
        VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR
    };
    VkPipelineDynamicStateCreateInfo dynamicState{};
    dynamicState.sType             = VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO;
    dynamicState.dynamicStateCount = static_cast<uint32_t>(dynamicStates.size());
    dynamicState.pDynamicStates    = dynamicStates.data();

    VkPipelineViewportStateCreateInfo viewportState{};
    viewportState.sType         = VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO;
    viewportState.viewportCount = 1;
    viewportState.scissorCount  = 1;

    // --- Rasterisation ---
    VkPipelineRasterizationStateCreateInfo rasterizer{};
    rasterizer.sType       = VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO;
    rasterizer.polygonMode = VK_POLYGON_MODE_FILL;
    rasterizer.lineWidth   = 1.0f;
    rasterizer.cullMode    = VK_CULL_MODE_BACK_BIT;
    rasterizer.frontFace   = VK_FRONT_FACE_COUNTER_CLOCKWISE;

    // --- Multisampling ---
    VkPipelineMultisampleStateCreateInfo multisampling{};
    multisampling.sType                = VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO;
    multisampling.rasterizationSamples = msaa;
    multisampling.sampleShadingEnable  = VK_FALSE;

    // --- Depth/stencil ---
    VkPipelineDepthStencilStateCreateInfo depthStencil{};
    depthStencil.sType            = VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO;
    depthStencil.depthTestEnable  = VK_TRUE;
    depthStencil.depthWriteEnable = VK_TRUE;
    depthStencil.depthCompareOp   = VK_COMPARE_OP_LESS;

    // --- Color blend ---
    VkPipelineColorBlendAttachmentState colorBlendAttachment{};
    colorBlendAttachment.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT |
                                          VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
    colorBlendAttachment.blendEnable = VK_FALSE;

    VkPipelineColorBlendStateCreateInfo colorBlend{};
    colorBlend.sType           = VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO;
    colorBlend.attachmentCount = 1;
    colorBlend.pAttachments    = &colorBlendAttachment;

    // --- Push constants for chunk origin ---
    VkPushConstantRange pushRange{};
    pushRange.stageFlags = VK_SHADER_STAGE_VERTEX_BIT;
    pushRange.offset     = 0;
    pushRange.size       = sizeof(ChunkPushConstants);

    // --- Pipeline layout ---
    VkPipelineLayoutCreateInfo layoutInfo{};
    layoutInfo.sType                  = VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO;
    layoutInfo.setLayoutCount         = 1;
    layoutInfo.pSetLayouts            = &globalDescLayout;
    layoutInfo.pushConstantRangeCount = 1;
    layoutInfo.pPushConstantRanges    = &pushRange;

    VkResult result = vkCreatePipelineLayout(device, &layoutInfo, nullptr, &pipelineLayout_);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create chunk pipeline layout.");
    }

    // --- Graphics pipeline ---
    VkGraphicsPipelineCreateInfo pipelineInfo{};
    pipelineInfo.sType               = VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO;
    pipelineInfo.stageCount          = static_cast<uint32_t>(stages.size());
    pipelineInfo.pStages             = stages.data();
    pipelineInfo.pVertexInputState   = &vertexInput;
    pipelineInfo.pInputAssemblyState = &inputAssembly;
    pipelineInfo.pViewportState      = &viewportState;
    pipelineInfo.pRasterizationState = &rasterizer;
    pipelineInfo.pMultisampleState   = &multisampling;
    pipelineInfo.pDepthStencilState  = &depthStencil;
    pipelineInfo.pColorBlendState    = &colorBlend;
    pipelineInfo.pDynamicState       = &dynamicState;
    pipelineInfo.layout              = pipelineLayout_;
    pipelineInfo.renderPass          = renderPass.handle();
    pipelineInfo.subpass             = SUBPASS_TERRAIN;

    result = vkCreateGraphicsPipelines(device, VK_NULL_HANDLE, 1, &pipelineInfo, nullptr, &pipeline_);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create chunk graphics pipeline.");
    }
}

// --- Chunk data management ---

void ChunkPipeline::submitChunk(VulkanContext& ctx, VulkanAllocator& allocator,
                                 int32_t chunkX, int32_t chunkZ,
                                 const void* vertexData, uint32_t vertexDataSize,
                                 const void* indexData, uint32_t indexDataSize,
                                 uint32_t indexCount) {
    ChunkKey key{chunkX, chunkZ};

    // Allocate GPU buffers via the allocator.
    auto vertexBuffer = allocator.createBuffer(
        vertexDataSize,
        VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
        VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);

    auto indexBuffer = allocator.createBuffer(
        indexDataSize,
        VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
        VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);

    // Stage and upload.
    allocator.uploadToBuffer(ctx, vertexBuffer.buffer, vertexData, vertexDataSize);
    allocator.uploadToBuffer(ctx, indexBuffer.buffer, indexData, indexDataSize);

    ChunkGPUData gpuData{};
    gpuData.vertexBuffer = vertexBuffer.buffer;
    gpuData.indexBuffer  = indexBuffer.buffer;
    gpuData.indexCount   = indexCount;
    gpuData.vertexCount  = vertexDataSize / sizeof(ChunkVertex);

    std::lock_guard<std::mutex> lock(chunkMutex_);
    chunks_[key] = gpuData;
}

void ChunkPipeline::removeChunk(VulkanAllocator& allocator, int32_t chunkX, int32_t chunkZ) {
    ChunkKey key{chunkX, chunkZ};

    std::lock_guard<std::mutex> lock(chunkMutex_);
    auto it = chunks_.find(key);
    if (it != chunks_.end()) {
        allocator.destroyBuffer(it->second.vertexBuffer);
        allocator.destroyBuffer(it->second.indexBuffer);
        chunks_.erase(it);
    }
}

void ChunkPipeline::buildDrawCommands(VkCommandBuffer cmd, VkDescriptorSet globalDesc,
                                       const glm::mat4& /*viewProj*/) {
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline_);
    vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout_,
                            0, 1, &globalDesc, 0, nullptr);

    std::lock_guard<std::mutex> lock(chunkMutex_);

    for (auto& [key, data] : chunks_) {
        VkDeviceSize offset = 0;
        vkCmdBindVertexBuffers(cmd, 0, 1, &data.vertexBuffer, &offset);
        vkCmdBindIndexBuffer(cmd, data.indexBuffer, 0, VK_INDEX_TYPE_UINT32);

        ChunkPushConstants pc{};
        pc.chunkOrigin = glm::ivec4(key.x * 16, 0, key.z * 16, 0);
        vkCmdPushConstants(cmd, pipelineLayout_, VK_SHADER_STAGE_VERTEX_BIT,
                           0, sizeof(ChunkPushConstants), &pc);

        vkCmdDrawIndexed(cmd, data.indexCount, 1, 0, 0, 0);
    }
}

} // namespace qyik
