package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.blaze3d.buffers.GpuBuffer;
import fun.qu_an.minecraft.asyncparticles.client.compat.vulkanmod.RendererAddon;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.vulkanmod.AccessorVkGlFramebuffer;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.render.engine.VkGpuBuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

public final class VkBackendUtil {
	public static void checkResult(int result, String message) {
		Vulkan.checkResult(result, message);
	}

	public static boolean awaitSubmitCompletion(Renderer renderer, long index, long timeout) {
		RendererAddon addon = (RendererAddon) renderer;
		long diff = addon.asyncparticles$getActualFrame() - index;
		if (diff == 0) {
			return false;
		}
		int frames = Renderer.getFramesNum();
		// beginFrame() waits for the slot it is about to reuse.
		if (diff > frames || ((diff == frames) && Renderer.isRecording())) {
			return true;
		}
		long fence = addon.asyncparticles$getInFlightFence(index);
		int result = VK10.vkWaitForFences(DeviceManager.vkDevice, fence, true, timeout);
		if (result == VK10.VK_TIMEOUT) {
			return false;
		}
		checkResult(result, "Wait for particle frame");
		return true;
	}

	public static VkGpuBuffer createTargetBuffer(int size) {
		Buffer buffer = new Buffer("ParticleTargetBuffer", GpuBuffer.USAGE_VERTEX, MemoryTypes.GPU_MEM);
		MemoryManager memoryManager = MemoryManager.getInstance();
		memoryManager.createBuffer(buffer, size,
			VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
			VK10.VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
		try {
			return VkGpuBuffer.from(buffer);
		} catch (Throwable e) {
			memoryManager.addToFreeable(buffer);
			throw e;
		}
	}

	public static VkGlFramebuffer endRenderPass(RenderPass renderPass) {
		Renderer renderer = Renderer.getInstance();
		VkGlFramebuffer framebuffer = VkGlFramebuffer.getBoundFramebuffer();
		if (framebuffer != null && (renderPass == null || framebuffer.getFramebuffer() != renderer.getBoundFramebuffer())) {
			framebuffer = null;
		}
		renderer.endRenderPass();
		return framebuffer;
	}

	public static void restoreRenderPass(VkCommandBuffer cb, VkGlFramebuffer framebuffer, RenderPass renderPass) {
		Renderer renderer = Renderer.getInstance();
		// Off-screen passes use LOAD/STORE. Resume without beginRendering(), which
		// flips the viewport and resets scissor/culling after ImmPtl has configured them.
		if (framebuffer != null) {
			Framebuffer boundFramebuffer = framebuffer.getFramebuffer();
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				boundFramebuffer.beginRenderPass(cb, renderPass, stack);
			}
			renderer.setBoundFramebuffer(boundFramebuffer);
			renderer.setBoundRenderPass(renderPass);
			AccessorVkGlFramebuffer.setBoundFramebuffer(framebuffer);
		} else {
			renderer.getMainPass().rebindMainTarget();
		}
	}
}
