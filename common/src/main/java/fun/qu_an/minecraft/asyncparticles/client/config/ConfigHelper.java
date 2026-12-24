package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormDiagnostic;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;

import java.util.List;
import java.util.Objects;

import static fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig.*;

public class ConfigHelper {
	public static boolean isAsyncAnimateTick() {
		return !PolytoneEarlyCompat.DISABLED && tick$animationTickMode && !Diagnostic.isTemporaryDisableAnimationTick();
	}

	public static boolean particleLightCache() {
		return particle$particleLightCache;
	}

	public static boolean suppressCME() {
		return tick$suppressCME;
	}

	public static boolean isAsyncParticleTick() {
		return !PolytoneEarlyCompat.DISABLED && tick$particleAsyncMode != ParticleAsyncMode.DISABLE
			&& !Diagnostic.isTemporaryDisableAsyncParticleTick();
	}

	public static boolean isSplitParticleTick() {
		return tick$particleAsyncMode == ParticleAsyncMode.SPLIT;
	}

	public static int getParticleLimit() {
		return particle$particleLimit;
	}

	public static int getTickFailurePerSecondThreshold() {
		return tick$failPerSecLimit;
	}

	public static boolean isCullUnderwaterParticleType() {
		return particle$cullUnderwaterParticleType;
	}

	public static boolean isCullWeathers() {
		return rendering$cullWeathers;
	}

	public static boolean isTickWeatherAsync() {
		return !PolytoneEarlyCompat.DISABLED && tick$tickWeatherAsync && !Diagnostic.isTemporaryDisableAsyncRainTick();
	}

	public static boolean isDeferredTextureTick() {
		return tick$deferredTextureTick;
	}

	public static ParticleCullingMode getParticleCullingMode() {
		return rendering$particleCulling;
	}

	public static List<? extends Class<?>> getSyncAnimationClassesTick() {
		return tick$syncAnimationClasses
			.stream()
			.map(className -> {
				try {
					return Class.forName(className, false, ConfigHelper.class.getClassLoader());
				} catch (ClassNotFoundException e) {
					return null;
				}
			})
			.filter(Objects::nonNull)
			.toList();
	}

	public static List<? extends Class<?>> getSyncParticleClassesTick() {
		return tick$syncParticleClasses
			.stream()
			.map(className -> {
				try {
					return Class.forName(className, false, ConfigHelper.class.getClassLoader());
				} catch (ClassNotFoundException e) {
					return null;
				}
			})
			.filter(Objects::nonNull)
			.toList();
	}

	public static boolean isGpuParticles() {
		return rendering$gpuAcceleration && !Diagnostic.isTemporaryDisableGpuParticles();
	}

	public static boolean isParallelQueueRemoval() {
		return !PolytoneEarlyCompat.DISABLED && particle$parallelQueueRemoval;
	}

	public static boolean isParallelQueueEviction() {
		return particle$parallelQueueEviction;
	}

	public static boolean isAppendNewParticlesToRenderer() {
		return rendering$appendNewParticlesToRenderer;
	}

	public static boolean isShrinkGpuParticleBuffers() {
		return rendering$shrinkGpuParticleBuffers;
	}

	public static boolean isGpuOnlyAsyncParticleTick() {
		return tick$gpuOnlyAsyncParticleTick || Diagnostic.isTemporaryGpuOnlyAsyncParticleTick();
	}

	public static boolean mobileMultiDrawWorkaround() {
		return mobile$multiDrawWorkaround;
	}

	public static ComputeExecutionStage getComputeExecutionStage() {
		return rendering$computeExecutionStage;
	}

	public static boolean isTickRendererOnMainThread() {
		return PolytoneEarlyCompat.DISABLED || rendering$tickRendererOnMainThread;
	}

	public static ParticleCleanupStrategy getParticleCleanupStrategy() {
		return particle$cleanupStrategy;
	}

	public static RainEffect getCreateRainEffect() {
		return create$rainEffect;
	}

	public static int getTickRainBlockingRange() {
		return create$tickRainBlockingRange;
	}

	public static RainEffect getVSRainEffect() {
		return AsyncParticlesConfig.valkyrienSkies$rainEffect;
	}

	public static boolean fixParticleLightOnSableSublevel() {
		return sable$fixParticleLights;
	}

	public static boolean simplifySableParticleSkyLight() {
		return sable$simplifyParticleSkyLight;
	}

	public static boolean fixParticleLightOnVsShips() {
		return valkyrienSkies$fixParticleLights;
	}

	public static boolean isPolytoneAsyncTick() {
		return isAsyncParticleTick() && polytone$asyncTick;
	}

	public static boolean isParticleStormGpuRendering() {
		return particleStorm$gpuRendering && isGpuParticles() && !ParticleStormDiagnostic.isTemporaryDisableGpuParticles();
	}

	public static boolean isOpalLightFixGpuCompat() {
		return opalLight$gpuRenderingCompatibility;
	}

	public static boolean isOpalLightDestructionColorPrediction() {
		return isOpalLightFixGpuCompat() && opalLight$destructionColorPrediction;
	}

	public static boolean isPolytoneGpuRendering() {
		return isPolytoneAsyncTick() && isGpuParticles() && polytone$gpuRendering;
	}

	public static boolean isPolytoneGpuOnlyAsyncTick() {
		return isPolytoneGpuRendering() && polytone$gpuOnlyAsyncTick;
	}
}
