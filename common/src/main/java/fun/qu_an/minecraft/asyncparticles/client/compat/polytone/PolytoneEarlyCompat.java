package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public class PolytoneEarlyCompat {
	public static final String MIN_VERSION = "5.1.0";
	public static final String MAX_TESTED_VERSION = "5.3.10";
	public static final boolean SUPPORTED = ModListHelper.POLYTONE_LATER_THAN_5_1;
	public static final boolean AVAILABLE = SUPPORTED && MixinConfigHelper.isPolytoneMixinEnabled();
}
