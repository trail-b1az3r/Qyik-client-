#include "memory/BufferPool.h"
#include "memory/VulkanAllocator.h"

#include <algorithm>
#include <cstring>
#include <stdexcept>

namespace qyik {

// === RingBuffer =============================================================

void RingBuffer::init(VulkanAllocator& allocator, VkDeviceSize totalSize, uint32_t framesInFlight) {
    totalSize_      = totalSize;
    framesInFlight_ = framesInFlight;
    frameSize_      = totalSize / framesInFlight;

    auto ab = allocator.createBuffer(
        totalSize,
        VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT,
        VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);

    buffer_    = ab.buffer;
    mappedPtr_ = ab.mappedData;

    frameOffsets_.resize(framesInFlight, 0);
}

void RingBuffer::destroy(VulkanAllocator& allocator) {
    if (buffer_ != VK_NULL_HANDLE) {
        allocator.destroyBuffer(buffer_);
        buffer_    = VK_NULL_HANDLE;
        mappedPtr_ = nullptr;
    }
}

void RingBuffer::resetFrame(uint32_t frameIndex) {
    frameOffsets_[frameIndex] = 0;
}

VkDeviceSize RingBuffer::allocate(uint32_t frameIndex, const void* data, VkDeviceSize size,
                                   VkDeviceSize alignment) {
    VkDeviceSize baseOffset = static_cast<VkDeviceSize>(frameIndex) * frameSize_;
    VkDeviceSize& cursor    = frameOffsets_[frameIndex];

    // Align the cursor.
    VkDeviceSize aligned = (cursor + alignment - 1) & ~(alignment - 1);
    if (aligned + size > frameSize_) {
        throw std::runtime_error("[QyikVulkan] RingBuffer: frame region exhausted.");
    }

    VkDeviceSize writeOffset = baseOffset + aligned;
    auto* dst = static_cast<char*>(mappedPtr_) + writeOffset;
    std::memcpy(dst, data, static_cast<size_t>(size));

    cursor = aligned + size;
    return writeOffset;
}

// === ChunkBufferPool ========================================================

void ChunkBufferPool::init(VulkanAllocator& allocator, VkDeviceSize poolSize,
                            VkBufferUsageFlags usage) {
    poolSize_ = poolSize;

    auto ab = allocator.createBuffer(
        poolSize,
        usage | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
        VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);

    buffer_ = ab.buffer;

    // Initialise with one large free block.
    blocks_.push_back({0, poolSize, true});
}

void ChunkBufferPool::destroy(VulkanAllocator& allocator) {
    if (buffer_ != VK_NULL_HANDLE) {
        allocator.destroyBuffer(buffer_);
        buffer_ = VK_NULL_HANDLE;
    }
    blocks_.clear();
}

VkDeviceSize ChunkBufferPool::allocate(VkDeviceSize size, VkDeviceSize alignment) {
    std::lock_guard<std::mutex> lock(mutex_);

    for (auto& block : blocks_) {
        if (!block.free) continue;

        VkDeviceSize alignedOffset = (block.offset + alignment - 1) & ~(alignment - 1);
        VkDeviceSize padding       = alignedOffset - block.offset;
        VkDeviceSize needed        = padding + size;

        if (needed > block.size) continue;

        // Split: if there's leftover padding at the front, keep it as a free block.
        VkDeviceSize allocOffset = alignedOffset;

        if (padding > 0) {
            SubAllocation frontPad{block.offset, padding, true};
            block.offset = alignedOffset;
            block.size  -= padding;
            // Insert before this block.
            auto it = std::find_if(blocks_.begin(), blocks_.end(),
                                    [&](const SubAllocation& b) { return b.offset == block.offset; });
            blocks_.insert(it, frontPad);
            // Re-find block (iterators invalidated).
            for (auto& b : blocks_) {
                if (b.offset == alignedOffset && b.free) {
                    // Split tail if needed.
                    VkDeviceSize remaining = b.size - size;
                    b.size = size;
                    b.free = false;
                    if (remaining > 0) {
                        SubAllocation tail{b.offset + size, remaining, true};
                        auto pos = std::find_if(blocks_.begin(), blocks_.end(),
                                                 [&](const SubAllocation& x) { return x.offset == b.offset; });
                        blocks_.insert(pos + 1, tail);
                    }
                    return allocOffset;
                }
            }
        } else {
            VkDeviceSize remaining = block.size - size;
            block.size = size;
            block.free = false;
            if (remaining > 0) {
                SubAllocation tail{block.offset + size, remaining, true};
                auto pos = std::find_if(blocks_.begin(), blocks_.end(),
                                         [&](const SubAllocation& x) { return x.offset == block.offset; });
                blocks_.insert(pos + 1, tail);
            }
            return allocOffset;
        }
    }

    return UINT64_MAX; // Pool exhausted.
}

void ChunkBufferPool::free(VkDeviceSize offset) {
    std::lock_guard<std::mutex> lock(mutex_);

    for (auto& block : blocks_) {
        if (block.offset == offset && !block.free) {
            block.free = true;
            coalesce();
            return;
        }
    }
}

float ChunkBufferPool::fragmentationRatio() const {
    if (blocks_.empty()) return 0.0f;

    VkDeviceSize totalFree    = 0;
    VkDeviceSize largestFree  = 0;

    for (auto& b : blocks_) {
        if (b.free) {
            totalFree += b.size;
            if (b.size > largestFree) largestFree = b.size;
        }
    }

    if (totalFree == 0) return 0.0f;
    return 1.0f - static_cast<float>(largestFree) / static_cast<float>(totalFree);
}

void ChunkBufferPool::coalesce() {
    // Merge adjacent free blocks.
    for (size_t i = 0; i + 1 < blocks_.size(); ) {
        if (blocks_[i].free && blocks_[i + 1].free) {
            blocks_[i].size += blocks_[i + 1].size;
            blocks_.erase(blocks_.begin() + static_cast<ptrdiff_t>(i + 1));
        } else {
            ++i;
        }
    }
}

} // namespace qyik
