package fun.qu_an.minecraft.asyncparticles.client.compat.opallight;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;

public final class OpalLightEarlyCompat {
	public static final String MIN_VERSION = "1.2.3.3";
	public static final String MAX_TESTED_VERSION = "1.3.2";
	public static final boolean SUPPORTED = ModListHelper.OPAL_LIGHT_LATER_THAN_1_2_3_3;
	public static final boolean AVAILABLE = SUPPORTED && MixinConfigHelper.isOpalLightMixinEnabled();
}
