package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.renderpearl.api.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlBatchStrategy;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkLayoutResult;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface IParticleBatchStrategy {
	static IParticleBatchStrategy create() {
		return ImmPtlEarlyCompat.AVAILABLE ? new ImmPtlBatchStrategy() : new ParticleBatchStrategy();
	}

	static VertexFormat inputFormat(VertexFormat format) {
		return ImmPtlEarlyCompat.AVAILABLE ? ImmPtlBatchStrategy.withBoundingBoxCenter(format) : format;
	}

	IParticleBatchKey batchKey(SingleQuadParticle particle);

	Map<IParticleBatchKey, List<SingleQuadParticle>> newAppendMap(int expectedBatches);

	default Map<IParticleBatchKey, List<SingleQuadParticle>> groupAppends(
		List<SingleQuadParticle> pending, int end, int appendCount, int expectedBatches) {
		Map<IParticleBatchKey, List<SingleQuadParticle>> grouped = newAppendMap(expectedBatches);

		int size = Math.min(appendCount, 128);
		for (int i = end - appendCount; i < end; i++) {
			SingleQuadParticle particle = pending.get(i);
			IParticleBatchKey key = batchKey(particle);
			List<SingleQuadParticle> list = grouped.get(key);
			if (list == null) {
				list = new ReferenceArrayList<>(size);
				grouped.put(key, list);
			}
			list.add(particle);
		}

		return grouped;
	}

	@Nullable
	LayerBatch find(List<LayerBatch> batches, IParticleBatchKey key);

	IParticleRenderKey renderKey(SingleQuadParticle.Layer layer);

	<T extends Collection<SingleQuadParticle>> Map<IParticleBatchKey, Collection<SingleQuadParticle>>
	groupParticles(Map<SingleQuadParticle.Layer, T> particles);

	@Nullable
	IComputeReuseCondition prepareView(List<LayerBatch> batches, Camera camera, float partialTicks);

	void prepareGlCompute(ParticleTransformFeedbackShader shader, Camera camera, float partialTicks,
						  Vec3 snapshotCamPos, int particleCount, int transformFeedback, int targetBuffer);

	void drawGlCompute(Vec3 cameraPos, List<LayerBatch> batches, int particleLimit);

	void dispatchVkBatches(VkCommandBuffer commandBuffer, long pipelineLayout, ByteBuffer constants,
						   List<LayerBatch> batches, Vec3 snapshotCamPos, Vec3 cameraPos, int groupCount);

	ParticleLayout buildGlLayout(List<LayerBatch> batches, int particleLimit);

	VkLayoutResult buildVkLayout(List<LayerBatch> batches);
}
