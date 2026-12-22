package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderKey;
import net.minecraft.client.particle.SingleQuadParticle;

/**
 * A contiguous GPU draw range belongs to both a render layer and a level.
 */
public record ImmPtlRenderKey(
	SingleQuadParticle.Layer layer,
	int levelId
) implements IParticleRenderKey {
}
