package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import it.unimi.dsi.fastutil.HashCommon;

public class ParticleBufferCapacity {
	private static final int STEP = 16_384;

	public static int roundUp(int required) {
		return required <= STEP ? HashCommon.nextPowerOfTwo(required) : Math.ceilDiv(required, STEP) * STEP;
	}
}
