package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.vulkanmod.RendererAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.*;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.vulkanmod.AccessorBuffer;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.vulkanmod.AccessorVkGlFramebuffer;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.Drawer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.memory.buffer.index.AutoIndexBuffer;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.queue.GraphicsQueue;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class VkCompParticleRenderer<C> implements IParticleRenderer {
	public static final int WORKGROUP_SIZE = 64;
	private static final int GROUP_RECORD_INTS = 3;
	private static final int DESCRIPTOR_SET_LAYOUT_SIZE = 3;
	private static final int SOURCE_SLOT_COUNT = 3;
	private static final int SOURCE_USAGE = VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
		| VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;
	private static final int PARTICLE_VERTEX_SIZE = DefaultVertexFormat.PARTICLE.getVertexSize();

	// VK backend
	private final VkDevice device;
	private final IVkParticlePipeline<C> particlePipeline;
	private final ParticleVertexFormat inputFormat;
	private final C pipelineState;

	// source buffers (pooled, persistently mapped)
	@SuppressWarnings("unchecked")
	private final SourceSlot[] sourceSlots = (SourceSlot[]) new VkCompParticleRenderer<?>.SourceSlot[SOURCE_SLOT_COUNT];
	private ByteBuffer mappedBuffer;
	private int processingSrcIdx;
	private int renderSrcIdx = -1;
	private long sourceGenerationCounter;

	// particle state
	private int capacity;
	private final List<TextureSheetParticle> pendingAppends = new ReferenceArrayList<>();

	// compute pipeline
	private SubmitSlot[] submitSlots;
	private int renderSubmitIdx = -1;
	private long pipelineLayout;
	private long pipeline;
	private long descriptorSetLayout;
	private long descriptorPool;

	// multi-draw / compute result
	private IComputeReuseCondition reuseCondition;

	@SuppressWarnings("unchecked")
	public VkCompParticleRenderer(int capacity, IVkParticlePipeline<C> particlePipeline) {
		this.particlePipeline = particlePipeline;
		this.inputFormat = particlePipeline.getInputFormat();
		this.pipelineState = particlePipeline.createVkState();
		this.capacity = capacity;
		device = DeviceManager.vkDevice;
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			sourceSlots[i] = new SourceSlot();
		}
		submitSlots = (SubmitSlot[]) new VkCompParticleRenderer<?>.SubmitSlot[Renderer.getFramesNum()];
		for (int i = 0; i < submitSlots.length; i++) {
			submitSlots[i] = new SubmitSlot();
		}

		int raw = 2 * Math.max(capacity, AsyncParticlesConfig.MIN_PARTICLE_LIMIT) * inputFormat.getVertexSize();
		try {
			createSourceBuffers(raw);
			int proceed = 4 * capacity * PARTICLE_VERTEX_SIZE;
			createTargetBuffers(submitSlots, proceed);
			createIndirectionBuffers(submitSlots, capacity * 4);
			createComputePipeline();
			createCommandResources(submitSlots);
		} catch (Throwable e) {
			close();
			throw e;
		}
	}

	/* buffer creation */

	private void createSourceBuffers(int size) {
		for (SourceSlot sourceSlot : sourceSlots) {
			sourceSlot.buffer = new MappedBuffer(size, SOURCE_USAGE);
		}
	}

	@SuppressWarnings("unchecked")
	private void createSubmitSlots(int size, int capacity) {
		SubmitSlot[] next = (SubmitSlot[]) new VkCompParticleRenderer<?>.SubmitSlot[Renderer.getFramesNum()];
		for (int i = 0; i < next.length; i++) {
			next[i] = new SubmitSlot();
		}
		try {
			createTargetBuffers(next, size);
			createIndirectionBuffers(next, capacity * 4);
			createCommandResources(next);
		} catch (Throwable e) {
			for (SubmitSlot slot : next) {
				slot.destroy();
			}
			throw e;
		}
		for (SubmitSlot slot : submitSlots) {
			slot.destroy();
		}
		submitSlots = next;
	}

	private void createTargetBuffers(SubmitSlot[] submitSlots, int size) {
		for (SubmitSlot submitSlot : submitSlots) {
			submitSlot.createTargetBuffer(size);
		}
	}

	private void createIndirectionBuffers(SubmitSlot[] submitSlots, int size) {
		for (SubmitSlot slot : submitSlots) {
			slot.createIndirectionBuffer(size);
		}
	}

	private int findMemType(int typeFilter, int props) {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkPhysicalDeviceMemoryProperties mp = VkPhysicalDeviceMemoryProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceMemoryProperties(device.getPhysicalDevice(), mp);
			for (int i = 0; i < mp.memoryTypeCount(); i++) {
				if ((typeFilter & (1 << i)) != 0 && (mp.memoryTypes(i).propertyFlags() & props) == props) {
					return i;
				}
			}
		}
		throw new RuntimeException("No suitable Vulkan memory type");
	}

	/* pipeline */

	private void createComputePipeline() {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkDescriptorSetLayoutBinding.Buffer b = VkDescriptorSetLayoutBinding.calloc(DESCRIPTOR_SET_LAYOUT_SIZE, stack);
			for (int i = 0; i < DESCRIPTOR_SET_LAYOUT_SIZE; i++) {
				b.get(i).binding(i).descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(1).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT);
			}

			VkDescriptorSetLayoutCreateInfo dci = VkDescriptorSetLayoutCreateInfo.calloc(stack)
				.sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO)
				.pBindings(b);
			LongBuffer pdsl = stack.mallocLong(1);
			Vulkan.checkResult(VK10.vkCreateDescriptorSetLayout(device, dci, null, pdsl), "Create particle descriptor set layout");
			descriptorSetLayout = pdsl.get(0);

			VkPushConstantRange.Buffer pcRange = VkPushConstantRange.calloc(1, stack);
			pcRange.get(0).stageFlags(VK10.VK_SHADER_STAGE_COMPUTE_BIT).offset(0).size(particlePipeline.getVkPushConstantSize());

			VkPipelineLayoutCreateInfo plci = VkPipelineLayoutCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO)
				.pSetLayouts(stack.longs(descriptorSetLayout)).pPushConstantRanges(pcRange);
			LongBuffer ppl = stack.mallocLong(1);
			Vulkan.checkResult(VK10.vkCreatePipelineLayout(device, plci, null, ppl), "Create particle pipeline layout");
			pipelineLayout = ppl.get(0);

			byte[] spirv = particlePipeline.getSpirv();
			ByteBuffer spirvBuf = stack.malloc(spirv.length);
			spirvBuf.put(spirv).flip();
			VkShaderModuleCreateInfo smci = VkShaderModuleCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO)
				.pCode(spirvBuf);
			LongBuffer psm = stack.mallocLong(1);
			Vulkan.checkResult(VK10.vkCreateShaderModule(device, smci, null, psm), "Create particle shader module");
			long sm = psm.get(0);

			VkPipelineShaderStageCreateInfo sci = VkPipelineShaderStageCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO)
				.stage(VK10.VK_SHADER_STAGE_COMPUTE_BIT).module(sm).pName(stack.UTF8("main"));
			particlePipeline.configureVkShaderStage(sci, stack);
			VkComputePipelineCreateInfo.Buffer cpci = VkComputePipelineCreateInfo.calloc(1, stack).sType(VK10.VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO)
				.stage(sci).layout(pipelineLayout);
			LongBuffer pp = stack.mallocLong(1);
			int result = VK10.vkCreateComputePipelines(device, 0L, cpci, null, pp);
			VK10.vkDestroyShaderModule(device, sm, null);
			Vulkan.checkResult(result, "Create particle compute pipeline");
			pipeline = pp.get(0);
		}
	}

	/* command resources */

	private void createCommandResources(SubmitSlot[] submitSlots) {
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			VkDescriptorPoolSize.Buffer ps = VkDescriptorPoolSize.calloc(1, stack);
			ps.get(0).type(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(DESCRIPTOR_SET_LAYOUT_SIZE * submitSlots.length);
			VkDescriptorPoolCreateInfo dpci = VkDescriptorPoolCreateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO)
				.maxSets(submitSlots.length).pPoolSizes(ps);
			LongBuffer pdp = stack.mallocLong(1);

			LongBuffer layouts = stack.mallocLong(submitSlots.length);
			for (int i = 0; i < submitSlots.length; i++) {
				layouts.put(i, descriptorSetLayout);
			}
			VkDescriptorSetAllocateInfo ai2 = VkDescriptorSetAllocateInfo.calloc(stack).sType(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO)
				.pSetLayouts(layouts);
			LongBuffer pds2 = stack.mallocLong(submitSlots.length);
			Vulkan.checkResult(VK10.vkCreateDescriptorPool(device, dpci, null, pdp), "Create particle descriptor pool");
			long nextPool = pdp.get(0);
			int result = VK10.vkAllocateDescriptorSets(device, ai2.descriptorPool(nextPool), pds2);
			if (result != VK10.VK_SUCCESS) {
				VK10.vkDestroyDescriptorPool(device, nextPool, null);
				Vulkan.checkResult(result, "Allocate particle descriptor sets");
			}
			for (int i = 0; i < submitSlots.length; i++) {
				submitSlots[i].descriptorSet = pds2.get(i);
			}
			if (descriptorPool != VK10.VK_NULL_HANDLE) {
				long oldPool = descriptorPool;
				MemoryManager.getInstance().addFrameOp(() -> VK10.vkDestroyDescriptorPool(device, oldPool, null));
			}
			descriptorPool = nextPool;
		}
	}

	private void destroyDescriptorResources() {
		VK10.vkDestroyDescriptorPool(device, descriptorPool, null);
		descriptorPool = VK10.VK_NULL_HANDLE;
	}

	@Override
	public void beginFrame(float deltaPartialTick) {
		reuseCondition = null;
	}

	@Override
	public boolean isMapped() {
		return mappedBuffer != null;
	}

	@Override
	public boolean isShouldSkip() {
		return renderSrcIdx == -1;
	}

	@Override
	public void prepareBuffer() {
		MappedBuffer buffer = sourceSlots[processingSrcIdx].buffer;
		Vulkan.checkResult(buffer.awaitCopy(), "Prepare particle buffer");
		mappedBuffer = buffer.mapped.position(0).limit(2 * capacity * inputFormat.getVertexSize());
	}

	@Override
	public int flushBufferAndSwap(Vec3 prevGpuCamPos) {
		int pi = processingSrcIdx;
		SourceSlot source = sourceSlots[pi];
		int tc = isMapped() ? source.tickCount : 0;
		int ac = Math.min(capacity, pendingAppends.size());
		if (ac > 0) {
			if (!isMapped()) {
				source.layerBatches.clear();
				source.tickCount = 0;
				source.prepared = false;
				source.camPosition = prevGpuCamPos;
				prepareBuffer();
			}
			extractAppendParticles(source.camPosition, pendingAppends, source.layerBatches);
		}

		// Reset for next frame
		if (tc + ac == 0) {
			renderSrcIdx = -1;
		} else {
			renderSrcIdx = pi;
			processingSrcIdx = acquireSourceSlot(pi);
		}
		mappedBuffer = null;
		return Math.max(tc, ac);
	}

	private void extractAppendParticles(Vec3 camPos, List<TextureSheetParticle> pending, List<LayerBatch> batches) {
		int end = pending.size();
		int appendCount = Math.min(capacity, end);
		int vertexSize = inputFormat.getVertexSize();
		int offset = capacity * vertexSize;
		long bufferAddress = MemoryUtil.memAddress(mappedBuffer) + offset;

		Map<IParticleBatchKey, List<TextureSheetParticle>> layerMap = new Object2ReferenceOpenHashMap<>();
		for (int i = end - appendCount; i < end; i++) {
			TextureSheetParticle p = pending.get(i);
			layerMap.computeIfAbsent(particlePipeline.batchKey(p), a -> new ReferenceArrayList<>()).add(p);
		}

		int baseCount = 0;
		int baseWrite = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, List<TextureSheetParticle>> entry : layerMap.entrySet()) {
				IParticleBatchKey key = entry.getKey();
				List<TextureSheetParticle> list = entry.getValue();
				LayerBatch batch = null;
				for (LayerBatch b : batches) {
					if (b.key.equals(key)) {
						batch = b;
						break;
					}
				}
				int layerAppend = list.size();
				if (batch == null) {
					batch = particlePipeline.createBatch(key, camPos);
					batches.add(batch);
				}
				batch.appendOffset = baseCount;
				batch.appendCount = layerAppend;
				particlePipeline.extractBatch(pipelineState, list, batch, address, bufferAddress + baseWrite, camPos, true);
				baseWrite += layerAppend * vertexSize;
				baseCount += layerAppend;
			}
		}
	}

	private int acquireSourceSlot(int idx) {
		int newIdx = (idx + 1) % SOURCE_SLOT_COUNT;
		sourceSlots[newIdx].waitReady();
		return newIdx;
	}

	private int acquireSubmitSlot(int idx) {
		return (idx + 1) % submitSlots.length;
	}

	@Override
	public <T extends Collection<TextureSheetParticle>> void tick(Vec3 camPos, Map<ParticleRenderType, T> particles) {
		if (!isMapped()) {
			throw new IllegalStateException("Mapped buffer is null!");
		}
		int pi = processingSrcIdx;
		SourceSlot source = sourceSlots[pi];
		source.prepared = false;
		source.camPosition = camPos;

		final long bufferAddress = MemoryUtil.memAddress(mappedBuffer);
		final int vertexSize = inputFormat.getVertexSize();

		List<LayerBatch> batches = source.layerBatches;
		batches.clear();

		int position = 0;
		int baseCount = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			final long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, Collection<TextureSheetParticle>> entry : particlePipeline.groupParticles(particles).entrySet()) {
				Collection<TextureSheetParticle> collection = entry.getValue();
				int size = collection.size();
				if (size == 0) {
					continue;
				}
				if (baseCount + size > capacity) {
					throw new IllegalStateException("Particle limit exceeded! particle limit: " + capacity
						+ ", baseCount: " + baseCount
						+ ", collection size: " + size);
				}

				LayerBatch batch = particlePipeline.createBatch(entry.getKey(), camPos);
				int tickCount = particlePipeline.extractBatch(pipelineState, collection, batch, address, bufferAddress + position, camPos, false);
				position += tickCount * vertexSize;

				if (tickCount > 0) {
					batch.tickOffset = baseCount;
					batch.tickCount = tickCount;
					batches.add(batch);
				}
				baseCount += tickCount;
			}
		}
		source.tickCount = baseCount;

		// Clear to prepare pending list
		pendingAppends.clear();
	}

	@Override
	public void append(Vec3 cam, TextureSheetParticle particle) {
		if (particle.isAlive() && IParticleRenderer.shouldRenderParticle(((GpuParticleAddon) particle), cam)) {
			pendingAppends.add(particle);
		}
	}

	@Override
	public void compute(Camera camera, float partialTicks) {
		if (reuseCondition != null && reuseCondition.matches(camera, partialTicks)) {
			return;
		}
		if (!Renderer.isRecording()) {
			reuseCondition = null;
			return;
		}
		if (isShouldSkip()) {
			throw new IllegalStateException("Should skip rendering during this tick!");
		}
//		assert renderSrcIdx >= 0;
		ThreadUtil.assertOnMainThread();
		SourceSlot source = sourceSlots[renderSrcIdx];
		if (!source.prepared) {
			source.buildLayout();
		}
		if (source.workgroupCount == 0) {
			reuseCondition = null;
			return;
		}
		IComputeReuseCondition condition = particlePipeline.prepareView(pipelineState, source.layerBatches, camera, partialTicks);
		if (condition == null) {
			reuseCondition = null;
			return;
		}
		SubmitSlot submit = submitSlots[renderSubmitIdx = acquireSubmitSlot(renderSubmitIdx)];
		if (!submit.isPreparedFor(source)) {
			submit.waitReady();
			submit.prepare(source);
		}
		dispatch(source, submit, camera, partialTicks);
		reuseCondition = condition;
	}

	private void dispatch(SourceSlot source, SubmitSlot submit, Camera camera, float partialTicks) {
		Renderer renderer = Renderer.getInstance();
		VkCommandBuffer cb = Renderer.getCommandBuffer();
		long frame = ((RendererAddon) renderer).asyncparticles$getActualFrame();
		Framebuffer boundFramebuffer = renderer.getBoundFramebuffer();
		RenderPass boundRenderPass = renderer.getBoundRenderPass();
		VkGlFramebuffer framebuffer = VkGlFramebuffer.getBoundFramebuffer();
		if (framebuffer != null && (framebuffer.getFramebuffer() != boundFramebuffer || boundRenderPass == null)) {
			framebuffer = null;
		}

		// vkCmdDispatch and vkCmdPipelineBarrier cannot be called inside an active render pass.
		// VulkanMod keeps the render pass active for the entire frame, so we must end it
		// before issuing compute commands and restore it afterward.
		renderer.endRenderPass();

		try (MemoryStack stack = MemStackUtil.stackPush()) {
			// LOAD reads an attachment. CLEAR and DONT_CARE write it, including the stencil aspect.
			VkMemoryBarrier.Buffer attachments = VkMemoryBarrier.calloc(1, stack).sType$Default()
				.srcAccessMask(VK10.VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT)
				.dstAccessMask(VK10.VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT
					| VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT);
			VK10.vkCmdPipelineBarrier(cb,
				VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK10.VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT,
				VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK10.VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT,
				0, attachments, null, null);

			// VulkanMod has waited for uses at least getFramesNum() frames ago.
			// Multiple dispatches can rotate back to this target before that wait covers it.
			if (submit.lastFrameUsed >= 0 && frame - submit.lastFrameUsed < Renderer.getFramesNum()) {
				VkBufferMemoryBarrier.Buffer targetReuseBarrier = VkBufferMemoryBarrier.calloc(1, stack)
					.sType(VK10.VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
					.srcAccessMask(VK10.VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK10.VK_ACCESS_SHADER_WRITE_BIT)
					.dstAccessMask(VK10.VK_ACCESS_SHADER_WRITE_BIT)
					.buffer(submit.targetBuffer.getId())
					.offset(0)
					.size(VK10.VK_WHOLE_SIZE);
				VK10.vkCmdPipelineBarrier(cb,
					VK10.VK_PIPELINE_STAGE_VERTEX_INPUT_BIT | VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
					VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
					0,
					null,
					targetReuseBarrier,
					null);
			}

			VK10.vkCmdBindPipeline(cb, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
			VK10.vkCmdBindDescriptorSets(cb, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, pipelineLayout, 0, stack.longs(submit.descriptorSet), null);

			float leftX = camera.getLeftVector().x();
			float leftY = camera.getLeftVector().y();
			float leftZ = camera.getLeftVector().z();
			float upX = camera.getUpVector().x();
			float upY = camera.getUpVector().y();
			float upZ = camera.getUpVector().z();
			ByteBuffer pc = stack.malloc(particlePipeline.getVkPushConstantSize());
			pc.putFloat(partialTicks);
			pc.putFloat(leftX);
			pc.putFloat(leftY);
			pc.putFloat(leftZ);
			pc.putFloat(upX);
			pc.putFloat(upY);
			pc.putFloat(upZ);
			pc.position(0);
			particlePipeline.dispatchVkBatches(pipelineState, pipelineLayout, pc, source.layerBatches, source.camPosition, camera, partialTicks, source.workgroupCount);

			VkBufferMemoryBarrier.Buffer bb = VkBufferMemoryBarrier.calloc(1, stack)
				.sType(VK10.VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
				.srcAccessMask(VK10.VK_ACCESS_SHADER_WRITE_BIT)
				.dstAccessMask(VK10.VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT)
				.buffer(submit.targetBuffer.getId())
				.offset(0)
				.size(VK10.VK_WHOLE_SIZE);
			VK10.vkCmdPipelineBarrier(cb,
				VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
				VK10.VK_PIPELINE_STAGE_VERTEX_INPUT_BIT,
				0,
				null,
				bb,
				null);
		}

		// Off-screen passes use LOAD/STORE. Resume without beginRendering(), which
		// flips the viewport and resets scissor/culling after ImmPtl has configured them.
		if (framebuffer != null) {
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				boundFramebuffer.beginRenderPass(cb, boundRenderPass, stack);
			}
			renderer.setBoundFramebuffer(boundFramebuffer);
			AccessorVkGlFramebuffer.setBoundFramebuffer(framebuffer);
		} else {
			renderer.getMainPass().rebindMainTarget();
		}

		source.lastFrameUsed = frame;
		submit.lastFrameUsed = frame;
	}

	@Override
	public ParticleLayout awaitCompute() {
		return reuseCondition == null || isShouldSkip() || renderSubmitIdx == -1 ? null : submitSlots[renderSubmitIdx].preparedParticleLayout;
	}

	@Override
	public void render(ParticleRenderType renderType) {
		if (reuseCondition == null) {
			return;
		}
		if (renderSubmitIdx == -1) {
			throw new IllegalStateException("No compute result to render!");
		}
		SubmitSlot submit = submitSlots[renderSubmitIdx];
		ParticleLayout particleLayout = submit.preparedParticleLayout;
		if (particleLayout == null) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		ParticleLayout.Slice slice = particleLayout.slices().get(particlePipeline.renderKey(renderType));
		if (slice == null) {
			return;
		}

		ShaderInstance shader = RenderSystem.getShader();
		Objects.requireNonNull(shader);

		IParticleRenderer.prepareShader(shader);
		shader.apply();

		Drawer drawer = Renderer.getDrawer();
		int vertexCount = slice.vertexCount();
		AutoIndexBuffer quadsIndexBuffer = drawer.getAutoIndexBuffer(VertexFormat.Mode.QUADS, vertexCount);
		quadsIndexBuffer.checkCapacity(vertexCount);
		Buffer vertexBuffer = submit.targetBuffer;

		((AccessorBuffer) vertexBuffer).setOffset((long) slice.vertexOffset() * PARTICLE_VERTEX_SIZE);
		drawer.drawIndexed(vertexBuffer, quadsIndexBuffer.getIndexBuffer(), slice.indexCount());
//		submit.lastFrameUsed = ((RendererAddon) Renderer.getInstance()).asyncparticles$getActualFrame();
//		((AccessorBuffer) vertexBuffer).setOffset(0L);

		shader.clear();
	}

	@Override
	public void resize(int particleLimit, boolean preserveRendering) {
		int oldLimit = capacity;
		int publishedSlot = preserveRendering ? renderSrcIdx : -1;
		boolean wasMapped = isMapped();
		int raw = 2 * particleLimit * inputFormat.getVertexSize();
		List<MappedBuffer> replacements = new ObjectArrayList<>(sourceSlots.length);
		try {
			for (int i = 0; i < sourceSlots.length; i++) {
				SourceSlot slot = sourceSlots[i];
				MappedBuffer next = new MappedBuffer(raw, SOURCE_USAGE);
				replacements.add(next);
				if (i == publishedSlot || (wasMapped && i == processingSrcIdx)) {
					int appends = i == publishedSlot ? LayerBatch.totalAppendCount(slot.layerBatches) : 0;
					next.copyFrom(slot.buffer, slot.tickCount, appends, oldLimit, particleLimit);
				}
			}
			createSubmitSlots(4 * particleLimit * PARTICLE_VERTEX_SIZE, particleLimit);
		} catch (Throwable e) {
			for (MappedBuffer next : replacements) {
				next.destroy();
			}
			throw e;
		}

		for (int i = 0; i < sourceSlots.length; i++) {
			SourceSlot slot = sourceSlots[i];
			MappedBuffer old = slot.buffer;
			MappedBuffer next = replacements.get(i);
			slot.buffer = next;
			slot.prepared = false;
			slot.lastFrameUsed = -1;
			MemoryManager.getInstance().addFrameOp(() -> {
				// Between frames, the frame fence can predate this copy submission.
				next.awaitCopy();
				old.destroy();
			});
		}
		capacity = particleLimit;
		renderSrcIdx = publishedSlot;
		renderSubmitIdx = -1;
		reuseCondition = null;
		if (wasMapped) {
			prepareBuffer(); // Wait for the resize copy before the CPU can overwrite this slot.
		}
	}

	@Override
	public Collection<ParticleRenderType> getComputeLayers() {
		if (renderSrcIdx < 0) {
			return List.of();
		}
		List<LayerBatch> batches = sourceSlots[renderSrcIdx].layerBatches;
		List<ParticleRenderType> result = new ObjectArrayList<>(batches.size());
		for (LayerBatch b : batches) {
			result.add(b.key.layer());
		}
		return result;
	}

	@Override
	public void reset() {
		waitForAllSubmissions();
		for (SourceSlot sourceSlot : sourceSlots) {
			sourceSlot.reset();
		}

		resetSubmitSlots();

		pendingAppends.clear();
		processingSrcIdx = 0;
		renderSrcIdx = -1;
		renderSubmitIdx = -1;
		reuseCondition = null;
		mappedBuffer = null;
	}

	private void resetSubmitSlots() {
		if (submitSlots.length == Renderer.getFramesNum()) {
			for (SubmitSlot slot : submitSlots) {
				slot.reset();
			}
		} else {
			int proceed = 4 * capacity * PARTICLE_VERTEX_SIZE;
			createSubmitSlots(proceed, capacity);
		}
	}

	private void waitForAllSubmissions() {
		Vulkan.checkResult(VK10.vkDeviceWaitIdle(device), "Wait for particle submissions");
		// Frame fences can already be destroyed when a swapchain rebuild calls reset.
		for (SourceSlot slot : sourceSlots) {
			slot.lastFrameUsed = -1;
		}
		for (SubmitSlot slot : submitSlots) {
			slot.lastFrameUsed = -1;
		}
	}

	@Override
	public void close() {
		int result = VK10.vkDeviceWaitIdle(device);
		if (result != VK10.VK_ERROR_DEVICE_LOST) {
			Vulkan.checkResult(result, "Wait before destroying particle resources");
		}
		for (SourceSlot sourceSlot : sourceSlots) {
			if (sourceSlot.buffer != null) {
				sourceSlot.buffer.destroy();
			}
		}
		for (SubmitSlot slot : submitSlots) {
			slot.destroy();
		}
		VK10.vkDestroyPipeline(device, pipeline, null);
		VK10.vkDestroyPipelineLayout(device, pipelineLayout, null);
		VK10.vkDestroyDescriptorSetLayout(device, descriptorSetLayout, null);
		destroyDescriptorResources();
	}

	@Override
	public int pendingAppendCount() {
		return pendingAppends.size();
	}

	private final class MappedBuffer {
		private final long handle;
		private final long memory;
		private final ByteBuffer mapped;
		private CommandPool.CommandBuffer pendingCopy;

		private MappedBuffer(int size, int usage) {
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default()
					.size(size).usage(usage).sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
				LongBuffer result = stack.mallocLong(1);
				Vulkan.checkResult(VK10.vkCreateBuffer(device, info, null, result), "Create particle buffer");
				handle = result.get(0);

				long allocated = VK10.VK_NULL_HANDLE;
				try {
					VkMemoryRequirements req = VkMemoryRequirements.malloc(stack);
					VK10.vkGetBufferMemoryRequirements(device, handle, req);
					int flags = VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
					VkMemoryAllocateInfo alloc = VkMemoryAllocateInfo.calloc(stack).sType$Default()
						.allocationSize(req.size()).memoryTypeIndex(findMemType(req.memoryTypeBits(), flags));
					Vulkan.checkResult(VK10.vkAllocateMemory(device, alloc, null, result), "Allocate particle memory");
					memory = allocated = result.get(0);
					Vulkan.checkResult(VK10.vkBindBufferMemory(device, handle, memory, 0), "Bind particle memory");
					PointerBuffer pointer = stack.mallocPointer(1);
					Vulkan.checkResult(VK10.vkMapMemory(device, memory, 0, size, 0, pointer), "Map particle memory");
					mapped = pointer.getByteBuffer(0, size);
				} catch (Throwable e) {
					VK10.vkDestroyBuffer(device, handle, null);
					VK10.vkFreeMemory(device, allocated, null);
					throw e;
				}
			}
		}

		private void copyFrom(MappedBuffer old, int ticks, int appends, int oldLimit, int newLimit) {
			if (ticks == 0 && appends == 0) {
				return;
			}
			GraphicsQueue graphics = DeviceManager.getGraphicsQueue();
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				long stride = inputFormat.getVertexSize();
				int limit = Math.min(oldLimit, newLimit);
				VkBufferCopy.Buffer regions = VkBufferCopy.calloc(2, stack);
				if (ticks > 0) {
					regions.get().size(Math.min(ticks, limit) * stride);
				}
				if (appends > 0) {
					regions.get().srcOffset(oldLimit * stride).dstOffset(newLimit * stride).size(Math.min(appends, limit) * stride);
				}
				regions.flip();

				synchronized (graphics) {
					CommandPool.CommandBuffer copy = graphics.getCommandPool().getCommandBuffer(stack);
					VkCommandBuffer cmd = copy.getHandle();
					try {
						VkCommandBufferBeginInfo begin = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
							.flags(VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
						Vulkan.checkResult(VK10.vkBeginCommandBuffer(cmd, begin), "Begin particle buffer copy");
						VK10.vkCmdCopyBuffer(cmd, old.handle, handle, regions);
						// A subsequent resize can read this buffer on the transfer stage before it is rendered.
						VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack).sType$Default()
							.srcAccessMask(VK10.VK_ACCESS_TRANSFER_WRITE_BIT)
							.dstAccessMask(VK10.VK_ACCESS_SHADER_READ_BIT | VK10.VK_ACCESS_TRANSFER_READ_BIT | VK10.VK_ACCESS_HOST_READ_BIT);
						VK10.vkCmdPipelineBarrier(cmd, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT,
							VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT | VK10.VK_PIPELINE_STAGE_TRANSFER_BIT | VK10.VK_PIPELINE_STAGE_HOST_BIT,
							0, barrier, null, null);
						Vulkan.checkResult(VK10.vkEndCommandBuffer(cmd), "End particle buffer copy");
						Vulkan.checkResult(VK10.vkResetFences(device, copy.getFence()), "Reset particle copy fence");
						VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(stack.pointers(cmd));
						int result = VK10.vkQueueSubmit(graphics.vkQueue(), submit, copy.getFence());
						// Device loss also counts as submitted for resource lifetime.
						if (result == VK10.VK_SUCCESS || result == VK10.VK_ERROR_DEVICE_LOST) {
							pendingCopy = copy;
						}
						Vulkan.checkResult(result, "Submit particle buffer copy");
					} finally {
						if (pendingCopy == null) {
							copy.reset();
						}
					}
				}
			}
		}

		private int awaitCopy() {
			if (pendingCopy == null) {
				return VK10.VK_SUCCESS;
			}
			int result = VK10.vkWaitForFences(device, pendingCopy.getFence(), true, -1L);
			if (result != VK10.VK_ERROR_DEVICE_LOST) {
				Vulkan.checkResult(result, "Wait for particle buffer copy");
			}
			synchronized (DeviceManager.getGraphicsQueue()) {
				pendingCopy.reset();
			}
			pendingCopy = null;
			return result;
		}

		private void destroy() {
			awaitCopy();
			VK10.vkUnmapMemory(device, memory);
			VK10.vkDestroyBuffer(device, handle, null);
			VK10.vkFreeMemory(device, memory, null);
		}
	}

	private final class SourceSlot {
		private static final int[] EMPTY_RECORDS = new int[0];
		private long lastFrameUsed = -1;
		private MappedBuffer buffer;
		private final List<LayerBatch> layerBatches = new ReferenceArrayList<>();
		private int tickCount;
		private Vec3 camPosition = Vec3.ZERO;
		private long generation;
		private ParticleLayout particleLayout;
		private int workgroupCount;
		private int[] groupRecords = EMPTY_RECORDS;
		private boolean prepared;

		private void buildLayout() {
			this.generation = ++sourceGenerationCounter;
			VkLayoutResult layoutResult = particlePipeline.buildVkLayout(layerBatches, capacity);
			particleLayout = layoutResult.particleLayout();
			workgroupCount = layoutResult.workgroupCount();
			int[] records = new int[workgroupCount * GROUP_RECORD_INTS];
			int recordPos = 0;
			for (LayerBatch batch : layerBatches) {
				recordPos = writeSegmentGroups(records, recordPos, batch.tickOffset, batch.targetOffset, batch.tickCount);
				recordPos = writeSegmentGroups(records, recordPos,
					capacity + batch.appendOffset, batch.targetOffset + batch.tickCount, batch.appendCount);
			}
			groupRecords = records;
			this.prepared = true;
		}

		private static int writeSegmentGroups(int[] records, int recordPos, int srcBase, int dstBase, int count) {
			for (int localBase = 0; localBase < count; localBase += WORKGROUP_SIZE) {
				int groupCount = Math.min(WORKGROUP_SIZE, count - localBase);
				records[recordPos++] = srcBase + localBase;
				records[recordPos++] = dstBase + localBase;
				records[recordPos++] = groupCount;
			}
			return recordPos;
		}

		private void reset() {
			waitReady();
			particleLayout = null;
			workgroupCount = 0;
			groupRecords = EMPTY_RECORDS;
			tickCount = 0;
			camPosition = Vec3.ZERO;
			layerBatches.clear();
			prepared = false;
		}

		private void waitReady() {
			if (lastFrameUsed != -1) {
				long currentFrame = ((RendererAddon) Renderer.getInstance()).asyncparticles$getActualFrame();
				long diff = currentFrame - lastFrameUsed;
				// Check if we need to wait
				if (diff > 0 && diff < Renderer.getFramesNum()) {
					long fence = ((RendererAddon) Renderer.getInstance()).asyncparticles$getInFlightFence(lastFrameUsed);
					Vulkan.checkResult(VK10.vkWaitForFences(device, fence, true, -1L), "Wait for particle frame");
				}
				lastFrameUsed = -1;
			}
		}
	}

	private final class SubmitSlot {
		private Buffer targetBuffer;
		private long lastFrameUsed = -1L;
		private MappedBuffer indirection;
		private long descriptorSet;
		private long preparedSourceGeneration = -1L;
		private ParticleLayout preparedParticleLayout;

		private void createIndirectionBuffer(int size) {
			indirection = new MappedBuffer(size, VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
		}

		private void ensureIndirectionSize(int bytes) {
			if (bytes > indirection.mapped.capacity()) {
				MappedBuffer old = indirection;
				createIndirectionBuffer(bytes);
				MemoryManager.getInstance().addFrameOp(old::destroy);
				clearPrepared();
			}
		}

		private boolean isPreparedFor(SourceSlot source) {
			return preparedSourceGeneration == source.generation;
		}

		private void uploadGroupRecords(int[] records) {
			indirection.mapped.asIntBuffer().position(0).put(records);
		}

		private void createTargetBuffer(int size) {
			Buffer buffer = new Buffer("ParticleTargetBuffer", VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT, MemoryTypes.GPU_MEM);
			MemoryManager.getInstance().createBuffer(
				buffer,
				size,
				VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK10.VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
				VK10.VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
			if (targetBuffer != null) {
				MemoryManager.getInstance().addToFreeable(targetBuffer);
			}
			targetBuffer = buffer;
			reset();
		}

		private void ensureTargetSize(int bytes) {
			if (targetBuffer == null || bytes > targetBuffer.getBufferSize()) {
				createTargetBuffer(bytes);
			}
		}

		private void reset() {
			clearPrepared();
			lastFrameUsed = -1L;
		}

		private void clearPrepared() {
			preparedSourceGeneration = -1L;
			preparedParticleLayout = null;
		}

		private void updateDescriptorFor(SourceSlot source) {
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				VkDescriptorBufferInfo.Buffer bi = VkDescriptorBufferInfo.calloc(DESCRIPTOR_SET_LAYOUT_SIZE, stack);
				bi.get(0).buffer(source.buffer.handle).offset(0).range(VK10.VK_WHOLE_SIZE);
				bi.get(1).buffer(targetBuffer.getId()).offset(0).range(VK10.VK_WHOLE_SIZE);
				bi.get(2).buffer(indirection.handle).offset(0).range(VK10.VK_WHOLE_SIZE);

				VkWriteDescriptorSet.Buffer ws = VkWriteDescriptorSet.calloc(DESCRIPTOR_SET_LAYOUT_SIZE, stack);
				for (int i = 0; i < DESCRIPTOR_SET_LAYOUT_SIZE; i++) {
					ws.get(i).sType(VK10.VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET)
						.dstSet(descriptorSet).dstBinding(i)
						.descriptorCount(1).descriptorType(VK10.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
						.pBufferInfo(bi.position(i));
				}
				ws.position(0);
				VK10.vkUpdateDescriptorSets(device, ws, null);
			}
		}

		private void destroy() {
			if (indirection != null) {
				MemoryManager.getInstance().addFrameOp(indirection::destroy);
				indirection = null;
			}
			if (targetBuffer != null) {
				MemoryManager.getInstance().addToFreeable(targetBuffer);
				targetBuffer = null;
			}
		}

		private void waitReady() {
			if (lastFrameUsed < 0) {
				return;
			}
			RendererAddon renderer = (RendererAddon) Renderer.getInstance();
			long diff = renderer.asyncparticles$getActualFrame() - lastFrameUsed;
			// New sources are published before rendering; same-frame views reuse prepared data.
			if (diff > 0 && diff < Renderer.getFramesNum()) {
				long fence = renderer.asyncparticles$getInFlightFence(lastFrameUsed);
				Vulkan.checkResult(VK10.vkWaitForFences(device, fence, true, -1L), "Wait for particle frame");
			}
			lastFrameUsed = -1L;
		}

		public void prepare(SourceSlot source) {
			int needBytes = source.particleLayout.totalCount() * 4 * PARTICLE_VERTEX_SIZE;
			this.ensureTargetSize(needBytes);
			this.ensureIndirectionSize(source.groupRecords.length * Integer.BYTES);
			this.uploadGroupRecords(source.groupRecords);
			this.updateDescriptorFor(source);
			this.preparedSourceGeneration = source.generation;
			this.preparedParticleLayout = source.particleLayout;
		}
	}
}
