package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

public class VkMappedBuffer {
	private final VulkanDevice vkBackend;
	private final VkDevice device;
	private final long memory;
	private final long handle;
	private final ByteBuffer mapped;

	public VkMappedBuffer(VulkanDevice vkBackend, int size) {
		this.vkBackend = vkBackend;
		device = vkBackend.vkDevice();
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
				.size(size).usage(VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT).sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
			LongBuffer result = stack.mallocLong(1);
			VkBackendUtil.checkResult(vkBackend, VK10.vkCreateBuffer(device, info, null, result), "Create particle buffer");
			handle = result.get(0);

			long allocated = VK10.VK_NULL_HANDLE;
			try {
				VkMemoryRequirements req = VkMemoryRequirements.malloc(stack);
				VK10.vkGetBufferMemoryRequirements(device, handle, req);
				int flags = VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
				VkMemoryAllocateInfo alloc = VkMemoryAllocateInfo.calloc(stack).sType$Default()
					.allocationSize(req.size()).memoryTypeIndex(findMemType(req.memoryTypeBits(), flags));
				VkBackendUtil.checkResult(vkBackend, VK10.vkAllocateMemory(device, alloc, null, result), "Allocate particle memory");
				memory = allocated = result.get(0);
				VkBackendUtil.checkResult(vkBackend, VK10.vkBindBufferMemory(device, handle, memory, 0), "Bind particle memory");
				PointerBuffer pointer = stack.mallocPointer(1);
				VkBackendUtil.checkResult(vkBackend, VK10.vkMapMemory(device, memory, 0, size, 0, pointer), "Map particle memory");
				mapped = pointer.getByteBuffer(0, size);
			} catch (Throwable e) {
				VK10.vkDestroyBuffer(device, handle, null);
				VK10.vkFreeMemory(device, allocated, null);
				throw e;
			}
		}
	}

	public long handle() {
		return handle;
	}

	public ByteBuffer mapped() {
		return mapped;
	}

	private int findMemType(int typeFilter, int props) {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkPhysicalDeviceMemoryProperties mp = VkPhysicalDeviceMemoryProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(device.getPhysicalDevice(), mp);
			int count = mp.memoryTypeCount();
			for (int i = 0; i < count; i++) {
				if ((typeFilter & (1 << i)) != 0 && (mp.memoryTypes(i).propertyFlags() & props) == props) {
					return i;
				}
			}
		}
		throw new RuntimeException("No suitable Vulkan memory type");
	}

	void release(long lastSubmitIndex) {
		if (lastSubmitIndex == -1L) {
			destroy();
		} else {
			vkBackend.createCommandEncoder().queueForDestroy(this::destroy);
		}
	}

	public void destroy() {
		VK10.vkDestroyBuffer(device, handle, null);
		VK10.vkFreeMemory(device, memory, null);
	}
}
