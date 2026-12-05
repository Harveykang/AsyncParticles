package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface IParticlePipeline<C> {
	IParticleBatchKey batchKey(TextureSheetParticle particle);

	IParticleRenderKey renderKey(ParticleRenderType layer);

	default ParticleVertexFormat getInputFormat() {
		return ParticleVertexFormats.RAW_PARTICLE;
	}

	/**
	 * Groups particles for extraction, may return the original map.
	 */
	<T extends Collection<TextureSheetParticle>> Map<IParticleBatchKey, Collection<TextureSheetParticle>>
	groupParticles(Map<ParticleRenderType, T> particles);

	LayerBatch createBatch(IParticleBatchKey key, Vec3 snapshotCamPos);

	/**
	 * Returns the existing origin used to encode this batch.
	 */
	Vec3 positionOrigin(LayerBatch batch, Vec3 snapshotCamPos);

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

	/**
	 * Prepares view state after layout building and returns its reuse condition, null skips computation.
	 */
	@Nullable
	IComputeReuseCondition prepareView(C context, List<LayerBatch> batches, Camera camera, float partialTicks);
}
