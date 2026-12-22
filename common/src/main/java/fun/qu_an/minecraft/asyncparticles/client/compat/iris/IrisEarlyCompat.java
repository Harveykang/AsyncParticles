package fun.qu_an.minecraft.asyncparticles.client.compat.iris;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;

public class IrisEarlyCompat {
	public static final boolean PARTICLE_ID_SUPPORTED = ModListHelper.IRIS_LOADED && IrisCompat.GET_PARTICLE_ID != null;
}
