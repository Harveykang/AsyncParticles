package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import net.minecraft.client.Camera;

public interface IComputeReuseCondition {
	IComputeReuseCondition DUMMY = (camera, partialTicks) -> true;

	boolean matches(Camera camera, float partialTicks);
}
