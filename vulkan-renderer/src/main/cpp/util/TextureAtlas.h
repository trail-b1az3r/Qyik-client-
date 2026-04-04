#pragma once

#include <vulkan/vulkan.h>
#include <string>
#include <vector>
#include <cstdint>

namespace qyik {

class VulkanContext;
class VulkanAllocator;
class CommandPool;

/// Manages block texture atlas as a texture array to avoid UV bleeding.
/// Each block face texture occupies one layer in the array.
class TextureAtlas {
public:
    TextureAtlas() = default;
    ~TextureAtlas() = default;

    /// Create the texture array and sampler.
    /// @param texSize  Width/height of each individual block texture (e.g. 16).
    /// @param layerCount  Number of texture layers (one per unique block face).
    /// @param anisotropy  Max anisotropic filtering level (0 to disable).
    void init(VulkanContext& ctx, VulkanAllocator& allocator, CommandPool& cmdPool,
              uint32_t texSize, uint32_t layerCount, float anisotropy);
    void destroy(VkDevice device, VulkanAllocator& allocator);

    /// Upload pixel data for a specific texture layer.
    /// @param layer  Index of the texture in the array.
    /// @param pixels  RGBA8 pixel data, texSize*texSize*4 bytes.
    void uploadLayer(VulkanContext& ctx, VulkanAllocator& allocator, CommandPool& cmdPool,
                     uint32_t layer, const void* pixels);

    /// Generate mipmaps for all layers on the GPU.
    void generateMipmaps(VulkanContext& ctx, CommandPool& cmdPool);

    [[nodiscard]] VkImageView   imageView() const { return imageView_; }
    [[nodiscard]] VkSampler     sampler()   const { return sampler_; }
    [[nodiscard]] uint32_t      mipLevels() const { return mipLevels_; }

    /// Create a descriptor set layout binding suitable for this atlas.
    static VkDescriptorSetLayoutBinding descriptorBinding(uint32_t binding);

private:
    void createImage(VulkanContext& ctx, VulkanAllocator& allocator);
    void createImageView(VkDevice device);
    void createSampler(VkDevice device, float anisotropy);
    void transitionImageLayout(VulkanContext& ctx, CommandPool& cmdPool,
                                VkImageLayout oldLayout, VkImageLayout newLayout);

    VkImage        image_     = VK_NULL_HANDLE;
    VkDeviceMemory memory_    = VK_NULL_HANDLE;
    VkImageView    imageView_ = VK_NULL_HANDLE;
    VkSampler      sampler_   = VK_NULL_HANDLE;

    uint32_t texSize_    = 16;
    uint32_t layerCount_ = 1;
    uint32_t mipLevels_  = 1;
    VkFormat format_     = VK_FORMAT_R8G8B8A8_SRGB;
};

} // namespace qyik
