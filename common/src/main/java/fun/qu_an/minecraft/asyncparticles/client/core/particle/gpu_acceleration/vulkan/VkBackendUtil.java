package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkBufferCreateInfo;

import java.nio.LongBuffer;

public final class VkBackendUtil {
	public static void checkResult(VulkanDevice vkBackend, int result, String message) {
		if (result != VK10.VK_SUCCESS) {
			VulkanUtils.crashIfFailure(vkBackend, result, message);
			throw new IllegalStateException(message + ": " + result);
		}
	}

	public static VulkanGpuBuffer createTargetBuffer(VulkanDevice vkBackend, int size) {
		long vkBuf;
		long alloc;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkBufferCreateInfo bufCI = VkBufferCreateInfo.calloc(stack).sType$Default()
				.size(size)
				.usage(VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT)
				.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			VmaAllocationCreateInfo allocCI = VmaAllocationCreateInfo.calloc(stack)
				.usage(Vma.VMA_MEMORY_USAGE_GPU_ONLY)
				.preferredFlags(VK10.VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
			LongBuffer bufPtr = stack.callocLong(1);
			PointerBuffer allocPtr = stack.callocPointer(1);
			checkResult(vkBackend, Vma.vmaCreateBuffer(vkBackend.vma(), bufCI, allocCI, bufPtr, allocPtr, null), "Create particle target buffer");
			vkBuf = bufPtr.get(0);
			alloc = allocPtr.get(0);
		}
		try {
			return new VulkanGpuBuffer(vkBuf, GpuBuffer.USAGE_VERTEX, size) {
				boolean closed;

				@Override
				public void destroy() {
					Vma.vmaDestroyBuffer(vkBackend.vma(), vkBuffer(), alloc);
				}

				@Override
				public boolean isClosed() {
					return this.closed;
				}

				@Override
				public void close() {
					if (!isClosed()) {
						this.closed = true;
						vkBackend.createCommandEncoder().queueForDestroy(this);
					}
				}

				@Override
				public GpuBufferSlice.MappedView map(long offset, long length, boolean read, boolean write) {
					throw new UnsupportedOperationException();
				}
			};
		} catch (Throwable e) {
			Vma.vmaDestroyBuffer(vkBackend.vma(), vkBuf, alloc);
			throw e;
		}
	}
}
