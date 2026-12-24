package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import net.minecraft.client.particle.ParticleRenderType;
import org.jetbrains.annotations.Nullable;

// Avoid retaining large objects.
public interface IParticleBatchKey {
	default ParticleRenderType layer() {
		return (ParticleRenderType) this;
	}

	default @Nullable LayerBatch.ExtraData createExtraData() {
		return null;
	}
}
