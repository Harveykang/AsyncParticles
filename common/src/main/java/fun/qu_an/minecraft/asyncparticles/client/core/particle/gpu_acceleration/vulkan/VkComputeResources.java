package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;

public class VkComputeResources {
	static final int DESCRIPTOR_SET_LAYOUT_SIZE = 3;

	private final VulkanDevice vkBackend;
	private final VkDevice device;
	private final IVkParticlePipeline<?> particlePipeline;
	private long descriptorSetLayout;
	private long pipelineLayout;
	private long pipeline;
	private long descriptorPool;

	public VkComputeResources(VulkanDevice vkBackend, IVkParticlePipeline<?> particlePipeline, LongBuffer sets) {
		if (!sets.isDirect() || sets.isReadOnly() || !sets.hasRemaining() || sets.order() != ByteOrder.nativeOrder()) {
			throw new IllegalArgumentException("Expected a non-empty writable direct buffer in native byte order");
		}
		this.vkBackend = vkBackend;
		this.device = vkBackend.vkDevice();
		this.particlePipeline = particlePipeline;
		try {
			descriptorSetLayout = createDescriptorSetLayout();
			pipelineLayout = createPipelineLayout();
			pipeline = createComputePipeline();
			descriptorPool = createDescriptorPool(sets.remaining());
			allocateDescriptorSets(sets);
		} catch (Throwable e) {
			destroy();
			throw e;
		}
	}

	public long pipeline() {
		return pipeline;
	}

	public long pipelineLayout() {
		return pipelineLayout;
	}

	public void rebuildPipeline() {
		VK10.vkDestroyPipeline(device, pipeline, null);
		pipeline = VK10.VK_NULL_HANDLE;
		pipeline = createComputePipeline();
	}

	public void destroy() {
		VK10.vkDestroyDescriptorPool(device, descriptorPool, null);
		VK10.vkDestroyPipeline(device, pipeline, null);
		VK10.vkDestroyPipelineLayout(device, pipelineLayout, null);
		VK10.vkDestroyDescriptorSetLayout(device, descriptorSetLayout, null);
		descriptorPool = pipeline = pipelineLayout = descriptorSetLayout = VK10.VK_NULL_HANDLE;
	}

	private long createDescriptorSetLayout() {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkDescriptorSetLayoutBinding.Buffer b = VkDescriptorSetLayoutBinding.calloc(DESCRIPTOR_SET_LAYOUT_SIZE, stack);
			for (int i = 0; i < DESCRIPTOR_SET_LAYOUT_SIZE; i++) {
				b.get(i).binding(i).descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(1).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);
			}

			VkDescriptorSetLayoutCreateInfo dci = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO).pBindings(b);
			LongBuffer pdsl = stack.mallocLong(1);
			VkBackendUtil.checkResult(vkBackend, VK10.vkCreateDescriptorSetLayout(device, dci, null, pdsl), "Create particle descriptor set layout");
			return pdsl.get(0);
		}
	}

	private long createPipelineLayout() {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkPushConstantRange.Buffer pcRange = VkPushConstantRange.calloc(1, stack);
			pcRange.get(0).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT).offset(0).size(particlePipeline.getVkPushConstantSize());

			VkPipelineLayoutCreateInfo plci = VkPipelineLayoutCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO)
				.pSetLayouts(stack.longs(descriptorSetLayout)).pPushConstantRanges(pcRange);
			LongBuffer ppl = stack.mallocLong(1);
			VkBackendUtil.checkResult(vkBackend, VK10.vkCreatePipelineLayout(device, plci, null, ppl), "Create particle pipeline layout");
			return ppl.get(0);
		}
	}

	private long createComputePipeline() {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			byte[] spirv = particlePipeline.getSpirv();
			ByteBuffer spirvBuf = stack.malloc(spirv.length);
			spirvBuf.put(spirv).flip();
			VkShaderModuleCreateInfo smci = VkShaderModuleCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO)
				.pCode(spirvBuf);
			LongBuffer psm = stack.mallocLong(1);
			VkBackendUtil.checkResult(vkBackend, VK10.vkCreateShaderModule(device, smci, null, psm), "Create particle shader module");
			long sm = psm.get(0);

			try {
				VkPipelineShaderStageCreateInfo sci = VkPipelineShaderStageCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO)
					.stage(VK10.VK_SHADER_STAGE_COMPUTE_BIT).module(sm).pName(stack.UTF8("main"));
				particlePipeline.configureVkShaderStage(sci, stack);
				VkComputePipelineCreateInfo.Buffer cpci = VkComputePipelineCreateInfo.calloc(1, stack).sType(VK10.VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO)
					.stage(sci).layout(pipelineLayout);
				LongBuffer pp = stack.mallocLong(1);
				VkBackendUtil.checkResult(vkBackend, VK10.vkCreateComputePipelines(device, 0L, cpci, null, pp), "Create particle compute pipeline");
				return pp.get(0);
			} finally {
				VK10.vkDestroyShaderModule(device, sm, null);
			}
		}
	}

	private long createDescriptorPool(int count) {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkDescriptorPoolSize.Buffer ps = VkDescriptorPoolSize.calloc(1, stack);
			ps.get(0).type(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(DESCRIPTOR_SET_LAYOUT_SIZE * count);
			VkDescriptorPoolCreateInfo dpci = VkDescriptorPoolCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO)
				.maxSets(count).pPoolSizes(ps);
			LongBuffer pdp = stack.mallocLong(1);
			VkBackendUtil.checkResult(vkBackend, VK10.vkCreateDescriptorPool(device, dpci, null, pdp), "Create particle descriptor pool");
			return pdp.get(0);
		}
	}

	private void allocateDescriptorSets(LongBuffer sets) {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			int count = sets.remaining();
			LongBuffer layouts = stack.mallocLong(count);
			for (int i = 0; i < count; i++) {
				layouts.put(i, descriptorSetLayout);
			}
			VkDescriptorSetAllocateInfo info = VkDescriptorSetAllocateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO)
				.descriptorPool(descriptorPool).pSetLayouts(layouts);
			VkBackendUtil.checkResult(vkBackend, VK10.vkAllocateDescriptorSets(device, info, sets), "Allocate particle descriptor sets");
		}
	}
}
