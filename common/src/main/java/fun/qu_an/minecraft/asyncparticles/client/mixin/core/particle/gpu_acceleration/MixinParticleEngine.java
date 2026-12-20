
package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

@Mixin(value = ParticleEngine.class, priority = 1500)
public abstract class MixinParticleEngine implements ParticleEngineAddon {
	@Shadow
	protected abstract void tickParticleList(Collection<? extends Particle> collection);

	@ModifyExpressionValue(method = "countParticles", at = @At(value = "INVOKE", target = "Ljava/util/stream/IntStream;sum()I"))
	private int modifyCount(int i) {
		return i + GpuParticleBehavior.getInstance().countGpuParticles();
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Queue;add(Ljava/lang/Object;)Z"))
	public boolean wrapAdd(Queue<?> instance, Object e, Operation<Boolean> original) {
		if (ConfigHelper.isGpuParticles() && AsyncTickBehavior.getInstance().isParticlePhase()
			&& e instanceof TextureSheetParticle tsp
			&& GpuParticleBehavior.getInstance().canRenderFast(tsp)) {
			GpuParticleBehavior.getInstance().onAddGpu(tsp);
			GpuParticleBehavior.getInstance().getGpuParticles().computeIfAbsent(tsp.getRenderType(),
				k -> ParticleHelper.newParticleQueue()).add(tsp);
		} else {
			original.call(instance, e);
		}
		return true;
	}

	@Inject(method = "tick",
		slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/ParticleEngine;particlesToAdd:Ljava/util/Queue;", ordinal = 0)),
		at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z", ordinal = 0))
	private void tickLastGpuStepBeforeAdd(CallbackInfo ci) {
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		if (!tickBehavior.isLastFrozenStep() || !tickBehavior.isParticlePhase() || !ConfigHelper.isGpuParticles()) {
			return;
		}
		// The last frozen step must tick existing particles first.
		for (Queue<TextureSheetParticle> queue : GpuParticleBehavior.getInstance().getGpuParticles().values()) {
			ParticleHelper.tickGpuParticles(() -> tickParticleList(queue));
		}
	}

	@Inject(method = "tick", order = 500, at = @At("TAIL"))
	private void tickTail(CallbackInfo ci) {
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		if (!ConfigHelper.isGpuParticles() || !tickBehavior.isParticlePhase()) {
			return;
		}
		if (tickBehavior.isLastFrozenStep()) {
			asyncparticles$publishLastGpuStep();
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
	private void asyncparticles$publishLastGpuStep() {
		AsyncTickBehavior.getInstance().getSyncGpuParticles().values()
			.forEach(sync -> sync.removeIf(p -> !p.isAlive()));
		GpuParticleBehavior gpu = GpuParticleBehavior.getInstance();
		int count = gpu.countGpuParticles();
		if (count == 0 && gpu.getRenderer() == null) {
			return;
		}
		IParticleRenderer renderer;
		try {
			gpu.setupNextTickRendering(count);
			renderer = gpu.getOrCreateRenderer();
			if (!renderer.isMapped()) {
				renderer.prepareBuffer();
			}
		} catch (MappingFailure e) {
			gpu.onMappingFailure(e);
			return;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		asyncparticles$tickRenderer(renderer);
		gpu.publishFrozenSnapshot();
	}

	@Unique
	private void asyncparticles$tickRenderer(IParticleRenderer renderer) {
		GpuParticleBehavior gpu = GpuParticleBehavior.getInstance();
		renderer.tick(gpu.getPerTickCameraPos(), gpu.getGpuParticles());
	}
}
