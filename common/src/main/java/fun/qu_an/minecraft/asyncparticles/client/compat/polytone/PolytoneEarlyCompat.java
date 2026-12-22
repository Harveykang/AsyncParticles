package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class PolytoneEarlyCompat {
	public static final String MIN_VERSION = "3.5.20";
	public static final String MAX_TESTED_VERSION = "3.5.26";
	public static final boolean SUPPORTED = ModListHelper.POLYTONE_CUSTOM_PARTICLES_EXISTS
		&& ModListHelper.versionCheck("polytone", "1.20-" + MIN_VERSION, null);
	public static final boolean AVAILABLE = SUPPORTED && MixinConfigHelper.isPolytoneMixinEnabled();
}
