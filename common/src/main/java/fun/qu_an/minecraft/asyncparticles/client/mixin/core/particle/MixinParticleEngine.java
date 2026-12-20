package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.BusyWaitEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IterationSafeEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.TrackedParticleCountsMap;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.core.particles.ParticleGroup;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;
import java.util.function.Predicate;

@Mixin(value = ParticleEngine.class, priority = 500)
public abstract class MixinParticleEngine implements ParticleEngineAddon {
	@Shadow
	public Queue<Particle> particlesToAdd;
	@Shadow
	public Queue<TrackingEmitter> trackingEmitters;
	@Mutable
	@Shadow
	@Final
	private Object2IntOpenHashMap<ParticleGroup> trackedParticleCounts;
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
		BusyWaitEvictingQueue<Particle> pending = particlesToAdd == asyncparticles$tickQueue
			? asyncparticles$tickQueue : asyncparticles$deferredQueue;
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

		trackingEmitters.removeIf(collected);
		engine.particles.values().forEach(queue -> queue.removeIf(collected));
		if (engine == Minecraft.getInstance().particleEngine) {
			GpuParticleBehavior.getInstance().getGpuParticles().values().forEach(queue -> queue.removeIf(collected));
			AsyncTickBehavior.getInstance().removeSyncParticlesIf(predicate);
		}
		asyncparticles$tickQueue.removeIf(collected);
		asyncparticles$deferredQueue.removeIf(collected);

		list.forEach(particle -> {
			if (particle instanceof TrackingEmitter) {
				ParticleHelper.removeIfAliveIgnoreExceptions(particle);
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
		asyncparticles$tickQueue = new BusyWaitEvictingQueue<>(AsyncParticlesConfig.MIN_PARTICLE_LIMIT, IterationSafeEvictingQueue.MAX_CAPACITY);
		asyncparticles$deferredQueue = new BusyWaitEvictingQueue<>(AsyncParticlesConfig.MIN_PARTICLE_LIMIT, IterationSafeEvictingQueue.MAX_CAPACITY);
		trackingEmitters = BusyWaitEvictingQueue.newInstance(AsyncParticlesConfig.MIN_PARTICLE_LIMIT / 4,
			ConfigHelper.getParticleLimit(), ParticleHelper::onEvict);
		particlesToAdd = asyncparticles$tickQueue;
	}

	@Inject(method = "add", at = @At(value = "INVOKE", target = "Ljava/util/Queue;add(Ljava/lang/Object;)Z"))
	public void onAdd(Particle particle, CallbackInfo ci) {
		if (!ModListHelper.SABLE_LOADED) {
			ParticleHelper.doFirstRefresh(particle);
		}
	}

	@Inject(method = "add", at = @At("TAIL"), order = 1500)
	private void onAddAfterSubLevelTransform(Particle particle, CallbackInfo ci) {
		if (ModListHelper.SABLE_LOADED) {
			ParticleHelper.doFirstRefresh(particle);
		}
	}

	@Inject(method = "clearParticles", at = @At("HEAD"))
	public void onClearParticles(CallbackInfo ci) {
		ParticleHelper.clearParticles((ParticleEngine) (Object) this);
	}
}
