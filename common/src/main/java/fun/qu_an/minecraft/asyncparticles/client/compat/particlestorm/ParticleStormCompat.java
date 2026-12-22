package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleGroupRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleBufferCapacity;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.GlTfParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeStorage;
import org.mesdag.particlestorm.api.IMolangParticleInstance;
import org.mesdag.particlestorm.particle.EmitterPreset;
import org.mesdag.particlestorm.particle.MolangParticleEngine;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import org.mesdag.particlestorm.particle.ParticleEmitter;

import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

public class ParticleStormCompat {
	private static final int MIN_CAPACITY = 256;
	private static IParticleRenderer renderer;
	private static GpuParticleGroupRenderer groupRenderer;
	private static int capacity;
	static int generation;
	private static boolean snapshotReady;
	static String lastGpuComputeShader = "none";

	public static void afterTick(ParticleGroup<?> group, Camera camera) {
		ThreadUtil.assertOnMainThread();
		generation++;
		snapshotReady = false;
		if (!(group instanceof QuadParticleGroup quads) || quads.particles.isEmpty()) {
			resizeBuffers(0);
			return;
		}

		ClientLevel level = Minecraft.getInstance().level;
		Map<SingleQuadParticle.Layer, List<SingleQuadParticle>> snapshot = new Reference2ReferenceOpenHashMap<>();
		int required = 0;
		for (SingleQuadParticle particle : quads.particles) {
			if (!(particle instanceof IMolangParticleInstance molang) || !particle.isAlive()
				|| (!ImmPtlEarlyCompat.AVAILABLE && molang.getLevel() != level) || !supportedParticle(molang)) {
				continue;
			}
			ParticleStormParticle storm = (ParticleStormParticle) molang;
			SingleQuadParticle.Layer layer = storm.asyncparticles$getLayer();
			if (!GpuParticlePipelines.isParticleFormat(layer.pipeline().getVertexFormat())) {
				continue;
			}
			snapshot.computeIfAbsent(layer, ignored -> new ReferenceArrayList<>()).add(particle);
			storm.asyncparticles$setGpuGeneration(generation);
			required++;
		}

		try {
			resizeBuffers(required);
			if (required == 0) {
				return;
			}
			renderer.prepareBuffer();
			renderer.tick(camera.position(), snapshot);
			renderer.flushBufferAndSwap(camera.position());
			snapshotReady = true;
		} catch (MappingFailure failure) {
			IParticleRenderer failed = renderer;
			renderer = null;
			groupRenderer = null;
			capacity = 0;
			generation++;
			snapshotReady = false;
			lastGpuComputeShader = "none";
			Diagnostic.onGpuMappingFailure(failure, failed);
		}
	}

	private static void resizeBuffers(int required) {
		int nextCapacity = ParticleBufferCapacity.next(capacity, required, MIN_CAPACITY);
		if (nextCapacity == capacity) {
			return;
		}
		if (renderer == null) {
			nextCapacity = Math.max(MIN_CAPACITY, nextCapacity);
			ParticleStormPipeline pipeline = new ParticleStormPipeline();
			renderer = Backends.isVk()
				? new VkCompParticleRenderer<>(nextCapacity, pipeline)
				: new GlTfParticleRenderer<>(nextCapacity, pipeline);
			groupRenderer = new GpuParticleGroupRenderer(renderer);
		} else {
			renderer.resize(nextCapacity, false);
		}
		capacity = nextCapacity;
	}

	private static boolean supportedParticle(IMolangParticleInstance particle) {
		if (!MolangParticleInstance.class.equals(particle.getClass()) || ((Particle) particle).getGroup() != ParticleRenderType.SINGLE_QUADS) {
			return false;
		}
		ParticleEmitter emitter = particle.getEmitter();
		if (emitter == null) {
			return false;
		}
		EmitterPreset preset = emitter.getPreset();
		if (!preset.localPosition && !preset.localRotation) {
			return true;
		}
		return !emitter.isLocalSpace() && emitter.getAttached() == null;
	}

	public static boolean isGpuParticle(int particleGeneration) {
		return particleGeneration == generation && snapshotReady;
	}

	public static void submit(SubmitNodeStorage storage) {
		if (hasGpuParticles() && ConfigHelper.isParticleStormGpuRendering()) {
			storage.submitParticleGroup(groupRenderer);
		}
	}

	public static boolean hasGpuParticles() {
		return snapshotReady && !renderer.isShouldSkip();
	}

	public static void beginFrame(float partialTick) {
		if (renderer == null) {
			return;
		}
		if (ConfigHelper.isParticleStormGpuRendering()) {
			renderer.beginFrame(partialTick);
		} else if (snapshotReady) {
			release();
		}
	}

	public static void compute(Camera camera, float partialTick) {
		if (hasGpuParticles()) {
			renderer.compute(camera, partialTick);
		}
	}

	public static String debugInfo() {
		ParticleEngine engine = Minecraft.getInstance().particleEngine;
		int pending = (int) engine.particlesToAdd.stream().filter(IMolangParticleInstance.class::isInstance).count();

		int total = 0;
		int selected = 0;
		StringJoiner queues = new StringJoiner(", ", "[", "]");
		for (Map.Entry<ParticleRenderType, ParticleGroup<?>> entry : engine.particles.entrySet()) {
			int size = 0;
			int gpu = 0;
			for (Particle particle : entry.getValue().particles) {
				if (particle instanceof IMolangParticleInstance) {
					size++;
					if (particle instanceof ParticleStormParticle storm && isGpuParticle(storm.asyncparticles$getGpuGeneration())) {
						gpu++;
					}
				}
			}
			if (size > 0) {
				total += size;
				selected += gpu;
				queues.add("%s: %d (GPU: %d, CPU: %d)".formatted(entry.getKey(), size, gpu, size - gpu));
			}
		}

		return """
			ParticleStorm particles: %d, pending: %d, emitters: %d,
			ParticleStorm GPU-selected particles: %d, GPU buffer capacity: %d,
			ParticleStorm last GPU compute shader: %s,
			ParticleStorm queues (render type, size, path): %s""".formatted(
			total, pending, MolangParticleEngine.INSTANCE.totalEmitterCount(), selected, capacity, lastGpuComputeShader, queues);
	}

	public static void release() {
		if (!ThreadUtil.isOnMainThread()) {
			ThreadUtil.enqueueClientTask(ParticleStormCompat::release);
			return;
		}
		generation++;
		snapshotReady = false;
		lastGpuComputeShader = "none";
		if (groupRenderer != null) {
			groupRenderer.clear();
		}
		resizeBuffers(0);
	}

	public static void onClearParticles() {
		if (!ConfigHelper.isParticleStormGpuRendering()) {
			close();
			return;
		}
		release();
		if (renderer != null) {
			renderer.reset();
		}
	}

	public static void close() {
		if (renderer != null) {
			renderer.close();
			renderer = null;
			groupRenderer = null;
		}
		capacity = 0;
		generation++;
		snapshotReady = false;
		lastGpuComputeShader = "none";
	}
}
