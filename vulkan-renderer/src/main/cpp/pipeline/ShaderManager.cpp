#include "pipeline/ShaderManager.h"

#include <fstream>
#include <iostream>
#include <stdexcept>
#include <functional>

namespace qyik {

VkShaderModule ShaderManager::getOrLoad(VkDevice device, const std::string& name) {
    std::lock_guard<std::mutex> lock(mutex_);

    auto it = cache_.find(name);
    if (it != cache_.end() && it->second.module != VK_NULL_HANDLE) {
        return it->second.module;
    }

    std::string fullPath = shaderDir_ + name;
    auto code = readFile(fullPath);
    if (code.empty()) {
        throw std::runtime_error("[QyikVulkan] Shader file not found or empty: " + fullPath);
    }

    VkShaderModule module = createModule(device, code);

    ShaderEntry entry;
    entry.module = module;
    entry.hash   = hashBytes(code);
    entry.path   = fullPath;
    cache_[name] = entry;

    return module;
}

VkShaderModule ShaderManager::reload(VkDevice device, const std::string& name) {
    std::lock_guard<std::mutex> lock(mutex_);

    auto it = cache_.find(name);
    std::string fullPath = (it != cache_.end()) ? it->second.path : (shaderDir_ + name);

    auto code = readFile(fullPath);
    if (code.empty()) {
        std::cerr << "[QyikVulkan] Cannot reload shader: " << fullPath << "\n";
        return (it != cache_.end()) ? it->second.module : VK_NULL_HANDLE;
    }

    uint64_t newHash = hashBytes(code);

    // If the module exists and hash matches, skip reload.
    if (it != cache_.end() && it->second.hash == newHash && it->second.module != VK_NULL_HANDLE) {
        return it->second.module;
    }

    // Destroy old module.
    if (it != cache_.end() && it->second.module != VK_NULL_HANDLE) {
        vkDestroyShaderModule(device, it->second.module, nullptr);
    }

    VkShaderModule module = createModule(device, code);

    ShaderEntry entry;
    entry.module = module;
    entry.hash   = newHash;
    entry.path   = fullPath;
    cache_[name] = entry;

    std::cout << "[QyikVulkan] Hot-reloaded shader: " << name << "\n";
    return module;
}

void ShaderManager::destroyAll(VkDevice device) {
    std::lock_guard<std::mutex> lock(mutex_);
    for (auto& [name, entry] : cache_) {
        if (entry.module != VK_NULL_HANDLE) {
            vkDestroyShaderModule(device, entry.module, nullptr);
            entry.module = VK_NULL_HANDLE;
        }
    }
    cache_.clear();
}

void ShaderManager::hotReloadCheck(VkDevice device) {
#ifdef QYIK_VULKAN_VALIDATION
    // In debug mode, re-read every cached shader and compare hashes.
    // A production build would use a file watcher instead.
    std::vector<std::string> names;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        for (auto& [name, entry] : cache_) {
            names.push_back(name);
        }
    }

    for (auto& name : names) {
        std::string path;
        uint64_t oldHash = 0;
        {
            std::lock_guard<std::mutex> lock(mutex_);
            auto it = cache_.find(name);
            if (it == cache_.end()) continue;
            path    = it->second.path;
            oldHash = it->second.hash;
        }

        auto code = readFile(path);
        if (code.empty()) continue;

        uint64_t newHash = hashBytes(code);
        if (newHash != oldHash) {
            reload(device, name);
        }
    }
#else
    (void)device;
#endif
}

// --- Private helpers --------------------------------------------------------

VkShaderModule ShaderManager::createModule(VkDevice device, const std::vector<char>& code) {
    VkShaderModuleCreateInfo createInfo{};
    createInfo.sType    = VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO;
    createInfo.codeSize = code.size();
    createInfo.pCode    = reinterpret_cast<const uint32_t*>(code.data());

    VkShaderModule module;
    VkResult result = vkCreateShaderModule(device, &createInfo, nullptr, &module);
    if (result != VK_SUCCESS) {
        throw std::runtime_error("[QyikVulkan] Failed to create shader module.");
    }
    return module;
}

std::vector<char> ShaderManager::readFile(const std::string& path) {
    std::ifstream file(path, std::ios::ate | std::ios::binary);
    if (!file.is_open()) {
        return {};
    }

    auto fileSize = static_cast<size_t>(file.tellg());
    std::vector<char> buffer(fileSize);
    file.seekg(0);
    file.read(buffer.data(), static_cast<std::streamsize>(fileSize));
    return buffer;
}

uint64_t ShaderManager::hashBytes(const std::vector<char>& data) {
    // FNV-1a 64-bit hash.
    uint64_t hash = 14695981039346656037ULL;
    for (char byte : data) {
        hash ^= static_cast<uint64_t>(static_cast<uint8_t>(byte));
        hash *= 1099511628211ULL;
    }
    return hash;
}

} // namespace qyik
