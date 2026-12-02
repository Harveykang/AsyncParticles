package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class ParticleStormEarlyCompat {
	public static final boolean AVAILABLE = isSupportedVersion() && MixinConfigHelper.isParticleStormMixinEnabled();

	public static boolean shouldSync(Object particle) {
		return ParticleType.TYPE != null && ParticleType.TYPE.isInstance(particle);
	}

	private static final class ParticleType {
		private static final Class<?> TYPE = findType();

		private static Class<?> findType() {
			for (String name : new String[]{"org.mesdag.particlestorm.api.IMolangParticleInstance",
				"org.mesdag.particlestorm.particle.MolangParticleInstance"}) {
				try {
					return Class.forName(name, false, ParticleStormEarlyCompat.class.getClassLoader());
				} catch (ClassNotFoundException ignored) {
				}
			}
			return null;
		}
	}

	public static boolean isSupportedVersion() {
		return ModListHelper.PARTICLE_STORM_LATER_THAN_1_4_3_1;
	}
}
