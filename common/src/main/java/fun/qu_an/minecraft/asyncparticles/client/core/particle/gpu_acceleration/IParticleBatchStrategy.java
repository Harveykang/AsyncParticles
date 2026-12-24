package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlBatchStrategy;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkLayoutResult;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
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

	IParticleBatchKey batchKey(TextureSheetParticle particle);

	IParticleRenderKey renderKey(ParticleRenderType layer);

	<T extends Collection<TextureSheetParticle>> Map<IParticleBatchKey, Collection<TextureSheetParticle>>
	groupParticles(Map<ParticleRenderType, T> particles);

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
