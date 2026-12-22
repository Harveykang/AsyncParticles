package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class ParticleStormEarlyCompat {
	public static final String MIN_VERSION = "1.4.3.1";
	public static final String MAX_TESTED_VERSION = ModListHelper.IS_FORGE && !ModListHelper.FABRIC_PARTICLE_STORM_LOADED
		? "1.7.2.1" : "1.7.2";
	public static final boolean SUPPORTED = ModListHelper.PARTICLE_STORM_LATER_THAN_1_4_3_1;
	public static final boolean AVAILABLE = SUPPORTED && MixinConfigHelper.isParticleStormMixinEnabled();
	public static final boolean USES_MANAGER = ModListHelper.FORGE_PARTICLE_STORM_LATER_THAN_1_5_4
		|| ModListHelper.FABRIC_PARTICLE_STORM_LOADED && ModListHelper.classExists("org.mesdag.particlestorm.particle.MolangParticleManager");
	public static final boolean VANILLA_ENGINE = ModListHelper.FABRIC_PARTICLE_STORM_LOADED && !USES_MANAGER;
	public static final boolean FLIP_X = SUPPORTED && ModListHelper.versionCheck("particlestorm",
		ModListHelper.FABRIC_PARTICLE_STORM_LOADED ? "1.7.2" : "1.7.2.1", null);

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
