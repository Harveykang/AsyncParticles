package fun.qu_an.minecraft.asyncparticles.client.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.addon.LightCachedParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleGroupAddition;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.a_good_place.AGoodPlaceCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.BusyWaitEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IterationSafeEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IntParticleThreadLocal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.SingleQuadParticle;

import java.util.Queue;

public class ParticleHelper {
	private static final int NO_CACHED_LIGHT = -1;
	public static final IntParticleThreadLocal DESTRUCTION_LIGHT_CACHE = new IntParticleThreadLocal(ThreadUtil::isOnMainThread, NO_CACHED_LIGHT);
	public static final IntParticleThreadLocal CULL_UNDERWATER_PARTICLE_TYPE = new IntParticleThreadLocal(ThreadUtil::isOnMainThread, 0);

	public static <T extends Particle> Queue<T> newParticleQueue() {
		return newParticleQueue(16);
	}

	public static <T extends Particle> Queue<T> newParticleQueue(int initSize) {
		return IterationSafeEvictingQueue.newInstance(
			initSize,
			ConfigHelper.getParticleLimit(),
			ParticleHelper::onEvict);
	}

	public static <T extends Particle> BusyWaitEvictingQueue<T> newBusyWaitParticleQueue(int initSize) {
		return BusyWaitEvictingQueue.newInstance(initSize, IterationSafeEvictingQueue.MAX_CAPACITY);
	}

	public static void onClearParticles(ParticleEngine engine) {
		AsyncTickBehavior.getInstance().reset();
		// Guarantee: call remove for each particle when clearing particles.
		ParticleEngineAddon addon = (ParticleEngineAddon) engine;
		addon.asyncparticles$switchToTickQueue();
		addon.asyncparticles$discardParticlesToAdd();
		engine.trackingEmitters.forEach(ParticleHelper::onClearParticle);
		engine.particles.values().forEach(g -> ((ParticleGroupAddition) g).asyncparticles$onClearParticles());

		if (PolytoneEarlyCompat.SAFETY_ENABLED) {
			PolytoneCompat.onParticleEngineClear();
		}
		GpuParticleBehavior.getInstance().onClearParticles();
		if (ModListHelper.A_GOOD_PLACE_LOADED) {
			AGoodPlaceCompat.onParticleEngineClear();
		}
		if (ImmPtlEarlyCompat.AVAILABLE) {
			ImmPtlCompat.onParticleEngineClear();
		}
	}

	public static void doFirstRefresh(Particle particle) {
		LightCachedParticleAddon addon = (LightCachedParticleAddon) particle;
		boolean b = ConfigHelper.particleLightCache() && !addon.asyncparticles$isStaticLight();
		if (b && !(ConfigHelper.isGpuParticles()
			&& particle instanceof SingleQuadParticle tsp
			&& GpuParticleBehavior.getInstance().canRenderFast(tsp))) {
			addon.asyncparticles$enableLightCache(true);
		}
		int cachedLight = PolytoneEarlyCompat.AVAILABLE && particle instanceof PolytoneParticleAddon
			? NO_CACHED_LIGHT : DESTRUCTION_LIGHT_CACHE.getInt();
		if (cachedLight != NO_CACHED_LIGHT) {
			addon.asyncparticles$setLight(cachedLight);
		} else if (b) {
			addon.asyncparticles$refresh();
		} else if (ConfigHelper.isGpuParticles()
			&& particle instanceof SingleQuadParticle tsp
			&& GpuParticleBehavior.getInstance().canRenderFast(tsp)) {
			// We just use the light cache slot for gpu, but never really enable it.
			int lightColor = addon.asyncparticles$invoke_getLightCoords(0f);
			addon.asyncparticles$setLight(lightColor);
		}
	}

	public static <T extends Particle> void onEvict(T particle) {
		particle.getParticleLimit().ifPresent(limit -> Minecraft.getInstance().particleEngine.updateCount(limit, -1));
		if (particle.isAlive()) {
			particle.remove();
		}
	}

	public static void onClearParticle(Particle particle) {
		try {
			if (particle.isAlive()) {
				particle.remove();
			}
		} catch (Exception ignored) {
		}
	}

	public static void onDiscardToAdd(ParticleEngine engine, Particle particle) {
		particle.getParticleLimit().ifPresent(limit -> engine.updateCount(limit, -1));
		onClearParticle(particle);
	}
}
