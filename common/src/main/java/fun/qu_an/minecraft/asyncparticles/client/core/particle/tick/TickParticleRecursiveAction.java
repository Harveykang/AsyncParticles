package fun.qu_an.minecraft.asyncparticles.client.core.particle.tick;

import fun.qu_an.minecraft.asyncparticles.client.addon.LightCachedParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;

import java.util.Set;
import java.util.Spliterator;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.RecursiveAction;

public class TickParticleRecursiveAction<T extends Particle> extends RecursiveAction {
	private static final int MAX_DEPTH = Integer.SIZE - Integer.numberOfLeadingZeros(AsyncTickBehavior.THREADS - 1) + 2;
	private final ParticleEngine engine;
	private final Spliterator<T> spliterator;
	private final int depth;
	private final boolean isGpu;
	private final Set<Particle> syncParticles;

	private TickParticleRecursiveAction(ParticleEngine engine, Spliterator<T> spliterator, int depth, boolean isGpu, Set<Particle> syncParticles) {
		this.engine = engine;
		this.spliterator = spliterator;
		this.depth = depth;
		this.isGpu = isGpu;
		this.syncParticles = syncParticles;
	}

	public static <T extends Particle> void execute(ParticleEngine engine, Spliterator<T> spliterator, boolean isGpu, Set<Particle> syncParticles) {
		new TickParticleRecursiveAction<>(engine, spliterator, 0, isGpu, syncParticles).compute();
	}

	@Override
	public void compute() {
		compute(spliterator, depth);
	}

	private void compute(Spliterator<T> spliterator, int depth) {
		Spliterator<T> sub;
		if (spliterator.estimateSize() > 192 && depth < MAX_DEPTH && (sub = spliterator.trySplit()) != null) {
			ForkJoinTask<Void> right = new TickParticleRecursiveAction<>(engine, spliterator, depth + 1, isGpu, syncParticles).fork();
			try {
				compute(sub, depth + 1);
			} catch (Throwable failure) {
				right.quietlyJoin();
				throw failure;
			}
			right.join();
		} else {
			try {
				spliterator.forEachRemaining(this::tickParticle);
			} catch (StopTick ignored) {
			}
		}
	}

	private void tickParticle(T particle) {
		if (!particle.isAlive()) {
			return;
		}
		if (syncParticles != null && syncParticles.contains(particle)) {
			return;
		}
		// Skip the first tick after the particle is added to the queue.
		// GPU particles don't skip the first tick, but skip the first refresh.
		// skip the first refresh will fix black destruction gpu particles.
		if (isGpu || !((ParticleAddon) particle).asyncparticles$isTicked()) {
			try {
				engine.tickParticle(particle);
			} catch (Throwable t) {
				if (AsyncTickBehavior.getInstance().getExceptionHandler().onTickParticleException(particle, t)) {
					throw new StopTick();
				}
			}
			if (isGpu) {
				return;
			}
			((ParticleAddon) particle).asyncparticles$setTicked();
			((LightCachedParticleAddon) particle).asyncparticles$tickLightCache();
		}
	}

	private static final class StopTick extends RuntimeException {
		private StopTick() {
			super(null, null, false, false);
		}
	}
}
