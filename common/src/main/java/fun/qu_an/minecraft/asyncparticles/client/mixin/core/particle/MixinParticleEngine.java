package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleGroupAddition;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.BusyWaitEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.TrackedParticleCountsMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.core.particles.ParticleLimit;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

@Mixin(value = ParticleEngine.class, priority = 500)
public class MixinParticleEngine implements ParticleEngineAddon {
	@Mutable
	@Shadow
	@Final
	private Object2IntOpenHashMap<ParticleLimit> trackedParticleCounts;
	@Mutable
	@Final
	@Shadow
	private Queue<Particle> particlesToAdd;
	@Mutable
	@Final
	@Shadow
	private Queue<TrackingEmitter> trackingEmitters;

	@Unique
	private BusyWaitEvictingQueue<Particle> asyncparticles$tickQueue;
	@Unique
	private BusyWaitEvictingQueue<Particle> asyncparticles$deferredQueue;

	@Override
	public void asyncparticles$switchToDeferredQueue() {
		particlesToAdd = asyncparticles$deferredQueue;
	}

	@Override
	public void asyncparticles$switchToTickQueue() {
		particlesToAdd = asyncparticles$tickQueue;
	}

	@Override
	public void asyncparticles$addDefers() {
		if (!asyncparticles$deferredQueue.isEmpty()) {
			try (var ignored = asyncparticles$tickQueue.lock();
				 var ignored1 = asyncparticles$deferredQueue.lock()) {
				asyncparticles$tickQueue.addAll(asyncparticles$deferredQueue);
				asyncparticles$deferredQueue.clear();
			}
		}
	}

	@Override
	public void asyncparticles$discardParticlesToAdd() {
		Queue<Particle> pending = particlesToAdd;
		try {
			if (!asyncparticles$tickQueue.isEmpty()) {
				particlesToAdd = asyncparticles$deferredQueue;
				asyncparticles$drain(asyncparticles$tickQueue);
			}
			if (!asyncparticles$deferredQueue.isEmpty()) {
				particlesToAdd = asyncparticles$tickQueue;
				asyncparticles$drain(asyncparticles$deferredQueue);
			}
		} finally {
			particlesToAdd = pending;
		}
	}

	@Override
	public void asyncparticles$removeParticleIf(Predicate<Particle> predicate) {
		ReferenceArrayList<Particle> list = new ReferenceArrayList<>();
		ParticleEngine engine = (ParticleEngine) (Object) this;
		Predicate<Particle> collected = predicate.and(list::add);

		engine.trackingEmitters.removeIf(collected);

		for (ParticleGroup<?> group : engine.particles.values()) {
			// Both group queues already decrement particle counts in onEvict.
			group.particles.removeIf(predicate);
			Set<Particle> sync = ((ParticleGroupAddition) group).asyncparticles$getSyncParticles(false);
			if (sync != null) {
				sync.removeIf(predicate);
			}
			if (group instanceof GpuParticleGroup gpuGroup) {
				gpuGroup.asyncparticles$getGpuParticles().removeIf(predicate);
				Set<Particle> syncGpu = gpuGroup.asyncparticles$getSyncParticles(true);
				if (syncGpu != null) {
					syncGpu.removeIf(predicate);
				}
			}
		}

		asyncparticles$tickQueue.removeIf(collected);
		asyncparticles$deferredQueue.removeIf(collected);

		list.forEach(particle -> {
			if (particle instanceof TrackingEmitter) {
				ParticleHelper.onClearParticle(particle);
			} else {
				ParticleHelper.onDiscardToAdd(engine, particle);
			}
		});
	}

	@Unique
	private void asyncparticles$drain(BusyWaitEvictingQueue<Particle> queue) {
		try (var ignored = queue.lock()) {
			Particle particle;
			while ((particle = queue.pollNoLock()) != null) {
				ParticleHelper.onDiscardToAdd((ParticleEngine) (Object) this, particle);
			}
		}
	}

	@Inject(method = "<init>", order = 9000, at = @At(value = "RETURN"))
	public void initTail(CallbackInfo ci) {
		trackedParticleCounts = new TrackedParticleCountsMap();
		asyncparticles$tickQueue = ParticleHelper.newBusyWaitParticleQueue(AsyncParticlesConfig.MIN_PARTICLE_LIMIT);
		asyncparticles$deferredQueue = ParticleHelper.newBusyWaitParticleQueue(AsyncParticlesConfig.MIN_PARTICLE_LIMIT);
		particlesToAdd = asyncparticles$tickQueue;
		trackingEmitters = BusyWaitEvictingQueue.newInstance(AsyncParticlesConfig.MIN_PARTICLE_LIMIT / 4, ConfigHelper.getParticleLimit(), ParticleHelper::onEvict);
	}

	@Inject(method = "clearParticles", at = @At("HEAD"), order = 1500)
	public void onClearParticles(CallbackInfo ci) {
		ParticleHelper.onClearParticles((ParticleEngine) (Object) this);
		trackingEmitters = BusyWaitEvictingQueue.newInstance(AsyncParticlesConfig.MIN_PARTICLE_LIMIT / 4, ConfigHelper.getParticleLimit(), ParticleHelper::onEvict);
	}
}
