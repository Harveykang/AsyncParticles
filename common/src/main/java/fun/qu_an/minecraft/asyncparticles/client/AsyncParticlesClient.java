package fun.qu_an.minecraft.asyncparticles.client;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;

import java.net.URI;

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;

public class AsyncParticlesClient {
	public static final String MOD_ID = "asyncparticles";
	public static final String ISSUE_URL_STR = "https://github.com/Harveykang/AsyncParticles/issues";
	public static final URI ISSUE_URI = URI.create(ISSUE_URL_STR);

	public static void init() {
		if (!IS_CLIENT) {
			return;
		}
		if (ImmPtlEarlyCompat.SEPARATE_ENGINES) {
			throw new IllegalStateException("AsyncParticles is incompatible with Immersive Portals Continued because it uses a separate particle engine for each dimension.");
		}
	}
}
