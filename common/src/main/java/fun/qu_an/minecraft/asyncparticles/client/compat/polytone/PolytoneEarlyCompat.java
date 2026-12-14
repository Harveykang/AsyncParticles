package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class PolytoneEarlyCompat {
	public static final boolean AVAILABLE = isSupportedVersion() && MixinConfigHelper.isPolytoneMixinEnabled();

	public static boolean isSupportedVersion() {
		return ModListHelper.POLYTONE_CUSTOM_PARTICLES_EXISTS && ModListHelper.versionCheck("polytone", "1.20-3.5.20", null);
	}
}
