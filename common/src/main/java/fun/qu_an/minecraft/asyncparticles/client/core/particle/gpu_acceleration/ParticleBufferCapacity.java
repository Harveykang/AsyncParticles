package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import it.unimi.dsi.fastutil.HashCommon;

public class ParticleBufferCapacity {
	private static final int STEP = 16_384;

	public static int next(int capacity, int required, int shrinkFloor) {
		if (required > capacity) {
			return roundUp(required);
		}
		if (capacity > shrinkFloor && required < (capacity >> 2) && ConfigHelper.isShrinkGpuParticleBuffers()) {
			return roundUp(Math.max(required, shrinkFloor));
		}
		return capacity;
	}

	public static int roundUp(int required) {
		return required <= STEP ? HashCommon.nextPowerOfTwo(required) : Math.ceilDiv(required, STEP) * STEP;
	}
}
