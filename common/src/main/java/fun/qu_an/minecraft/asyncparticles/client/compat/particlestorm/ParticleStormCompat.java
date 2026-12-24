package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.config.ComputeExecutionStage;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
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
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.vulkan.VRenderSystem;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11C;
import org.mesdag.particlestorm.PSGameClient;
import org.mesdag.particlestorm.api.IMolangParticleInstance;
import org.mesdag.particlestorm.particle.EmitterPreset;
import org.mesdag.particlestorm.particle.MolangParticleEngine;
import org.mesdag.particlestorm.particle.MolangParticleInstance;
import org.mesdag.particlestorm.particle.ParticleEmitter;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.StringJoiner;

public class ParticleStormCompat {
	private static final int MIN_CAPACITY = 256;
	private static IParticleRenderer renderer;
	private static int capacity;
	static int generation;
	private static ClientLevel sourceLevel;
	static String lastGpuComputeShader = "none";
	private static final Map<ParticleRenderType, List<IMolangParticleInstance>> CPU_PARTICLES = new Reference2ReferenceOpenHashMap<>();

	public static void afterTick(Map<ParticleRenderType, Queue<IMolangParticleInstance>> particles, Camera camera) {
		ThreadUtil.assertOnMainThread();
		generation++;
		sourceLevel = Minecraft.getInstance().level;
		CPU_PARTICLES.clear();

		Map<ParticleRenderType, List<TextureSheetParticle>> snapshot = new Reference2ReferenceOpenHashMap<>();
		int required = 0;
		for (Map.Entry<ParticleRenderType, Queue<IMolangParticleInstance>> entry : particles.entrySet()) {
			ParticleRenderType type = entry.getKey();
			Queue<IMolangParticleInstance> queue = entry.getValue();
			if (!supportedMaterial(type) || queue.isEmpty()) {
				continue;
			}

			List<TextureSheetParticle> gpuParticles = null;
			List<IMolangParticleInstance> cpuParticles = null;
			for (IMolangParticleInstance particle : queue) {
				if (particle.getLevel() == sourceLevel && supportedParticle(particle)) {
					if (gpuParticles == null) {
						gpuParticles = new ReferenceArrayList<>(queue.size());
					}
					gpuParticles.add((TextureSheetParticle) particle);
				} else {
					if (cpuParticles == null) {
						cpuParticles = new ReferenceArrayList<>();
					}
					cpuParticles.add(particle);
				}
			}
			if (gpuParticles != null) {
				snapshot.put(type, gpuParticles);
				CPU_PARTICLES.put(type, cpuParticles == null ? Collections.emptyList() : cpuParticles);
				required += gpuParticles.size();
			}
		}

		try {
			resizeBuffers(required);
			if (required == 0) {
				sourceLevel = null;
				return;
			}
			renderer.prepareBuffer();
			renderer.tick(camera.getPosition(), snapshot);
			renderer.flushBufferAndSwap(camera.getPosition());
		} catch (MappingFailure e) {
			IParticleRenderer failed = renderer;
			renderer = null;
			capacity = 0;
			generation++;
			sourceLevel = null;
			lastGpuComputeShader = "none";
			CPU_PARTICLES.clear();
			Diagnostic.onGpuMappingFailure(e, failed);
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
		} else {
			renderer.resize(nextCapacity, false);
		}
		capacity = nextCapacity;
	}

	private static boolean supportedParticle(IMolangParticleInstance particle) {
		if (particle.getClass() != MolangParticleInstance.class) {
			return false;
		}
		ParticleEmitter emitter = particle.getEmitter();
		if (emitter == null) {
			return false;
		}
		EmitterPreset preset = emitter.getPreset();
		// An attachment/matrix alone does not transform particles (e.g. TerraCurio's infinite_glow).
		if (!preset.localPosition && !preset.localRotation) {
			return true;
		}
		// Keep active or not-yet-initialized render-time attachment transforms on the CPU.
		return !emitter.isLocalSpace() && emitter.getAttached() == null;
	}

	private static boolean supportedMaterial(ParticleRenderType type) {
		return type == ParticleRenderType.PARTICLE_SHEET_OPAQUE || type == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT
			|| type == ParticleRenderType.PARTICLE_SHEET_LIT || type == ParticleRenderType.TERRAIN_SHEET
			|| type == PSGameClient.PARTICLE_ADD || type == PSGameClient.PARTICLE_BLEND;
	}

	public static void beginFrame(float partialTick) {
		if (renderer != null) {
			renderer.beginFrame(partialTick);
		}
	}

	public static boolean hasGpuParticles() {
		return renderer != null && !renderer.isShouldSkip()
			&& sourceLevel != null && sourceLevel == Minecraft.getInstance().level;
	}

	public static void compute(Camera camera, float partialTick) {
		if (ConfigHelper.isParticleStormGpuRendering() && hasGpuParticles()) {
			renderer.compute(camera, partialTick);
		}
	}

	public static String debugInfo() {
		ParticleStormEngineAddon engine = (ParticleStormEngineAddon) (Object) MolangParticleEngine.INSTANCE;
		boolean enabled = ConfigHelper.isParticleStormGpuRendering();
		int total = 0;
		int selected = 0;
		StringJoiner queues = new StringJoiner(", ", "[", "]");
		for (Map.Entry<ParticleRenderType, Queue<IMolangParticleInstance>> entry : engine.asyncparticles$getGroupedParticles().entrySet()) {
			int size = entry.getValue().size();
			if (size > 0) {
				List<IMolangParticleInstance> cpu = enabled ? CPU_PARTICLES.get(entry.getKey()) : null;
				int gpu = cpu == null ? 0 : Math.max(0, size - cpu.size());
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
			total, engine.asyncparticles$getParticlesToAdd().size(), MolangParticleEngine.INSTANCE.totalEmitterCount(),
			selected, capacity, lastGpuComputeShader, queues);
	}

	public static @Nullable Iterator<IMolangParticleInstance> render(ParticleRenderType type, Camera camera, float partialTick) {
		List<IMolangParticleInstance> cpu = CPU_PARTICLES.get(type);
		if (cpu == null || !ConfigHelper.isParticleStormGpuRendering() || !hasGpuParticles()
			|| RenderSystem.getShader() == null
			|| RenderSystem.getShader().getVertexFormat() != DefaultVertexFormat.PARTICLE) {
			return null;
		}
		if (ConfigHelper.getComputeExecutionStage() == ComputeExecutionStage.PARTICLE_RENDERING) {
			renderer.compute(camera, partialTick);
		}
		if (renderer.awaitCompute() == null) {
			return null;
		}
		drawBatch(type);
		return cpu.iterator();
	}

	public static void renderDepth(ParticleRenderType type) {
		ShaderInstance colorShader = RenderSystem.getShader();
		RenderSystem.depthMask(true);
		RenderSystem.colorMask(false, false, false, false);
		try {
			RenderSystem.setShader(GameRenderer::getParticleShader);
			drawBatch(type);
		} finally {
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.setShader(() -> colorShader);
		}
	}

	private static void drawBatch(ParticleRenderType type) {
		// Double-sided billboards.
		boolean cull = Backends.isVk() ? VRenderSystem.cull : GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
		if (cull) {
			RenderSystem.disableCull();
		}
		try {
			renderer.render(type);
		} finally {
			if (cull) {
				RenderSystem.enableCull();
			}
		}
	}

	public static void release() {
		if (!ThreadUtil.isOnMainThread()) {
			ThreadUtil.enqueueClientTask(ParticleStormCompat::release);
			return;
		}
		generation++;
		sourceLevel = null;
		lastGpuComputeShader = "none";
		CPU_PARTICLES.clear();
		resizeBuffers(0);
	}

	public static void close() {
		if (renderer != null) {
			renderer.close();
			renderer = null;
		}
		capacity = 0;
		generation++;
		sourceLevel = null;
		lastGpuComputeShader = "none";
		CPU_PARTICLES.clear();
	}
}
