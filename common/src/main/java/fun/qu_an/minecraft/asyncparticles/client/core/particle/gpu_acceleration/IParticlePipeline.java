package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;

public interface IParticlePipeline<C> {
	C createContext();

	VertexFormat getInputFormat();

	/**
	 * Writes batch snapshots to bufferAddress and returns their count.
	 */
	int extractBatch(C pipelineState,
					 Collection<? extends TextureSheetParticle> particles,
					 LayerBatch batch,
					 long address,
					 long bufferAddress,
					 Vec3 cameraPos,
					 boolean appending);
}
