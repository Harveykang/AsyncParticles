package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.backend.common.BaseGpuBuffer;
import com.mojang.renderpearl.backend.opengl.GlBuffer;
import com.mojang.renderpearl.backend.opengl.GlCommandEncoder;
import com.mojang.renderpearl.backend.opengl.GlDevice;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IComputeReuseCondition;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchKey;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchStrategy;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.LayerBatch;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleLayout;
import fun.qu_an.minecraft.asyncparticles.client.util.MemStackUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL20C.GL_CURRENT_PROGRAM;

public class GlTfParticleRenderer<C> implements IParticleRenderer {
	private static final int SOURCE_SLOT_COUNT = 3;
	private final IGlParticlePipeline<C> particlePipeline;
	private final C renderContext;
	private final IParticleBatchStrategy batchStrategy = IParticleBatchStrategy.create();
	private VertexFormat inputFormat;

	private final ParticleVertexBuffer[] sources = new ParticleVertexBuffer[SOURCE_SLOT_COUNT];
	private final GlDevice glDevice;
	private ByteBuffer mappedBuffer;
	private int processingSrcIdx = 0;
	private int renderSrcIdx = -1;
	private int capacity;

	// tick: ordered layer batches
	@SuppressWarnings("unchecked")
	private final List<LayerBatch>[] layerBatches = new List[SOURCE_SLOT_COUNT];
	private final int[] tickCount = new int[SOURCE_SLOT_COUNT];

	// append: temporarily stored particles
	private final List<SingleQuadParticle> pendingAppends = new ReferenceArrayList<>();

	private final Vec3[] snapshotCamPos = new Vec3[SOURCE_SLOT_COUNT];

	private final ParticleVertexBuffer target;
	private final BaseGpuBuffer targetMoj;
	private final int tf;

	private boolean shouldSkip = true;
	private IComputeReuseCondition reuseCondition;
	private ParticleLayout particleLayout;
	private final long[] lastGraphicsSubmitIndex = new long[SOURCE_SLOT_COUNT];

	public GlTfParticleRenderer(int capacity, IGlParticlePipeline<C> particlePipeline) {
		this.particlePipeline = particlePipeline;
		this.inputFormat = particlePipeline.getInputFormat();
		this.renderContext = particlePipeline.createContext();
		glDevice = ((GlDevice) ((FrontendGpuDevice) RenderSystem.getDevice()).backend);

		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			sources[i] = new ParticleVertexBuffer(GL15C.GL_DYNAMIC_DRAW);
			GpuParticlePipelines.glBindAttr(inputFormat, sources[i]);
			layerBatches[i] = new ReferenceArrayList<>();
			snapshotCamPos[i] = Vec3.ZERO;
			lastGraphicsSubmitIndex[i] = -1L;
		}

		target = new ParticleVertexBuffer(-1, GL15C.GL_STREAM_COPY);
		targetMoj = (BaseGpuBuffer) RenderSystem.getDevice().createBuffer(
			() -> "GPU_PARTICLE_BUFFER",
			GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_HINT_CLIENT_STORAGE,
			1L // minimal; resized in resize()
		);

		int handle = ((GlBuffer) targetMoj).handle;
		GL15C.glDeleteBuffers(handle);
		GlBuffer.MEMORY_POOL.free(handle);
		((GlBuffer) targetMoj).handle = target.vbo;
		GlBuffer.MEMORY_POOL.malloc(target.vbo, target.getSize());

		tf = Backends.glTf.genTransformFeedback();

		resize(capacity, false);
	}

	@Override
	public void beginFrame(float deltaPartialTick) {
		reuseCondition = null;
		if (particlePipeline.updateInputFormat(renderContext)) {
			reset(true);
		}
	}

	@Override
	public int flushBufferAndSwap(Vec3 prevGpuCamPos) {
		int pi = processingSrcIdx;
		int vertexSize = inputFormat.getVertexSize();

		int tickCount = isMapped() ? this.tickCount[pi] : 0;
		if (tickCount > 0) {
			sources[pi].flush(tickCount * vertexSize); // offsetRelativeToMap = 0
		}
		int appendCount = Math.min(capacity, pendingAppends.size());
		if (appendCount > 0) {
			int offsetRelativeToMap = extractAppendParticles(prevGpuCamPos, pendingAppends, layerBatches[pi]);
			sources[pi].flush(offsetRelativeToMap, appendCount * vertexSize);
			if (offsetRelativeToMap == 0) { // append-only mapping
				snapshotCamPos[pi] = prevGpuCamPos;
			}
		}

		// Reset for next frame
		if (isMapped()) {
			shouldSkip = tickCount + appendCount == 0;
			sources[pi].unmap();
			mappedBuffer = null;
		} else {
			shouldSkip = true;
		}
		if (shouldSkip) {
			renderSrcIdx = -1;
		} else {
			renderSrcIdx = pi;
			processingSrcIdx = acquireSourceSlot(pi);
		}

		reuseCondition = null;
		particleLayout = null;
		return Math.max(tickCount, appendCount);
	}

	private int acquireSourceSlot(int idx) {
		int newIdx = (idx + 1) % SOURCE_SLOT_COUNT;
		waitForSourceSlot(newIdx);
		return newIdx;
	}

	private void waitForSourceSlot(int idx) {
		long submitIndex = lastGraphicsSubmitIndex[idx];
		if (submitIndex == -1L) {
			return;
		}
		if (!((GlCommandEncoder) glDevice.createCommandEncoder()).awaitSubmit(submitIndex, Long.MAX_VALUE)) {
			throw new AssertionError();
		}
		lastGraphicsSubmitIndex[idx] = -1L;
	}

	private void waitForAllSourceSlots() {
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			waitForSourceSlot(i);
		}
	}

	private int extractAppendParticles(Vec3 prevGpuCamPos,
									   List<SingleQuadParticle> pending,
									   List<LayerBatch> batches) {
		int end = pending.size();
		int appendCount = Math.min(capacity, end);
		int vertexSize = inputFormat.getVertexSize();

		int pi = processingSrcIdx;
		int offsetRelativeToMap;
		if (isMapped()) {
			offsetRelativeToMap = capacity * vertexSize;
		} else {
			mappedBuffer = sources[pi].mapRange(capacity * vertexSize, appendCount * vertexSize, true);
			offsetRelativeToMap = 0;
			batches.clear();
			tickCount[pi] = 0;
		}
		final long bufferAddress = MemoryUtil.memAddress(mappedBuffer) + offsetRelativeToMap;

		Map<IParticleBatchKey, List<SingleQuadParticle>> layerMap = new Object2ReferenceOpenCustomHashMap<>(batches.size(), LayerBatch.KEY_STRATEGY);
		for (int i = end - appendCount; i < end; i++) {
			SingleQuadParticle p = pending.get(i);
			layerMap.computeIfAbsent(batchStrategy.batchKey(p), ignored -> new ReferenceArrayList<>()).add(p);
		}

		int baseCount = 0;
		int baseWrite = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, List<SingleQuadParticle>> entry : layerMap.entrySet()) {
				IParticleBatchKey key = entry.getKey();
				List<SingleQuadParticle> list = entry.getValue();
				LayerBatch batch = LayerBatch.find(batches, key);
				int layerAppend = list.size();
				if (batch == null) {
					batch = new LayerBatch(key);
					batches.add(batch);
				}
				batch.appendOffset = baseCount;
				batch.appendCount = layerAppend;
				particlePipeline.extractBatch(renderContext, list, batch, address, bufferAddress + baseWrite, prevGpuCamPos, true);
				baseWrite += layerAppend * vertexSize;
				baseCount += layerAppend;
			}
		}
		return offsetRelativeToMap;
	}

	@Override
	public void prepareBuffer() {
		if (isMapped()) {
			throw new IllegalStateException("Mapped buffer is not null");
		}
		int vertexSize = inputFormat.getVertexSize();
		// Map the full source buffer : tick uses [0, capacity), append uses [capacity, 2*capacity)
		mappedBuffer = sources[processingSrcIdx].map(2 * this.capacity * vertexSize);
	}

	@Override
	public boolean isMapped() {
		return mappedBuffer != null;
	}

	@Override
	public boolean isShouldSkip() {
		return shouldSkip;
	}

	@Override
	public <T extends Collection<SingleQuadParticle>> void tick(Vec3 camPos, Map<SingleQuadParticle.Layer, T> particles) {
		if (!isMapped()) {
			throw new IllegalStateException("Mapped buffer is null!");
		}
		int pi = processingSrcIdx;
		snapshotCamPos[pi] = camPos;

		long bufferAddress = MemoryUtil.memAddress(mappedBuffer);
		int vertexSize = inputFormat.getVertexSize();
		List<LayerBatch> batches = layerBatches[pi];
		batches.clear();

		int position = 0;
		int baseCount = 0;
		try (MemoryStack stack = MemStackUtil.stackPush()) {
			final long address = stack.nmalloc(vertexSize);
			for (Map.Entry<IParticleBatchKey, Collection<SingleQuadParticle>> entry : batchStrategy.groupParticles(particles).entrySet()) {
				Collection<SingleQuadParticle> collection = entry.getValue();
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
		this.tickCount[pi] = baseCount;

		// Clear to prepare pending list
		pendingAppends.clear();
	}

	@Override
	public void compute(Camera camera, float partialTicks) {
		if (reuseCondition != null && reuseCondition.matches(camera, partialTicks)) {
			return;
		}
		if (shouldSkip) {
			throw new IllegalStateException("Should skip rendering during this tick!");
		}
		ThreadUtil.assertOnMainThread();
		int usingIdx = renderSrcIdx;
		if (usingIdx < 0) {
			throw new IllegalStateException("No published source slot for GPU particle rendering");
		}

		List<LayerBatch> batches = layerBatches[usingIdx];
		if (particleLayout == null) {
			particleLayout = batchStrategy.buildGlLayout(batches, capacity);
		}

		IComputeReuseCondition condition = batchStrategy.prepareView(batches, camera, partialTicks);
		if (condition == null) {
			reuseCondition = null;
			return;
		}

		int prevProgram = glGetInteger(GL_CURRENT_PROGRAM);
		sources[usingIdx].bind();
		if (tf != 0) {
			Backends.glTf.glBindTransformFeedback(tf);
		}

		batchStrategy.prepareGlCompute(particlePipeline.getGlShader(renderContext), camera, partialTicks,
			snapshotCamPos[usingIdx], particleLayout.totalCount(), tf, target.vbo);

		GL11C.glEnable(GL30C.GL_RASTERIZER_DISCARD);
		Backends.glTf.glBeginTransformFeedback(GL11C.GL_POINTS);

		batchStrategy.drawGlCompute(camera.position(), batches, capacity);

		Backends.glTf.glEndTransformFeedback();
		GL11C.glDisable(GL30C.GL_RASTERIZER_DISCARD);
		ParticleVertexBuffer.unbind();

		if (tf != 0) {
			Backends.glTf.glBindTransformFeedback(0);
		}
		GL30C.glUseProgram(prevProgram);

		lastGraphicsSubmitIndex[usingIdx] = ((GlCommandEncoder) glDevice.createCommandEncoder()).currentSubmitIndex();
		reuseCondition = condition;
	}

	@Override
	public ParticleLayout awaitCompute() {
		if (shouldSkip || reuseCondition == null) {
			return null;
		}
		return particleLayout;
	}

	@Override
	public GpuBuffer getVertexBuffer() {
		return targetMoj;
	}

	@Override
	public IParticleBatchStrategy getBatchStrategy() {
		return batchStrategy;
	}

	@Override
	public void append(Vec3 camPos, SingleQuadParticle particle) {
		if (particle.isAlive() && IParticleRenderer.shouldRenderParticle((GpuParticleAddon) particle, camPos)) {
			pendingAppends.add(particle);
		}
	}

	@Override
	public int pendingAppendCount() {
		return pendingAppends.size();
	}

	@Override
	public void resize(int capacity, boolean preserveRendering) {
		if (!preserveRendering) {
			renderSrcIdx = -1;
			shouldSkip = true;
		}
		waitForAllSourceSlots();
		int oldLimit = this.capacity;
		this.capacity = capacity;
		int vertexSize = inputFormat.getVertexSize();
		int rawSize = 2 * capacity * vertexSize;
		int copyLimit = Math.min(oldLimit, capacity);
		boolean wasMapped = isMapped();
		int pendingTicks = wasMapped ? tickCount[processingSrcIdx] : 0;
		if (pendingTicks > 0) {
			sources[processingSrcIdx].flush(pendingTicks * vertexSize);
		}
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			ParticleVertexBuffer source = sources[i];
			if (source.isMapped()) {
				source.unmap();
			}
			if (source.getSize() == rawSize) {
				continue;
			}
			if (i == renderSrcIdx || (i == processingSrcIdx && pendingTicks > 0)) {
				long tickBytes = (long) Math.min(tickCount[i], copyLimit) * vertexSize;
				long appendBytes = (long) Math.min(LayerBatch.totalAppendCount(layerBatches[i]), copyLimit) * vertexSize;
				ParticleVertexBuffer replacement = new ParticleVertexBuffer(source.vao, source.getUsage());
				replacement.resize(rawSize);
				if (tickBytes > 0) {
					Backends.gl.glCopyBufferSubData(source.vbo, replacement.vbo, 0L, 0L, tickBytes);
				}
				if (appendBytes > 0) {
					Backends.gl.glCopyBufferSubData(source.vbo, replacement.vbo,
						(long) oldLimit * vertexSize, (long) capacity * vertexSize, appendBytes);
				}
				rebindSourceAttributes(source, replacement);
				sources[i] = replacement;
				source.delete(false, true);
			} else {
				source.resize(rawSize);
			}
		}
		mappedBuffer = wasMapped ? sources[processingSrcIdx].map(rawSize, pendingTicks == 0) : null;

		reuseCondition = null;
		particleLayout = null;
		int proceedSize = 2 * 4 * capacity * GpuParticlePipelines.IDENTITY_PARTICLE.getVertexSize();
		if (proceedSize != target.getSize()) {
			GlBuffer.MEMORY_POOL.free(target.vbo);
			target.resize(proceedSize);
			int newSize = target.getSize();
			targetMoj.size = newSize;
			GlBuffer.MEMORY_POOL.malloc(target.vbo, newSize);
		}

		if (tf != 0) {
			// Attach the whole target buffer once. Transform feedback object state is persistent,
			// so there is no need to re-bind a buffer range every frame.
			Backends.glTf.glBindTransformFeedbackBufferBase(tf, 0, target.vbo);
		}
	}

	private void rebindSourceAttributes(ParticleVertexBuffer oldSource, ParticleVertexBuffer replacement) {
		int boundVao = glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
		int boundVbo = glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
		GpuParticlePipelines.glBindAttr(inputFormat, replacement);
		GL30C.glBindVertexArray(boundVao);
		GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, boundVbo == oldSource.vbo ? replacement.vbo : boundVbo);
	}

	@Override
	public Collection<SingleQuadParticle.Layer> getComputeLayers() {
		List<LayerBatch> batches = renderSrcIdx >= 0 ? layerBatches[renderSrcIdx] : List.of();
		List<SingleQuadParticle.Layer> result = new ArrayList<>(batches.size());
		for (LayerBatch batch : batches) {
			result.add(batch.key.layer());
		}
		return result;
	}

	@Override
	public void close() {
		reset();
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			sources[i].delete();
		}
		targetMoj.close();
		target.delete(true, false);
		Backends.glTf.deleteTransformFeedback(tf);
	}

	@Override
	public void reset() {
		reset(false);
	}

	private void reset(boolean resetInputFormat) {
		waitForAllSourceSlots();
		if (resetInputFormat) {
			inputFormat = particlePipeline.getInputFormat();
		}
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			tickCount[i] = 0;
			snapshotCamPos[i] = Vec3.ZERO;
			layerBatches[i].clear();
			ParticleVertexBuffer source = sources[i];
			if (source.isMapped()) {
				source.unmap();
			}
			if (resetInputFormat) {
				source.resize(2 * capacity * inputFormat.getVertexSize());
				rebindSourceAttributes(source, source);
			}
		}
		pendingAppends.clear();
		shouldSkip = true;
		processingSrcIdx = 0;
		renderSrcIdx = -1;
		reuseCondition = null;
		particleLayout = null;
		mappedBuffer = null;
	}
}
