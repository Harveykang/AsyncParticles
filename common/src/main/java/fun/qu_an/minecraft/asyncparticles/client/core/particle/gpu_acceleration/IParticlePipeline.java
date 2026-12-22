package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;

public interface IParticlePipeline<C> {
	C createContext();

	default boolean updateInputFormat(C context) {
		return false;
	}

	VertexFormat getInputFormat();

	/**
	 * Writes batch snapshots to bufferAddress and returns their count.
	 */
	int extractBatch(C pipelineState,
					 Collection<? extends SingleQuadParticle> particles,
					 LayerBatch batch,
					 long address,
					 long bufferAddress,
					 Vec3 cameraPos,
					 boolean appending);
}
