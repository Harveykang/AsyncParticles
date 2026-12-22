package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinMode;

public class PolytoneEarlyCompat {
	public static final String MIN_VERSION = "1.21.11-6.1.0";
	public static final String MAX_TESTED_VERSION = "1.21.11-6.6.0";
	public static final boolean SAFETY_ENABLED;
	public static final boolean DISABLED;
	public static final boolean AVAILABLE;

	static {
		MixinMode supported = getSupportedMode();
		MixinMode mode = supported == MixinMode.OFF ? MixinMode.OFF : MixinConfigHelper.getPolytoneMixinMode();
		SAFETY_ENABLED = switch (mode) {
			case DEFAULT -> !MAX_TESTED_VERSION.isBlank()
				&& ModListHelper.versionCheck("polytone", null, true, MAX_TESTED_VERSION, true);
			case OFF -> false;
			case SAFE, FULL -> true;
		};
		DISABLED = ModListHelper.POLYTONE_LOADED && !SAFETY_ENABLED;
		AVAILABLE = supported == MixinMode.FULL && mode == MixinMode.FULL;
	}

	public static MixinMode getSupportedMode() {
		if (!ModListHelper.POLYTONE_LOADED
			|| !ModListHelper.versionCheck("polytone", "1.21.11-6.0.0", null)
			|| !ModListHelper.classExists("net.mehvahdjukaar.polytone.content.particle.custom.PolytoneAsyncParticles")) {
			return MixinMode.OFF;
		}
		return ModListHelper.versionCheck("polytone", MIN_VERSION, null) ? MixinMode.FULL : MixinMode.SAFE;
	}

	public static boolean isCustomParticle(Object particle) {
		return FallbackParticle.TYPE != null && FallbackParticle.TYPE.isInstance(particle);
	}

	private static final class FallbackParticle {
		private static final Class<?> TYPE = findType();

		private static Class<?> findType() {
			for (String name : new String[]{
				"net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleInstance",
				"net.mehvahdjukaar.polytone.content.particle.CustomParticleType$Instance",
				"net.mehvahdjukaar.polytone.particle.CustomParticleType$Instance"
			}) {
				try {
					return Class.forName(name, false, PolytoneEarlyCompat.class.getClassLoader());
				} catch (ClassNotFoundException | LinkageError ignored) {
				}
			}
			return null;
		}
	}
}
