package fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public interface ParticleStormParticle extends GpuParticleAddon {
	int asyncparticles$getGpuGeneration();

	void asyncparticles$setGpuGeneration(int generation);

	@Nullable
	Vector3f asyncparticles$getLocalSpaceRenderPosition();

	float[] asyncparticles$getBillboardSize();

	float asyncparticles$getXRot();

	float asyncparticles$getYRot();

	float asyncparticles$getXRotO();

	float asyncparticles$getYRotO();

	int asyncparticles$getParticleStormLight(float partialTickTime);
}
