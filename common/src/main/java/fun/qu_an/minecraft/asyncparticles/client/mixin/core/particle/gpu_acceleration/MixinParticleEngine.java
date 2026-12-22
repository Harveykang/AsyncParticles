
package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.*;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Set;

@Mixin(value = ParticleEngine.class, priority = 1500)
public abstract class MixinParticleEngine implements ParticleEngineAddon {
	@Shadow
	@Final
	public Map<ParticleRenderType, ParticleGroup<?>> particles;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleGroup;add(Lnet/minecraft/client/particle/Particle;)V"))
	public void wrapAdd(ParticleGroup<?> group,
	                    Particle particle,
	                    Operation<Void> original) {
		if (ConfigHelper.isGpuParticles() && AsyncTickBehavior.getInstance().isParticlePhase()
			&& group instanceof GpuParticleGroup gpuParticleGroup
			&& particle instanceof SingleQuadParticle sqp
			&& GpuParticleBehavior.getInstance().canRenderFast(sqp)) {
			GpuParticleBehavior.getInstance().onAddGpu(sqp);
			gpuParticleGroup.asyncparticles$getGpuParticles().add(sqp);
		} else {
			original.call(group, particle);
		}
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
		for (ParticleGroup<?> group : particles.values()) {
			if (group instanceof GpuParticleGroup gpuGroup && !gpuGroup.asyncparticles$getGpuParticles().isEmpty()) {
				gpuGroup.asyncparticles$tickParticles(true);
				gpuGroup.asyncparticles$removeDeadGpuParticles();
				Set<Particle> sync = gpuGroup.asyncparticles$getSyncParticles(true);
				if (sync != null) {
					sync.removeIf(p -> !p.isAlive());
				}
			}
		}
	}

	@Inject(method = "tick", order = 500, at = @At("TAIL"))
	private void tickTail(CallbackInfo ci) {
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		if (!ConfigHelper.isGpuParticles() || !tickBehavior.isParticlePhase()) {
			return;
		}
		GpuParticleBehavior gpuParticleBehavior = GpuParticleBehavior.getInstance();
		if (tickBehavior.isLastFrozenStep()) {
			gpuParticleBehavior.publishGpuSnapshot(particles);
			return;
		}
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
		int sum = 0;
		for (ParticleGroup<?> group : particles.values()) {
			if (group instanceof GpuParticleGroup gpuGroup) {
				int size = gpuGroup.asyncparticles$getGpuParticles().size();
				if (size == 0) {
					continue;
				}
				sum += size;
				if (!tickAsync) {
					gpuGroup.asyncparticles$tickParticles(true);
					gpuGroup.asyncparticles$removeDeadGpuParticles();
				} else if (gpuGroup.asyncparticles$canTickAsync()) {
					gpuGroup.asyncparticles$tickSyncParticles(true);
					taskHelper.addTask(() -> gpuGroup.asyncparticles$tickParticles(true));
				} else {
					gpuGroup.asyncparticles$tickParticles(true);
				}
			}
		}
		if (tickAsync) {
			taskHelper.groupTasks(true);
		}
		if (!prepareRendering) {
			return;
		}
		try {
			int required = Math.max(publishedCapacity, sum);
			gpuParticleBehavior.setupNextTickRendering(required);
			if (required == 0) {
				return;
			}
			gpuParticleBehavior.getOrCreateRenderer().prepareBuffer();
		} catch (MappingFailure e) {
			gpuParticleBehavior.onMappingFailure(e);
			return;
		}
		if (!tickAsync && ConfigHelper.isTickRendererOnMainThread()) {
			gpuParticleBehavior.tickRenderer(particles);
		} else {
			taskHelper.addTask(() -> gpuParticleBehavior.tickRenderer(particles));
		}
	}
}
