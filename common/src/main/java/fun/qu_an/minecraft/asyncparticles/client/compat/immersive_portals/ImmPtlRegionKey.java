package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleBatchKey;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;

public record ImmPtlRegionKey(
	ParticleRenderType layer,
	ClientLevel level,
	int x,
	int y,
	int z
) implements IParticleBatchKey {
}
