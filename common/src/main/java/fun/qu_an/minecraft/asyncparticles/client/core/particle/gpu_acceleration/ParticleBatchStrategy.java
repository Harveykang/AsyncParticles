package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkLayoutResult;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public class ParticleBatchStrategy implements IParticleBatchStrategy {
	private int[] multiDrawFirst;
	private int[] multiDrawCount;

	@Override
	public IParticleBatchKey batchKey(SingleQuadParticle particle) {
		return (IParticleBatchKey) (Object) ((GpuParticleAddon) particle).asyncparticles$getLayer();
	}

	@Override
	public Map<IParticleBatchKey, List<SingleQuadParticle>> newAppendMap(int expected) {
		return new Reference2ReferenceOpenHashMap<>(expected);
	}

	@Override
	@Nullable
	public LayerBatch find(List<LayerBatch> batches, IParticleBatchKey key) {
		for (LayerBatch batch : batches) {
			if (batch.key == key) {
				return batch;
			}
		}
		return null;
	}

	@Override
	public IParticleRenderKey renderKey(SingleQuadParticle.Layer layer) {
		return (IParticleRenderKey) (Object) layer;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@Override
	public <T extends Collection<SingleQuadParticle>> Map<IParticleBatchKey, Collection<SingleQuadParticle>>
	groupParticles(Map<SingleQuadParticle.Layer, T> particles) {
		return (Map) particles;
	}

	@Override
	@Nullable
	public IComputeReuseCondition prepareView(List<LayerBatch> batches, Camera camera, float partialTicks) {
		return IComputeReuseCondition.DUMMY;
	}

	@Override
	public void prepareGlCompute(ParticleTransformFeedbackShader shader, Camera camera, float partialTicks,
								 Vec3 snapshotCamPos, int particleCount, int transformFeedback, int targetBuffer) {
		shader.setup(camera, partialTicks);
		shader.setCameraOffset(snapshotCamPos, camera.position());

		if (transformFeedback == 0) {
			long particleBytes = 4L * GpuParticlePipelines.IDENTITY_PARTICLE.getVertexSize();
			Backends.glTf.glBindTransformFeedbackBufferRange(0, 0, targetBuffer, 0L, particleCount * particleBytes);
		}
	}

	@Override
	public void drawGlCompute(Vec3 cameraPos, List<LayerBatch> batches, int particleLimit) {
		Backends.gl.glMultiDrawArrays(GL11C.GL_POINTS, multiDrawFirst, multiDrawCount);
	}

	@Override
	public void dispatchVkBatches(VkCommandBuffer commandBuffer, long pipelineLayout, ByteBuffer constants,
								  List<LayerBatch> batches, Vec3 snapshotCamPos, Vec3 cameraPos, int groupCount) {
		IVkParticlePipeline.putVkBatch(constants, snapshotCamPos, cameraPos, 0);
		VK10.vkCmdPushConstants(commandBuffer, pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, constants);
		VK10.vkCmdDispatch(commandBuffer, groupCount, 1, 1);
	}

	@Override
	public ParticleLayout buildGlLayout(List<LayerBatch> batches, int particleLimit) {
		int size = batches.size();
		Map<IParticleRenderKey, ParticleLayout.Slice> slices = new Reference2ReferenceLinkedOpenHashMap<>(size);
		IntArrayList first = new IntArrayList(size * 2);
		IntArrayList count = new IntArrayList(size * 2);
		int totalCount = 0;

		for (LayerBatch batch : batches) {
			int tickCount = batch.tickCount;
			int appendCount = batch.appendCount;
			if (tickCount > 0) {
				first.add(batch.tickOffset);
				count.add(tickCount);
			}
			if (appendCount > 0) {
				first.add(particleLimit + batch.appendOffset);
				count.add(appendCount);
			}

			batch.targetOffset = totalCount;
			int batchCount = tickCount + appendCount;
			if (batchCount > 0) {
				slices.put((IParticleRenderKey) batch.key, new ParticleLayout.Slice(batch.key.layer(), totalCount, batchCount));
				totalCount += batchCount;
			}
		}

		multiDrawFirst = first.toIntArray();
		multiDrawCount = count.toIntArray();
		return ParticleLayout.of(totalCount, slices);
	}

	@Override
	public VkLayoutResult buildVkLayout(List<LayerBatch> batches) {
		Map<IParticleRenderKey, ParticleLayout.Slice> slices = new Reference2ReferenceLinkedOpenHashMap<>(batches.size());
		int totalCount = 0;
		int groups = 0;

		for (LayerBatch batch : batches) {
			batch.targetOffset = totalCount;
			int count = batch.count();
			if (count > 0) {
				slices.put((IParticleRenderKey) batch.key, new ParticleLayout.Slice(batch.key.layer(), totalCount, count));
				totalCount += count;
			}

			groups += (batch.tickCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE;
			groups += (batch.appendCount + VkCompParticleRenderer.WORKGROUP_SIZE - 1) / VkCompParticleRenderer.WORKGROUP_SIZE;
		}

		return new VkLayoutResult(ParticleLayout.of(totalCount, slices), groups);
	}
}
