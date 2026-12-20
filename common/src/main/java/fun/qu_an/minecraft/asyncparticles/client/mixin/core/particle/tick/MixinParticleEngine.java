package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.tick;

import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.addon.LightCachedParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.TickParticleRecursiveAction;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.BusyWaitEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.Utils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.*;
import java.util.function.BiConsumer;

@Mixin(value = ParticleEngine.class, priority = 500)
public abstract class MixinParticleEngine implements ParticleEngineAddon {
	@Shadow
	public Queue<Particle> particlesToAdd;
	@Shadow
	public Map<ParticleRenderType, Queue<Particle>> particles;
	@Shadow
	public Queue<TrackingEmitter> trackingEmitters;

	@Shadow
	public abstract void tickParticle(Particle particle);

	@Shadow
	protected ClientLevel level;

	@Inject(method = "tickParticle", at = @At(value = "INVOKE", target = "Lnet/minecraft/CrashReport;forThrowable(Ljava/lang/Throwable;Ljava/lang/String;)Lnet/minecraft/CrashReport;"))
	public void onTickParticle(Particle particle, CallbackInfo ci, @Local Throwable t) {
		if (ConfigHelper.isAsyncParticleTick()) {
			throw ExceptionUtil.toThrowDirectly(t);
		}
	}

	/**
	 * @author
	 * @reason
	 */
	@Overwrite
	public void tick() {
		// Keep local var table as they were
		Particle particle;
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		boolean tickAsync = ConfigHelper.isAsyncParticleTick() && tickBehavior.isParticlePhase();
		boolean asyncAll = tickAsync && !ConfigHelper.isGpuOnlyAsyncParticleTick();
		if (asyncAll) {
			TaskHelper taskHelper = tickBehavior.getTickTaskManager();
			asyncparticles$forEach(this.particles, (renderType, queue) -> {
				if (queue.isEmpty()) {
					return;
				}
				ProfilerFiller profiler = this.level.getProfiler();
				profiler.push(renderType.toString());
				if (!tickBehavior.shouldSyncRenderType(renderType.getClass())) {
					tickParticleList(tickBehavior.getSyncParticles(renderType));
					taskHelper.addTask(() -> tickParticleList(queue));
				} else {
					tickParticleList(queue);
				}
				profiler.pop();
			});
			taskHelper.groupTasks(true);
		} else {
			// forEach is an inject point (eg. ParticleCore)
			this.particles.forEach((type, queue) -> {
				ProfilerFiller profiler = this.level.getProfiler();
				profiler.push(type.toString());
				tickParticleList(queue);
				profiler.pop();
			});
		}
		if (!this.trackingEmitters.isEmpty()) {
			for (TrackingEmitter trackingEmitter : this.trackingEmitters) {
				trackingEmitter.tick();
				// clear in AsyncTickBehavior
			}
			if (!tickAsync) {
				tickBehavior.doEmittersRemoveIf(trackingEmitters);
			}
		}

		if (!particlesToAdd.isEmpty()) {
			BusyWaitEvictingQueue<Particle> pending = (BusyWaitEvictingQueue<Particle>) particlesToAdd;
			asyncparticles$switchToDeferredQueue(); // To prevent infinite loop if evictions add new particles,
			// although it's nearly impossible.
			try (var ignored = pending.lock()) {
				while ((particle = pending.pollNoLock()) != null) {
					ParticleRenderType type = particle.getRenderType();
					this.particles.computeIfAbsent(type, renderType -> {
						if (ModListHelper.FABRIC_PORTING_LIB_BASE_LOADED) {
							asyncparticle$addRenderType(renderType);
						}
						return ParticleHelper.newParticleQueue();
					}).add(particle);
					if (tickAsync
//					&& ConfigHelper.isAsyncTickParticle() // tested in asyncparticles$canTickAsync()
						&& tickBehavior.shouldSync(particle)
						&& !tickBehavior.shouldSyncRenderType(type.getClass())) {
						if (ConfigHelper.isGpuParticles() && GpuParticleBehavior.getInstance().canRenderFast(particle)) {
							tickBehavior.getSyncGpuParticles(type).add(particle);
						} else if (asyncAll) {
							tickBehavior.getSyncParticles(type).add(particle);
						}
					}
				}
			} finally {
				asyncparticles$switchToTickQueue();
				if (!tickBehavior.isParticlePhase()) {
					asyncparticles$addDefers();
				}
			}
		}
	}

	@Unique
	private <K, V> void asyncparticles$forEach(Map<K, V> i, BiConsumer<K, V> f) {
		i.forEach(f);
	}

	/**
	 * @author
	 * @reason
	 */
	@Overwrite
	private void tickParticleList(Collection<Particle> collection) {
		if (collection.isEmpty()) {
			return;
		}
		boolean isGpu = ParticleHelper.GPU_PARTICLE_PHASE.getBoolean();
		boolean isAsync = ThreadUtil.isOnParticleThread();
		AsyncTickBehavior tickBehavior = AsyncTickBehavior.getInstance();
		Set<Particle> syncParticles = null;
		if (isAsync) {
			Particle first = collection instanceof Queue<Particle> queue ? queue.element() : collection.iterator().next();
			ParticleRenderType type = first.getRenderType();
			Set<Particle> sync = isGpu ? tickBehavior.getSyncGpuParticles(type) : tickBehavior.getSyncParticles(type);
			if (!sync.isEmpty()) {
				syncParticles = sync;
			}
			if (ConfigHelper.isSplitParticleTick()) {
				// assert this instanceof AsyncTickableParticleGroup
				TickParticleRecursiveAction.execute((ParticleEngine) (Object) this, collection.spliterator(), isGpu, syncParticles);
				return;
			}
		}
		for (Particle particle : collection) {
			if (!particle.isAlive()) {
				Utils.DUMMY_ITERATOR.remove();
				continue;
			}
			if (syncParticles != null && syncParticles.contains(particle)) {
				continue;
			}
			// Skip the first tick after the particle is added to the queue.
			// GPU particles don't skip the first tick, but skip the first refresh.
			// skip the first refresh will fix black destruction gpu particles.
			if (isGpu || !isAsync || !((ParticleAddon) particle).asyncparticles$isTicked()) {
				try {
					tickParticle(particle);
				} catch (Throwable t) {
					if (tickBehavior.getExceptionHandler().onTickParticleException(particle, t)) {
						break;
					}
				}
				if (isGpu) {
					continue;
				}
				((ParticleAddon) particle).asyncparticles$setTicked();
				((LightCachedParticleAddon) particle).asyncparticles$tickLightCache();
			}
		}
		if (!isAsync) { // sync tick
			// The owning queue updates group counts through ParticleHelper.onEvict.
			collection.removeIf(p -> !p.isAlive());
		}
	}
}
