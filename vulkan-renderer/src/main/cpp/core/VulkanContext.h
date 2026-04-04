#pragma once

#include <vulkan/vulkan.h>
#include <GLFW/glfw3.h>

#include <array>
#include <vector>
#include <string>
#include <optional>
#include <cstdint>

namespace qyik {

struct QueueFamilyIndices {
    std::optional<uint32_t> graphics;
    std::optional<uint32_t> present;
    std::optional<uint32_t> compute;
    std::optional<uint32_t> transfer;

    [[nodiscard]] bool isComplete() const {
        return graphics.has_value() && present.has_value();
    }
};

class VulkanContext {
public:
    VulkanContext() = default;
    ~VulkanContext();

    VulkanContext(const VulkanContext&) = delete;
    VulkanContext& operator=(const VulkanContext&) = delete;

    /// Initialise the Vulkan instance, pick a physical device, create the
    /// logical device and queues, and create a surface for the given window.
    void init(GLFWwindow* window);
    void destroy();

    // --- Accessors --------------------------------------------------------
    [[nodiscard]] VkInstance       instance()       const { return instance_; }
    [[nodiscard]] VkPhysicalDevice physicalDevice() const { return physicalDevice_; }
    [[nodiscard]] VkDevice         device()         const { return device_; }
    [[nodiscard]] VkSurfaceKHR     surface()        const { return surface_; }

    [[nodiscard]] VkQueue graphicsQueue() const { return graphicsQueue_; }
    [[nodiscard]] VkQueue presentQueue()  const { return presentQueue_; }
    [[nodiscard]] VkQueue computeQueue()  const { return computeQueue_; }
    [[nodiscard]] VkQueue transferQueue() const { return transferQueue_; }

    [[nodiscard]] const QueueFamilyIndices& queueFamilies() const { return queueFamilies_; }

    [[nodiscard]] VkPhysicalDeviceProperties      deviceProperties()      const { return deviceProperties_; }
    [[nodiscard]] VkPhysicalDeviceMemoryProperties memoryProperties()     const { return memoryProperties_; }
    [[nodiscard]] VkSampleCountFlagBits            maxUsableSampleCount() const;

private:
    void createInstance();
    void setupDebugMessenger();
    void createSurface(GLFWwindow* window);
    void pickPhysicalDevice();
    void createLogicalDevice();

    QueueFamilyIndices findQueueFamilies(VkPhysicalDevice device) const;
    bool isDeviceSuitable(VkPhysicalDevice device) const;
    bool checkDeviceExtensionSupport(VkPhysicalDevice device) const;
    std::vector<const char*> getRequiredExtensions() const;
    bool checkValidationLayerSupport() const;

    static VKAPI_ATTR VkBool32 VKAPI_CALL debugCallback(
        VkDebugUtilsMessageSeverityFlagBitsEXT severity,
        VkDebugUtilsMessageTypeFlagsEXT type,
        const VkDebugUtilsMessengerCallbackDataEXT* callbackData,
        void* userData);

    VkInstance               instance_       = VK_NULL_HANDLE;
    VkDebugUtilsMessengerEXT debugMessenger_ = VK_NULL_HANDLE;
    VkPhysicalDevice         physicalDevice_ = VK_NULL_HANDLE;
    VkDevice                 device_         = VK_NULL_HANDLE;
    VkSurfaceKHR             surface_        = VK_NULL_HANDLE;

    VkQueue graphicsQueue_ = VK_NULL_HANDLE;
    VkQueue presentQueue_  = VK_NULL_HANDLE;
    VkQueue computeQueue_  = VK_NULL_HANDLE;
    VkQueue transferQueue_ = VK_NULL_HANDLE;

    QueueFamilyIndices             queueFamilies_{};
    VkPhysicalDeviceProperties     deviceProperties_{};
    VkPhysicalDeviceMemoryProperties memoryProperties_{};

    bool validationEnabled_ = false;

    static constexpr std::array<const char*, 1> kValidationLayers = {
        "VK_LAYER_KHRONOS_validation"
    };

    static constexpr std::array<const char*, 1> kDeviceExtensions = {
        VK_KHR_SWAPCHAIN_EXTENSION_NAME
    };
};

} // namespace qyik
