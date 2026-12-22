package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.config.ComputeExecutionStage;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.ParticleFeatureRenderer;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.NonNull;

public class GpuParticleGroupRenderer implements SubmitNodeCollector.ParticleGroupRenderer {
	private static final GpuParticleGroupRenderer instance = new GpuParticleGroupRenderer();
	private final QuadParticleRenderState.PreparedBuffers emptyBuffers =
		new QuadParticleRenderState.PreparedBuffers(0, null, null);
	private final RenderSystem.AutoStorageIndexBuffer quadIndexBuffer = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
	private final IParticleRenderer renderer;
	private boolean translucent;
	private ParticleLayout particleLayout;
	private GpuBufferSlice dynamicTransforms;
	private int maxIndexCount;

	public GpuParticleGroupRenderer() {
		this(null);
	}

	public GpuParticleGroupRenderer(IParticleRenderer renderer) {
		this.renderer = renderer;
	}

	private IParticleRenderer getRenderer() {
		return renderer == null ? GpuParticleBehavior.getInstance().getRenderer() : renderer;
	}

	public static GpuParticleGroupRenderer getInstance() {
		return instance;
	}

	@Override
	public boolean isEmpty() {
		return false;
	}

	@Override
	public QuadParticleRenderState.PreparedBuffers prepare(
		ParticleFeatureRenderer.@NonNull ParticleBufferCache buffer, boolean translucent) {
		IParticleRenderer renderer = getRenderer();
		if (!ConfigHelper.isGpuParticles() || renderer == null || renderer.isShouldSkip()) {
			return null;
		}
		if (ConfigHelper.getComputeExecutionStage() == ComputeExecutionStage.PARTICLE_RENDERING) {
			renderer.compute(Minecraft.getInstance().gameRenderer.getMainCamera(), GpuParticleBehavior.getInstance().getPartialTicks());
		}
		ParticleLayout particleLayout = renderer.awaitCompute();
		if (particleLayout == null) {
			return null;
		}

		this.particleLayout = particleLayout;
		this.translucent = translucent;

		this.dynamicTransforms = RenderSystem.getDynamicUniforms()
			.writeTransform(RenderSystem.getModelViewMatrix(), new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());

		maxIndexCount = particleLayout.maxIndexCount();
		quadIndexBuffer.getBuffer(maxIndexCount);
		return emptyBuffers;
	}

	@Override
	public void render(QuadParticleRenderState.@NonNull PreparedBuffers buffers,
	                   ParticleFeatureRenderer.@NonNull ParticleBufferCache bufferCache,
	                   @NonNull RenderPass renderPass,
	                   @NonNull TextureManager textureManager) {
		IParticleRenderer renderer = getRenderer();
		renderPass.setVertexBuffer(0, renderer.getVertexBuffer());
		renderPass.setUniform("DynamicTransforms", dynamicTransforms);
		renderPass.setIndexBuffer(quadIndexBuffer.getBuffer(maxIndexCount), quadIndexBuffer.type());
		IParticleBatchStrategy batchStrategy = renderer.getBatchStrategy();
		for (ParticleLayout.Slice slice : particleLayout.slices().values()) {
			SingleQuadParticle.Layer layer = slice.layer();
			if (translucent != layer.translucent()
				|| particleLayout.slices().get(batchStrategy.renderKey(layer)) != slice) {
				continue;
			}
			renderPass.setPipeline(GpuParticlePipelines.of(layer.pipeline(), translucent));
			AbstractTexture texture = textureManager.getTexture(layer.textureAtlasLocation());
			renderPass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());

			renderPass.drawIndexed(slice.vertexOffset(), 0, slice.indexCount(), 1);
		}
	}

	public void clear() {
		particleLayout = null;
		translucent = false;
		dynamicTransforms = null;
		maxIndexCount = 0;
	}
}
