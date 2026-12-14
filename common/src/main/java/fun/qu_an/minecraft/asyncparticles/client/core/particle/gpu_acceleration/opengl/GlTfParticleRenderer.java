package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.*;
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
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.*;

import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL20C.GL_CURRENT_PROGRAM;

public class GlTfParticleRenderer<C> implements IParticleRenderer {
	private static final int SOURCE_SLOT_COUNT = 3;
	private final IGlParticlePipeline<C> particlePipeline;
	private final C pipelineState;
	private final ParticleVertexFormat inputFormat;
	private final ParticleVertexBuffer[] sources = new ParticleVertexBuffer[SOURCE_SLOT_COUNT];
	private ByteBuffer mappedBuffer;
	private int processingSrcIdx = 0;
	private int renderSrcIdx = -1;
	private int capacity;

	// tick: ordered layer batches
	@SuppressWarnings("unchecked")
	private final List<LayerBatch>[] layerBatches = new List[SOURCE_SLOT_COUNT];
	private final int[] tickCount = new int[SOURCE_SLOT_COUNT];

	// append: temporarily stored particles
	private final List<TextureSheetParticle> pendingAppends = new ReferenceArrayList<>();

	private final Vec3[] camPositions = new Vec3[SOURCE_SLOT_COUNT];

	private final ParticleVertexBuffer target;
	private final int tf;

	private boolean shouldSkip = true;
	private IComputeReuseCondition reuseCondition;
	private ParticleLayout particleLayout;

	public GlTfParticleRenderer(int capacity, IGlParticlePipeline<C> particlePipeline) {
		this.particlePipeline = particlePipeline;
		this.inputFormat = particlePipeline.getInputFormat();
		this.pipelineState = particlePipeline.createGlState();
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			sources[i] = new ParticleVertexBuffer(GL15C.GL_DYNAMIC_DRAW);
			sources[i].bind();
			inputFormat.glSetupBufferState(); // attributes
			layerBatches[i] = new ReferenceArrayList<>();
			tickCount[i] = 0;
			camPositions[i] = Vec3.ZERO;
		}

		target = new ParticleVertexBuffer(GL15C.GL_STREAM_COPY);
		target.bind();
		ParticleVertexFormats.IDENTITY_PARTICLE.glSetupBufferState(); // attributes
		ParticleVertexBuffer.unbind();

		tf = Backends.glTf.genTransformFeedback();

		resize(capacity);
	}

	@Override
	public void beginFrame(float deltaPartialTick) {
		reuseCondition = null;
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
				camPositions[pi] = prevGpuCamPos;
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

		particleLayout = null;
		return Math.max(tickCount, appendCount);
	}

	private int acquireSourceSlot(int idx) {
		return (idx + 1) % SOURCE_SLOT_COUNT;
	}

	private int extractAppendParticles(Vec3 prevGpuCamPos,
									   List<TextureSheetParticle> pending,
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

		Map<IParticleBatchKey, List<TextureSheetParticle>> layerMap = new Object2ReferenceOpenHashMap<>(batches.size());
		for (int i = end - appendCount; i < end; i++) {
			TextureSheetParticle p = pending.get(i);
			layerMap.computeIfAbsent(particlePipeline.batchKey(p), ignored -> new ReferenceArrayList<>()).add(p);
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
					batch = particlePipeline.createBatch(key, prevGpuCamPos);
					batches.add(batch);
				}
				batch.appendOffset = baseCount;
				batch.appendCount = layerAppend;
				particlePipeline.extractBatch(pipelineState, list, batch, address, bufferAddress + baseWrite, prevGpuCamPos, true);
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
		// Map the full source buffer : tick uses [0, particleLimit), append uses [particleLimit, 2*particleLimit)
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
	public <T extends Collection<TextureSheetParticle>> void tick(Vec3 camPos, Map<ParticleRenderType, T> particles) {
		if (!isMapped()) {
			throw new IllegalStateException("Mapped buffer is null!");
		}
		int pi = processingSrcIdx;
		camPositions[pi] = camPos;

		final long bufferAddress = MemoryUtil.memAddress(mappedBuffer);
		final int vertexSize = inputFormat.getVertexSize();

		List<LayerBatch> batches = layerBatches[pi];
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
		this.tickCount[pi] = baseCount;

		// Clear to prepare pending list
		pendingAppends.clear();
	}

	@Override
	public void append(Vec3 camPos, TextureSheetParticle particle) {
		if (particle.isAlive() && IParticleRenderer.shouldRenderParticle(((GpuParticleAddon) particle), camPos)) {
			pendingAppends.add(particle);
		}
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
		if (particleLayout == null) {
			particleLayout = particlePipeline.buildGlLayout(pipelineState, layerBatches[usingIdx], capacity);
		}
		IComputeReuseCondition condition = particlePipeline.prepareView(pipelineState, layerBatches[usingIdx], camera, partialTicks);
		if (condition == null) {
			reuseCondition = null;
			return;
		}

		BufferUploader.invalidate();
		int prevProgram = glGetInteger(GL_CURRENT_PROGRAM);
		sources[usingIdx].bind();
		if (tf != 0) {
			Backends.glTf.glBindTransformFeedback(tf);
		}
		particlePipeline.prepareGlCompute(pipelineState, camera, partialTicks, camPositions[usingIdx], particleLayout.totalCount(), tf, target.vbo);

		GL11C.glEnable(GL30C.GL_RASTERIZER_DISCARD);
		Backends.glTf.glBeginTransformFeedback(GL11C.GL_POINTS);
		particlePipeline.drawGlCompute(pipelineState, camera, partialTicks, camPositions[usingIdx], layerBatches[usingIdx], capacity);
		Backends.glTf.glEndTransformFeedback();
		GL11C.glDisable(GL30C.GL_RASTERIZER_DISCARD);
		ParticleVertexBuffer.unbind();

		if (tf != 0) {
			Backends.glTf.glBindTransformFeedback(0);
		}
		GL30C.glUseProgram(prevProgram);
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
	public void render(ParticleRenderType renderType) {
		if (particleLayout == null || reuseCondition == null) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		ParticleLayout.Slice slice = particleLayout.slices().get(particlePipeline.renderKey(renderType));
		if (slice == null) {
			return;
		}
		BufferUploader.invalidate();

		target.bind();

		ShaderInstance shader = RenderSystem.getShader();
		Objects.requireNonNull(shader);

		IParticleRenderer.prepareShader(shader);

		shader.apply();

		RenderSystem.AutoStorageIndexBuffer autoStorageIndexBuffer = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		int indexCount = slice.indexCount();
		autoStorageIndexBuffer.bind(indexCount);
		int vertexOffset = slice.vertexOffset();
		int vertexCount = slice.vertexCount();
		GL32C.glDrawRangeElementsBaseVertex(
			VertexFormat.Mode.QUADS.asGLMode,
			0,
			vertexCount - 1,
			slice.indexCount(),
			autoStorageIndexBuffer.type().asGLType,
			0L,
			vertexOffset
		);
		shader.clear();

		ParticleVertexBuffer.unbind();
	}

	@Override
	public void resize(int capacity, boolean preserveRendering) {
		if (!preserveRendering) {
			renderSrcIdx = -1;
			shouldSkip = true;
		}
		resize(capacity);
	}

	@Override
	public void resize(int capacity) {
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

		int proceedSize = 2 * 4 * capacity * ParticleVertexFormats.IDENTITY_PARTICLE.getVertexSize();
		if (proceedSize != target.getSize()) {
			target.resize(proceedSize);
		}

		particleLayout = null;
		reuseCondition = null;
		if (tf != 0) {
			// Attach the whole target buffer once. Transform feedback object state is persistent,
			// so there is no need to re-bind a buffer range every frame.
			Backends.glTf.glBindTransformFeedbackBufferBase(tf, 0, target.vbo);
		}
	}

	private void rebindSourceAttributes(ParticleVertexBuffer oldSource, ParticleVertexBuffer replacement) {
		int boundVao = glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
		int boundVbo = glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
		replacement.bind();
		inputFormat.glSetupBufferState();
		GL30C.glBindVertexArray(boundVao);
		GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, boundVbo == oldSource.vbo ? replacement.vbo : boundVbo);
	}

	@Override
	public Collection<ParticleRenderType> getComputeLayers() {
		if (renderSrcIdx < 0) {
			return List.of();
		}
		List<LayerBatch> batches = layerBatches[renderSrcIdx];
		List<ParticleRenderType> result = new ObjectArrayList<>(batches.size());
		for (LayerBatch b : batches) {
			result.add(b.key.layer());
		}
		return result;
	}

	@Override
	public void close() {
		reset();
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			sources[i].delete();
		}
		target.delete();
		Backends.glTf.deleteTransformFeedback(tf);
	}

	@Override
	public int pendingAppendCount() {
		return pendingAppends.size();
	}

	@Override
	public void reset() {
		for (int i = 0; i < SOURCE_SLOT_COUNT; i++) {
			tickCount[i] = 0;
			camPositions[i] = Vec3.ZERO;
			layerBatches[i].clear();
			if (sources[i].isMapped()) {
				sources[i].unmap();
			}
		}
		pendingAppends.clear();
		shouldSkip = true;
		processingSrcIdx = 0;
		renderSrcIdx = -1;
		particleLayout = null;
		reuseCondition = null;
		mappedBuffer = null;
	}
}
