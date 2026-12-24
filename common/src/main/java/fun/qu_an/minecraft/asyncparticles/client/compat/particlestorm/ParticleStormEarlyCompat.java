package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class ParticleStormEarlyCompat {
	public static final String MIN_VERSION = "1.5.4";
	public static final String MAX_TESTED_VERSION = "1.7.2";
	public static final boolean SUPPORTED = ModListHelper.FORGE_PARTICLE_STORM_LOADED
		&& ModListHelper.versionCheck("particlestorm", MIN_VERSION, null);
	public static final boolean AVAILABLE = SUPPORTED && MixinConfigHelper.isParticleStormMixinEnabled();
	static final boolean APPLY_EMITTER_SCALE = SUPPORTED && ModListHelper.versionCheck("particlestorm", "1.6.0", null);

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
}
