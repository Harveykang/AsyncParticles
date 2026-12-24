package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ShaderCompiler;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkSpecializationInfo;
import org.lwjgl.vulkan.VkSpecializationMapEntry;

import java.nio.ByteBuffer;

public interface IVkParticlePipeline<C> extends IParticlePipeline<C> {
	int VK_SPEC_ID_PORTAL_CLIPPING = 0;

	int VK_CAMERA_POS_OFFSET = (1 + 3 + 3) * Float.BYTES;
	int VK_GROUP_OFFSET = VK_CAMERA_POS_OFFSET + 3 * Float.BYTES;
	int VK_BASE_PUSH_CONSTANT_BYTES = VK_GROUP_OFFSET + Integer.BYTES;
	int VK_CLIP_PLANE_BYTES = 4 * Float.BYTES;

	default byte[] getSpirv() {
		return ShaderCompiler.compileSpirv("/assets/asyncparticles/particle_gpu_acceleration/vk_particle_compute.comp");
	}

	default void configureVkShaderStage(VkPipelineShaderStageCreateInfo stage, MemoryStack stack) {
		if (!ImmPtlEarlyCompat.AVAILABLE) {
			return;
		}

		VkSpecializationMapEntry.Buffer entry = VkSpecializationMapEntry.calloc(1, stack)
			.constantID(VK_SPEC_ID_PORTAL_CLIPPING).size(Integer.BYTES);
		stage.pSpecializationInfo(VkSpecializationInfo.calloc(stack).pMapEntries(entry)
			.pData(stack.malloc(Integer.BYTES).putInt(0, VK10.VK_TRUE)));
	}

	default int getVkPushConstantSize() {
		return VK_BASE_PUSH_CONSTANT_BYTES + (ImmPtlEarlyCompat.AVAILABLE ? VK_CLIP_PLANE_BYTES : 0);
	}

	static void putVkBatch(ByteBuffer constants, Vec3 origin, Vec3 camera, int groupOffset) {
		constants.putFloat(VK_CAMERA_POS_OFFSET, (float) (origin.x - camera.x));
		constants.putFloat(VK_CAMERA_POS_OFFSET + Float.BYTES, (float) (origin.y - camera.y));
		constants.putFloat(VK_CAMERA_POS_OFFSET + 2 * Float.BYTES, (float) (origin.z - camera.z));
		constants.putInt(VK_GROUP_OFFSET, groupOffset);
	}

	default void prepareVkShader(C context, ByteBuffer constants, Camera camera) {
	}
}
