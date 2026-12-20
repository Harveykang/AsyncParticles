package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

@Mixin(value = ParticleEngine.class, priority = 500)
public abstract class MixinParticleEngine_Early {
	@Shadow
	protected abstract void tickParticleList(Collection<? extends Particle> collection);

	@Inject(method = "tick", at = @At("TAIL"))
	private void tickTail(CallbackInfo ci) {
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		if (!ConfigHelper.isGpuParticles() || !tickBehavior.isParticlePhase()) {
			return;
		}
		GpuParticleBehavior gpuParticleBehavior = GpuParticleBehavior.getInstance();
		int publishedCapacity = 0;
		boolean prepareRendering = tickBehavior.isTailTick();
		if (prepareRendering) {
			try {
				publishedCapacity = gpuParticleBehavior.flushBufferAndSwap();
			} catch (MappingFailure e) {
				gpuParticleBehavior.onMappingFailure(e);
				prepareRendering = false;
			}
		}
		boolean tickAsync = ConfigHelper.isAsyncParticleTick();
		TaskHelper taskHelper = tickBehavior.getTickTaskManager();
		Map<ParticleRenderType, Queue<TextureSheetParticle>> gpuParticles = gpuParticleBehavior.getGpuParticles();
		int sum = 0;
		for (Map.Entry<ParticleRenderType, Queue<TextureSheetParticle>> entry : gpuParticles.entrySet()) {
			Queue<TextureSheetParticle> queue = entry.getValue();
			int size = queue.size();
			if (size == 0) {
				continue;
			}
			sum += size;
			if (!tickAsync || tickBehavior.shouldSyncRenderType(entry.getKey().getClass())) {
				ParticleHelper.tickGpuParticles(() -> tickParticleList(queue));
			} else {
				Set<Particle> sync = tickBehavior.getSyncGpuParticles(entry.getKey());
				if (!sync.isEmpty()) {
					ParticleHelper.tickGpuParticles(() -> tickParticleList(sync));
				}
				taskHelper.addTask(() -> ParticleHelper.tickGpuParticles(() -> tickParticleList(queue)));
			}
		}
		if (tickAsync) {
			taskHelper.groupTasks(true);
		}
		if (!prepareRendering) {
			return;
		}
		IParticleRenderer renderer;
		try {
			int required = Math.max(publishedCapacity, sum);
			gpuParticleBehavior.setupNextTickRendering(required);
			if (required == 0) {
				return;
			}
			renderer = gpuParticleBehavior.getOrCreateRenderer();
			renderer.prepareBuffer();
		} catch (MappingFailure e) {
			gpuParticleBehavior.onMappingFailure(e);
			return;
		}
		if (!tickAsync && ConfigHelper.isTickRendererOnMainThread()) {
			asyncparticles$tickRenderer(renderer);
		} else {
			if (OpalLightEarlyCompat.AVAILABLE && sum != 0 && ConfigHelper.isOpalLightFixGpuCompat()) {
				OpalLightCompat.capture();
			}
			taskHelper.addTask(() -> asyncparticles$tickRenderer(renderer));
		}
	}

	@Unique
	private void asyncparticles$tickRenderer(IParticleRenderer renderer) {
		GpuParticleBehavior gpu = GpuParticleBehavior.getInstance();
		renderer.tick(gpu.getPerTickCameraPos(), gpu.getGpuParticles());
	}
}
