package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchKey;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;

import static fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlBatchStrategy.REGION_SIZE;

public record ImmPtlRegionKey(
	SingleQuadParticle.Layer layer,
	int levelId,
	int x,
	int y,
	int z
) implements IParticleBatchKey {
	@Override
	public ImmPtlBatchData createExtraData() {
		return new ImmPtlBatchData(new Vec3((x + 0.5) * REGION_SIZE, (y + 0.5) * REGION_SIZE, (z + 0.5) * REGION_SIZE));
	}
}
