package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import net.minecraft.client.particle.SingleQuadParticle;
import org.jetbrains.annotations.Nullable;

// Avoid retaining large objects.
public interface IParticleBatchKey {
	default SingleQuadParticle.Layer layer() {
		return (SingleQuadParticle.Layer) (Object) this;
	}

	default @Nullable LayerBatch.ExtraData createExtraData() {
		return null;
	}
}
