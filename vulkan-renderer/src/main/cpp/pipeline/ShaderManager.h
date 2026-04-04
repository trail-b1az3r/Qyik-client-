#pragma once

#include <vulkan/vulkan.h>

#include <string>
#include <unordered_map>
#include <vector>
#include <mutex>
#include <cstdint>

namespace qyik {

class ShaderManager {
public:
    ShaderManager() = default;
    ~ShaderManager() = default;

    /// Set the base directory for SPIR-V shader files.
    void setShaderDirectory(const std::string& dir) { shaderDir_ = dir; }

    /// Get a cached shader module or load it from disk.
    /// @param name  Filename relative to the shader directory (e.g. "chunk.vert.spv").
    VkShaderModule getOrLoad(VkDevice device, const std::string& name);

    /// Force-reload a shader (used for hot-reload in debug builds).
    VkShaderModule reload(VkDevice device, const std::string& name);

    /// Destroy all cached shader modules.
    void destroyAll(VkDevice device);

    /// Check if any shader files changed on disk and reload them.
    /// Only active in debug builds.
    void hotReloadCheck(VkDevice device);

private:
    struct ShaderEntry {
        VkShaderModule module = VK_NULL_HANDLE;
        uint64_t       hash   = 0;       // content hash for invalidation
        std::string    path;
    };

    VkShaderModule createModule(VkDevice device, const std::vector<char>& code);
    std::vector<char> readFile(const std::string& path);
    uint64_t hashBytes(const std::vector<char>& data);

    std::string shaderDir_ = "shaders/";
    std::unordered_map<std::string, ShaderEntry> cache_;
    std::mutex mutex_;
};

} // namespace qyik
