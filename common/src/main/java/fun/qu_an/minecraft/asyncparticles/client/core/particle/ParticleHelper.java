package fun.qu_an.minecraft.asyncparticles.client.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.addon.LightCachedParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.a_good_place.AGoodPlaceCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlerain.ParticleRainCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IntParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IterationSafeEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.level.chunk.MissingPaletteEntryException;

import java.util.Queue;

public class ParticleHelper {
	private static final int NO_CACHED_LIGHT = -1;
	public static final IntParticleThreadLocal DESTRUCTION_LIGHT_CACHE = new IntParticleThreadLocal(ThreadUtil::isOnMainThread, NO_CACHED_LIGHT);
	public static final IntParticleThreadLocal GPU_PARTICLE_PHASE = new IntParticleThreadLocal(ThreadUtil::isOnMainThread, 0);

	public static <T extends Particle> Queue<T> newParticleQueue() {
		return newParticleQueue(16);
	}

	public static <T extends Particle> Queue<T> newParticleQueue(int initSize) {
		return IterationSafeEvictingQueue.newInstance(initSize, ConfigHelper.getParticleLimit(), ParticleHelper::onEvict);
	}

	public static void onClearParticles() {
		GpuParticleBehavior.getInstance().onClearParticles();
		if (OpalLightEarlyCompat.AVAILABLE) {
			OpalLightCompat.clear();
		}
		if (ModListHelper.A_GOOD_PLACE_LOADED) {
			AGoodPlaceCompat.onParticleEngineClear();
		}
		if (ModListHelper.PARTICLERAIN_LOADED) {
			ParticleRainCompat.onParticleEngineClear();
		}
		if (PolytoneEarlyCompat.AVAILABLE) {
			PolytoneCompat.onParticleEngineClear();
		}
	}

	public static void doFirstRefresh(Particle particle) {
		LightCachedParticleAddon addon = (LightCachedParticleAddon) particle;
		boolean b = ConfigHelper.particleLightCache() && !addon.asyncparticles$isStaticLight();
		if (b && !(ConfigHelper.isGpuParticles()
			&& particle instanceof TextureSheetParticle tsp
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
			&& particle instanceof TextureSheetParticle tsp
			&& GpuParticleBehavior.getInstance().canRenderFast(tsp)){
			// We just use the light cache slot for gpu, but never really enable it.
			int lightColor;
			try {
				lightColor = particle.getLightColor(0f);
			} catch (MissingPaletteEntryException ignore) {
				lightColor = 0;
			}
			addon.asyncparticles$setLight(lightColor);
		}
		if (OpalLightEarlyCompat.AVAILABLE && ThreadUtil.isOnMainThread()) {
			OpalLightCompat.cacheDestructionColor(particle);
		}
	}

	public static void onEvict(Particle particle) {
		particle.getParticleGroup().ifPresent(limit -> Minecraft.getInstance().particleEngine.updateCount(limit, -1));
		if (particle.isAlive()) {
			particle.remove();
		}
	}

	public static void removeIfAliveIgnoreExceptions(Particle particle) {
		try {
			if (particle.isAlive()) {
				particle.remove();
			}
		} catch (Exception ignored) {
		}
	}

	public static void onEvictIgnoreExceptions(Particle particle) {
		particle.getParticleGroup().ifPresent(limit -> Minecraft.getInstance().particleEngine.updateCount(limit, -1));
		try {
			if (particle.isAlive()) {
				particle.remove();
			}
		} catch (Exception ignored) {
		}
	}

	public static void tickGpuParticles(Runnable tickRunnable) {
		GPU_PARTICLE_PHASE.set(true);
		try {
			tickRunnable.run();
		} finally {
			GPU_PARTICLE_PHASE.set(false);
		}
	}
}
