package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.vulkanmod.RendererAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IComputeReuseCondition;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchKey;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchStrategy;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.LayerBatch;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleLayout;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.vulkanmod.AccessorBuffer;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.Drawer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.memory.buffer.index.AutoIndexBuffer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkComputeResources.DESCRIPTOR_SET_LAYOUT_SIZE;

public class VkCompParticleRenderer<C> implements IParticleRenderer {
	public static final int WORKGROUP_SIZE = 64;
	private static final int PARTICLE_VERTEX_SIZE = DefaultVertexFormat.PARTICLE.getVertexSize();
	private static final int GROUP_RECORD_INTS = 3;
	private static final int SOURCE_SLOT_COUNT = 3;
	private static final int GPU_WAIT_LIMIT_SECONDS = 60;
	private static final long GPU_WAIT_TIMEOUT_NS = TimeUnit.SECONDS.toNanos(GPU_WAIT_LIMIT_SECONDS);

	// VK backend
	private final Renderer vkBackend;
	private final VkDevice device;
	private final IVkParticlePipeline<C> particlePipeline;
	private final C renderContext;
	private final IParticleBatchStrategy batchStrategy = IParticleBatchStrategy.create();
	private final VertexFormat inputFormat;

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
	@SuppressWarnings("unchecked")
	private final SubmitSlot[] submitSlots = (SubmitSlot[]) new VkCompParticleRenderer<?>.SubmitSlot[Renderer.getFramesNum()];
	private int renderSubmitIdx = -1;
	private final VkComputeResources resources;

	// multi-draw / compute result
	private IComputeReuseCondition reuseCondition;

	public VkCompParticleRenderer(int capacity, IVkParticlePipeline<C> particlePipeline) {
		this.particlePipeline = particlePipeline;
		this.inputFormat = particlePipeline.getInputFormat();
		this.renderContext = particlePipeline.createContext();
		this.capacity = capacity;
		vkBackend = Renderer.getInstance();
		device = DeviceManager.vkDevice;
		for (int i = 0; i < sourceSlots.length; i++) {
			sourceSlots[i] = new SourceSlot();
		}
		for (int i = 0; i < submitSlots.length; i++) {
			submitSlots[i] = new SubmitSlot();
		}

		try (MemoryStack stack = MemStackUtil.stackPush()) {
			LongBuffer descriptorSets = stack.mallocLong(submitSlots.length);
			resources = new VkComputeResources(device, particlePipeline, descriptorSets);
			try {
				for (SourceSlot slot : sourceSlots) {
					slot.init(capacity);
				}
				for (int i = 0; i < submitSlots.length; i++) {
					submitSlots[i].init(capacity, descriptorSets.get(i));
				}
			} catch (Throwable e) {
				destroyResources();
				throw e;
			}
		}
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
		mappedBuffer = sourceSlots[processingSrcIdx].buffer.mapped().position(0).limit(2 * capacity * inputFormat.getVertexSize());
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
				source.snapshotCamPos = prevGpuCamPos;
				prepareBuffer();
			}
			extractAppendParticles(source.snapshotCamPos, pendingAppends, source.layerBatches);
		}

		// Reset for next frame
		reuseCondition = null;
		if (tc + ac == 0) {
			renderSrcIdx = -1;
		} else {
			int next = acquireSourceSlot(pi);
			if (next != -1) {
				renderSrcIdx = pi;
				processingSrcIdx = next;
			}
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

		Map<IParticleBatchKey, List<TextureSheetParticle>> layerMap = new Object2ReferenceOpenCustomHashMap<>(batches.size(), LayerBatch.KEY_STRATEGY);
		for (int i = end - appendCount; i < end; i++) {
			TextureSheetParticle p = pending.get(i);
			layerMap.computeIfAbsent(batchStrategy.batchKey(p), a -> new ReferenceArrayList<>()).add(p);
		}

		int baseCount = 0;
		int baseWrite = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, List<TextureSheetParticle>> entry : layerMap.entrySet()) {
				IParticleBatchKey key = entry.getKey();
				List<TextureSheetParticle> list = entry.getValue();
				LayerBatch batch = LayerBatch.find(batches, key);
				int layerAppend = list.size();
				if (batch == null) {
					batch = new LayerBatch(key);
					batches.add(batch);
				}
				batch.appendOffset = baseCount;
				batch.appendCount = layerAppend;
				particlePipeline.extractBatch(renderContext, list, batch, address, bufferAddress + baseWrite, camPos, true);
				baseWrite += layerAppend * vertexSize;
				baseCount += layerAppend;
			}
		}
	}

	private int acquireSourceSlot(int idx) {
		int candidate = (idx + 1) % SOURCE_SLOT_COUNT;
		SourceSlot first = sourceSlots[candidate];
		if (first.lastSubmitIndex == -1L || VkBackendUtil.awaitSubmitCompletion(vkBackend, first.lastSubmitIndex, 0L)) {
			first.lastSubmitIndex = -1L;
			return candidate;
		}
		// If the oldest slot is still in use, find a usable slot.
		for (int offset = 2; offset < SOURCE_SLOT_COUNT; offset++) {
			int next = (idx + offset) % SOURCE_SLOT_COUNT;
			if (sourceSlots[next].lastSubmitIndex < sourceSlots[candidate].lastSubmitIndex) {
				candidate = next;
			}
		}
		SourceSlot oldestSlot = sourceSlots[candidate];
		if (oldestSlot.lastSubmitIndex == ((RendererAddon) vkBackend).asyncparticles$getActualFrame()) {
			return -1; // Cannot find a usable slot.
		}
		oldestSlot.waitReady();
		return candidate;
	}

	@Nullable
	private SubmitSlot acquireSubmitSlot(SourceSlot source) {
		// Reusing the same snapshot only needs a GPU barrier in dispatch(). CPU writes wait in prepare().
		int next = (renderSubmitIdx + 1) % submitSlots.length;
		SubmitSlot slot = submitSlots[next];
		if (slot.lastSubmitIndex == ((RendererAddon) vkBackend).asyncparticles$getActualFrame() && !slot.isPreparedFor(source)) {
			return null;
		}
		renderSubmitIdx = next;
		return slot;
	}

	@Override
	public <T extends Collection<TextureSheetParticle>> void tick(Vec3 camPos, Map<ParticleRenderType, T> particles) {
		if (!isMapped()) {
			throw new IllegalStateException("Mapped buffer is null!");
		}
		SourceSlot source = sourceSlots[processingSrcIdx];
		source.prepared = false;
		source.snapshotCamPos = camPos;

		long bufferAddress = MemoryUtil.memAddress(mappedBuffer);
		int vertexSize = inputFormat.getVertexSize();
		List<LayerBatch> batches = source.layerBatches;
		batches.clear();

		int position = 0;
		int baseCount = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			final long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, Collection<TextureSheetParticle>> entry : batchStrategy.groupParticles(particles).entrySet()) {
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

				LayerBatch batch = new LayerBatch(entry.getKey());
				int tickCount = particlePipeline.extractBatch(renderContext, collection, batch, address, bufferAddress + position, camPos, false);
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
	public void append(Vec3 cameraPos, TextureSheetParticle particle) {
		if (particle.isAlive() && IParticleRenderer.shouldRenderParticle((GpuParticleAddon) particle, cameraPos)) {
			pendingAppends.add(particle);
		}
	}

	@Override
	public void compute(Camera camera, float partialTicks) {
		if (reuseCondition != null && reuseCondition.matches(camera, partialTicks)) {
			return;
		}
		reuseCondition = null;
		if (!Renderer.isRecording()) {
			return;
		}
		if (renderSrcIdx == -1) {
			throw new IllegalStateException("Should skip rendering during this tick!");
		}
//		assert renderSrcIdx >= 0;
		ThreadUtil.assertOnMainThread();

		SourceSlot source = sourceSlots[renderSrcIdx];
		if (!source.prepared) {
			source.buildLayout();
		}
		if (source.workgroupCount == 0) {
			renderSrcIdx = -1;
			return;
		}
		IComputeReuseCondition condition = batchStrategy.prepareView(source.layerBatches, camera, partialTicks);
		if (condition == null) {
			return;
		}

		SubmitSlot submit = acquireSubmitSlot(source);
		if (submit == null) {
			return;
		}
		if (!submit.isPreparedFor(source)) {
			submit.prepare(source);
		}

		dispatch(source, submit, camera, partialTicks);
		reuseCondition = condition;
	}

	private void dispatch(SourceSlot source, SubmitSlot submit, Camera camera, float partialTicks) {
		VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
		long currentSubmitIndex = ((RendererAddon) vkBackend).asyncparticles$getActualFrame();
		RenderPass renderPass = vkBackend.getBoundRenderPass();
		VkGlFramebuffer framebuffer = VkBackendUtil.endRenderPass(renderPass);

		try (MemoryStack stack = MemStackUtil.stackPush()) {
			// LOAD reads an attachment. CLEAR and DONT_CARE write it, including the stencil aspect.
			VkMemoryBarrier.Buffer attachments = VkMemoryBarrier.calloc(1, stack).sType$Default()
				.srcAccessMask(VK10.VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT)
				.dstAccessMask(VK10.VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT
					| VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK10.VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT);
			VK10.vkCmdPipelineBarrier(commandBuffer,
				VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK10.VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT,
				VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK10.VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT,
				0, attachments, null, null);

			// VulkanMod has waited for uses at least getFramesNum() frames ago.
			// Multiple dispatches can rotate back to this target before that wait covers it.
			if (submit.lastSubmitIndex != -1L && submit.lastSubmitIndex > currentSubmitIndex - Renderer.getFramesNum()) {
				VkBufferMemoryBarrier.Buffer targetReuseBarrier = VkBufferMemoryBarrier.calloc(1, stack)
					.sType(VK10.VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
					.srcAccessMask(VK10.VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK10.VK_ACCESS_SHADER_WRITE_BIT)
					.dstAccessMask(VK10.VK_ACCESS_SHADER_WRITE_BIT)
					.buffer(submit.targetBuffer.getId())
					.offset(0)
					.size(VK10.VK_WHOLE_SIZE);
				VK10.vkCmdPipelineBarrier(commandBuffer,
					VK10.VK_PIPELINE_STAGE_VERTEX_INPUT_BIT | VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
					VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
					0,
					null,
					targetReuseBarrier,
					null);
			}

			// All draws using this output must be in the same submission as this dispatch.
			source.lastSubmitIndex = currentSubmitIndex;
			submit.lastSubmitIndex = currentSubmitIndex;

			VK10.vkCmdBindPipeline(commandBuffer, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, resources.pipeline());
			VK10.vkCmdBindDescriptorSets(commandBuffer, VK10.VK_PIPELINE_BIND_POINT_COMPUTE, resources.pipelineLayout(),
				0, stack.longs(submit.descriptorSet), null);

			Vector3fc left = camera.getLeftVector();
			Vector3fc up = camera.getUpVector();
			ByteBuffer pc = stack.malloc(particlePipeline.getVkPushConstantSize());
			pc.putFloat(partialTicks);
			pc.putFloat(left.x()).putFloat(left.y()).putFloat(left.z());
			pc.putFloat(up.x()).putFloat(up.y()).putFloat(up.z());
			pc.position(0);
			particlePipeline.prepareVkShader(renderContext, pc, camera);
			batchStrategy.dispatchVkBatches(commandBuffer, resources.pipelineLayout(), pc, source.layerBatches,
				source.snapshotCamPos, camera.getPosition(), source.workgroupCount);

			VkBufferMemoryBarrier.Buffer bb = VkBufferMemoryBarrier.calloc(1, stack)
				.sType(VK10.VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
				.srcAccessMask(VK10.VK_ACCESS_SHADER_WRITE_BIT)
				.dstAccessMask(VK10.VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT)
				.buffer(submit.targetBuffer.getId())
				.offset(0)
				.size(VK10.VK_WHOLE_SIZE);
			VK10.vkCmdPipelineBarrier(commandBuffer,
				VK10.VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
				VK10.VK_PIPELINE_STAGE_VERTEX_INPUT_BIT,
				0,
				null,
				bb,
				null);
		} finally {
			VkBackendUtil.restoreRenderPass(commandBuffer, framebuffer, renderPass);
		}
	}

	@Override
	public ParticleLayout awaitCompute() {
		return reuseCondition == null || isShouldSkip() || renderSubmitIdx == -1 ? null : submitSlots[renderSubmitIdx].preparedParticleLayout;
	}

	@Override
	public IParticleBatchStrategy getBatchStrategy() {
		return batchStrategy;
	}

	@Override
	public void render(ParticleLayout.Slice slice) {
		if (reuseCondition == null) {
			return;
		}
		if (renderSubmitIdx == -1) {
			throw new IllegalStateException("No compute result to render!");
		}
		SubmitSlot submit = submitSlots[renderSubmitIdx];
		RenderSystem.assertOnRenderThread();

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
		shader.clear();
	}

	@Override
	public int pendingAppendCount() {
		return pendingAppends.size();
	}

	@Override
	public void resize(int capacity, boolean preserveRendering) {
		int publishedSlot = preserveRendering ? renderSrcIdx : -1;
		int writeSlot = isMapped() ? processingSrcIdx : -1;
		mappedBuffer = null;
		reuseCondition = null;

		try {
			for (int i = 0; i < sourceSlots.length; i++) {
				sourceSlots[i].resize(capacity, i == publishedSlot, i == writeSlot);
			}
			for (SubmitSlot slot : submitSlots) {
				slot.resize(capacity);
			}

			this.capacity = capacity;
			if (writeSlot != -1) {
				prepareBuffer();
			}

			renderSrcIdx = publishedSlot;
		} catch (Throwable e) {
			destroyResources();
			throw e;
		}
	}

	@Override
	public Collection<ParticleRenderType> getComputeLayers() {
		if (renderSrcIdx < 0) {
			return List.of();
		}
		List<LayerBatch> batches = sourceSlots[renderSrcIdx].layerBatches;
		ArrayList<ParticleRenderType> result = new ArrayList<>(batches.size());
		for (LayerBatch b : batches) {
			result.add(b.key.layer());
		}
		return result;
	}

	@Override
	public void reset() {
		if (renderSubmitIdx != -1 && submitSlots[renderSubmitIdx].lastSubmitIndex == ((RendererAddon) vkBackend).asyncparticles$getActualFrame()) {
			throw new IllegalStateException("Cannot reset GPU particles before submitting the current dispatch");
		}
		waitForAllSubmissions();
		pendingAppends.clear();
		processingSrcIdx = 0;
		renderSrcIdx = -1;
		renderSubmitIdx = -1;
		reuseCondition = null;
		mappedBuffer = null;

		try {
			for (SourceSlot slot : sourceSlots) {
				slot.reset();
			}
			for (SubmitSlot slot : submitSlots) {
				slot.clearPrepared();
			}
		} catch (Throwable e) {
			destroyResources();
			throw e;
		}
	}

	private void waitForAllSubmissions() {
		for (SourceSlot sourceSlot : sourceSlots) {
			sourceSlot.waitReady();
		}
		for (SubmitSlot slot : submitSlots) {
			slot.waitReady();
		}
	}

	@Override
	public void close() {
		destroyResources();
	}

	private void destroyResources() {
		mappedBuffer = null;
		renderSrcIdx = renderSubmitIdx = -1;
		reuseCondition = null;

		MemoryManager.getInstance().addFrameOp(resources::destroy);
		for (SubmitSlot slot : submitSlots) {
			slot.destroy();
		}
		for (SourceSlot slot : sourceSlots) {
			slot.destroyBuffer();
		}
	}

	private final class SourceSlot {
		private static final int[] EMPTY_INT_ARR = new int[0];
		private VkMappedBuffer buffer;
		private final List<LayerBatch> layerBatches = new ReferenceArrayList<>();
		private int tickCount;
		private Vec3 snapshotCamPos = Vec3.ZERO;
		private long lastSubmitIndex = -1L;
		private long generation;
		private ParticleLayout particleLayout;
		private int workgroupCount;
		private int[] groupRecords = EMPTY_INT_ARR;
		private boolean prepared;

		private void init(int capacity) {
			buffer = new VkMappedBuffer(device, 2 * capacity * inputFormat.getVertexSize());
		}

		private void resize(int newCapacity, boolean published, boolean writing) {
			int ticks = published || writing ? tickCount : 0;
			int appends = published ? LayerBatch.totalAppendCount(layerBatches) : 0;
			if (ticks == 0 && appends == 0) {
				destroyBuffer();
			}
			VkMappedBuffer old = buffer;
			init(newCapacity);
			prepared = false;
			if (old != null) {
				try {
					copyFrom(old, ticks, appends, newCapacity);
				} finally {
					// The GPU only reads this buffer, but it may still be in use by this frame.
					old.release(lastSubmitIndex);
				}
			}
			lastSubmitIndex = -1L;
		}

		private void copyFrom(VkMappedBuffer old, int ticks, int appends, int newCapacity) {
			long stride = inputFormat.getVertexSize();
			int limit = Math.min(capacity, newCapacity);
			long src = MemoryUtil.memAddress(old.mapped());
			long dst = MemoryUtil.memAddress(buffer.mapped());
			if (ticks > 0) {
				MemoryUtil.memCopy(src, dst, Math.min(ticks, limit) * stride);
			}
			if (appends > 0) {
				MemoryUtil.memCopy(src + capacity * stride, dst + newCapacity * stride, Math.min(appends, limit) * stride);
			}
		}

		private void destroyBuffer() {
			if (buffer != null) {
				buffer.release(lastSubmitIndex);
				buffer = null;
			}
		}

		private void buildLayout() {
			this.generation = ++sourceGenerationCounter;

			VkLayoutResult layoutResult = batchStrategy.buildVkLayout(layerBatches);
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

		private int writeSegmentGroups(int[] records, int recordPos, int srcBase, int dstBase, int count) {
			for (int localBase = 0; localBase < count; localBase += WORKGROUP_SIZE) {
				int groupCount = Math.min(WORKGROUP_SIZE, count - localBase);
				records[recordPos++] = srcBase + localBase;
				records[recordPos++] = dstBase + localBase;
				records[recordPos++] = groupCount;
			}
			return recordPos;
		}

		private void reset() {
			particleLayout = null;
			workgroupCount = 0;
			groupRecords = EMPTY_INT_ARR;
			tickCount = 0;
			snapshotCamPos = Vec3.ZERO;
			layerBatches.clear();
			lastSubmitIndex = -1L;
			prepared = false;
		}

		private void waitReady() {
			if (lastSubmitIndex != -1L) {
				if (!VkBackendUtil.awaitSubmitCompletion(vkBackend, lastSubmitIndex, GPU_WAIT_TIMEOUT_NS)) {
					throw new IllegalStateException("GPU particle source slot timed out after "
						+ GPU_WAIT_LIMIT_SECONDS + "s waiting for submit " + lastSubmitIndex);
				}
				lastSubmitIndex = -1L;
			}
		}
	}

	private final class SubmitSlot {
		private Buffer targetBuffer;
		private VkMappedBuffer indirection;
		private long descriptorSet;
		private long lastSubmitIndex = -1L;
		private long preparedSourceGeneration = -1L;
		private ParticleLayout preparedParticleLayout;

		private void init(int capacity, long descriptorSet) {
			this.descriptorSet = descriptorSet;
			indirection = new VkMappedBuffer(device, capacity * Integer.BYTES);
			resize(capacity);
		}

		private void resize(int capacity) {
			resizeTargetBuffer(4 * capacity * PARTICLE_VERTEX_SIZE);
		}

		private void ensureIndirectionSize(int bytes) {
			if (bytes <= indirection.mapped().capacity()) {
				return;
			}
			indirection.destroy();
			indirection = null;
			indirection = new VkMappedBuffer(device, bytes);
			clearPrepared();
		}

		private boolean isPreparedFor(SourceSlot source) {
			return preparedSourceGeneration == source.generation;
		}

		private void uploadGroupRecords(int[] records) {
			indirection.mapped().asIntBuffer().position(0).put(records);
		}

		private void ensureTargetSize(int bytes) {
			if (bytes > targetBuffer.getBufferSize()) {
				resizeTargetBuffer(bytes);
			}
		}

		private void resizeTargetBuffer(int size) {
			if (targetBuffer != null) {
				MemoryManager.getInstance().addToFreeable(targetBuffer);
				targetBuffer = null;
			}
			targetBuffer = VkBackendUtil.createTargetBuffer(size);
			clearPrepared();
		}

		private void clearPrepared() {
			preparedSourceGeneration = -1L;
			preparedParticleLayout = null;
		}

		private void updateDescriptorFor(SourceSlot source) {
			try (MemoryStack stack = MemStackUtil.stackPush()) {
				VkDescriptorBufferInfo.Buffer bi = VkDescriptorBufferInfo.calloc(DESCRIPTOR_SET_LAYOUT_SIZE, stack);
				bi.get(0).buffer(source.buffer.handle()).offset(0).range(VK10.VK_WHOLE_SIZE);
				bi.get(1).buffer(targetBuffer.getId()).offset(0).range(VK10.VK_WHOLE_SIZE);
				bi.get(2).buffer(indirection.handle()).offset(0).range(VK10.VK_WHOLE_SIZE);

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
				indirection.release(lastSubmitIndex);
				indirection = null;
			}
			if (targetBuffer != null) {
				MemoryManager.getInstance().addToFreeable(targetBuffer);
				targetBuffer = null;
			}
		}

		private void waitReady() {
			if (lastSubmitIndex != -1L) {
				if (!VkBackendUtil.awaitSubmitCompletion(vkBackend, lastSubmitIndex, GPU_WAIT_TIMEOUT_NS)) {
					throw new IllegalStateException("GPU particle submit slot timed out after "
						+ GPU_WAIT_LIMIT_SECONDS + "s waiting for submit " + lastSubmitIndex);
				}
				lastSubmitIndex = -1L;
			}
		}

		public void prepare(SourceSlot source) {
			waitReady();
			int needBytes = source.particleLayout.totalVertexCount() * PARTICLE_VERTEX_SIZE;
			this.ensureTargetSize(needBytes);
			this.ensureIndirectionSize(source.groupRecords.length * Integer.BYTES);
			this.uploadGroupRecords(source.groupRecords);
			this.updateDescriptorFor(source);
			this.preparedSourceGeneration = source.generation;
			this.preparedParticleLayout = source.particleLayout;
		}
	}
}
