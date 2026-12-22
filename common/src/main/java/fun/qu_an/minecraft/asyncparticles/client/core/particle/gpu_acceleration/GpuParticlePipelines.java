package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.backend.opengl.GlConst;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleVertexBuffer;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.ARBVertexAttribBinding;
import org.lwjgl.opengl.GL33C;

import java.util.Map;

public class GpuParticlePipelines {
	public static final GpuFormat POSITION_FORMAT = GpuFormat.RGB32_FLOAT;
	public static final GpuFormat COLOR_FORMAT = GpuFormat.RGBA8_UNORM;
	public static final GpuFormat UV0_FORMAT = GpuFormat.RG32_FLOAT;
	public static final GpuFormat UV2_FORMAT = GpuFormat.RG16_SINT;
	public static final GpuFormat IDENTITY_COLOR_FORMAT = GpuFormat.RGBA32_FLOAT;
	public static final GpuFormat IDENTITY_UV2_FORMAT = GpuFormat.RG32_SINT;
	public static final VertexFormat RAW_PARTICLE = rawParticleBuilder().build();

	public static VertexFormat.Builder rawParticleBuilder() {
		return VertexFormat.builder(0)
			.addAttribute("oPosition", POSITION_FORMAT)
			.addAttribute("Position", POSITION_FORMAT)
			.addAttribute("Sizes", UV0_FORMAT)
			.addAttribute("UVMin", UV0_FORMAT)
			.addAttribute("UVMax", UV0_FORMAT)
			.addAttribute("oColor", COLOR_FORMAT)
			.addAttribute("Color", COLOR_FORMAT)
			.addAttribute("Rolls", UV0_FORMAT)
			.addAttribute("Light", UV2_FORMAT);
	}

	public static VertexFormat.Builder particleBuilder() {
		return VertexFormat.builder(0)
			.addAttribute("Position", POSITION_FORMAT) // 3 floats
			.addAttribute("UV0", UV0_FORMAT) // 2 floats
			.addAttribute("Color", IDENTITY_COLOR_FORMAT); // 4 floats
	}

	public static final VertexFormat IDENTITY_PARTICLE = particleBuilder()
		.addAttribute("UV2", IDENTITY_UV2_FORMAT)
		.build();

	private static final Map<RenderPipeline, RenderPipeline> pipelines = new Reference2ReferenceOpenHashMap<>();

	public static boolean isParticleFormat(VertexFormat format) {
		return format == DefaultVertexFormat.PARTICLE || IrisEarlyCompat.PARTICLE_ID_SUPPORTED && format == IrisCompat.PARTICLE;
	}

	public static RenderPipeline of(RenderPipeline original, boolean translucent) {
		boolean irisFormat = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse();
		Map<RenderPipeline, RenderPipeline> cache = irisFormat ? IrisCompat.PARTICLE_PIPELINES : pipelines;
		return cache.computeIfAbsent(original, original1 -> {
			if (!isParticleFormat(original1.getVertexFormatBinding(0))) {
				throw new IllegalArgumentException("Invalid vertex format");
			}
			VertexFormat[] vertexFormats = original1.getVertexFormatBindings().toArray(VertexFormat[]::new);
			vertexFormats[0] = irisFormat ? IrisCompat.IRIS_IDENTITY_PARTICLE : IDENTITY_PARTICLE;
			RenderPipeline pipeline = new RenderPipeline(
				original1.getLocation(),
				original1.getShaders(),
				original1.getShaderDefines(),
				original1.getBindGroupLayouts(),
				original1.getColorTargetStates().toArray(ColorTargetState[]::new),
				original1.getDepthStencilState(),
				original1.getPolygonMode(),
				original1.isCull(),
				vertexFormats,
				original1.getPrimitiveTopology(),
				original1.pushConstantSize());
			if (ModListHelper.IRIS_LOADED) {
				IrisCompat.assignPipeline(pipeline, translucent);
			}
			return pipeline;
		});
	}

	public static void glBindAttr(VertexFormat format, ParticleVertexBuffer buffer) {
		buffer.bind();
		if (Backends.gl.vertexAttribBinding()) {
			int attribLocation = 0;
			for (VertexFormatElement element : format.getElements()) {
				GL33C.glEnableVertexAttribArray(attribLocation);
				int glExternalId = GlConst.toGlExternalId(element.format());
				int glType = GlConst.toGlType(element.format());
				boolean isIntegerFormat = GlConst.isGlFormatInteger(glExternalId);
				boolean isNormalizedFormat = GlConst.isFormatNormalized(element.format());
				int channelCount = GlConst.glFormatChannelCount(glExternalId);
				if (isIntegerFormat) {
					ARBVertexAttribBinding.glVertexAttribIFormat(attribLocation, channelCount, glType, element.offset());
				} else {
					ARBVertexAttribBinding.glVertexAttribFormat(attribLocation, channelCount, glType, isNormalizedFormat, element.offset());
				}

				ARBVertexAttribBinding.glVertexAttribBinding(attribLocation, 0);
				attribLocation++;
			}
			ARBVertexAttribBinding.glBindVertexBuffer(0, buffer.vbo, 0L, format.getVertexSize());
//			ARBVertexAttribBinding.glVertexBindingDivisor(0, format.getStepRate());
		} else {
			int vertexSize = format.getVertexSize();
			int attributeIndex = 0;
			for (VertexFormatElement element : format.getElements()) {
				int glExternalId = GlConst.toGlExternalId(element.format());
				int glType = GlConst.toGlType(element.format());
				boolean isIntegerFormat = GlConst.isGlFormatInteger(glExternalId);
				boolean isNormalizedFormat = GlConst.isFormatNormalized(element.format());
				int channelCount = GlConst.glFormatChannelCount(glExternalId);
				GL33C.glEnableVertexAttribArray(attributeIndex);

				if (isIntegerFormat) {
					GL33C.glVertexAttribIPointer(attributeIndex, channelCount, glType, vertexSize, element.offset());
				} else {
					GL33C.glVertexAttribPointer(attributeIndex, channelCount, glType, isNormalizedFormat, vertexSize, element.offset());
				}

//				GL33C.glVertexAttribDivisor(attributeIndex, format.getStepRate());
				attributeIndex++;
			}
		}
		ParticleVertexBuffer.unbind();
	}

	public static void draw(RenderPass renderPass, TextureManager textureManager, boolean groupTranslucent,
							IParticleRenderer renderer, ParticleLayout particleLayout,
							RenderSystem.AutoStorageIndexBuffer indexBuffer, @Nullable OitStage stage) {
		renderPass.setVertexBuffer(0, renderer.getVertexBuffer().slice());
		renderPass.setIndexBuffer(indexBuffer.getBuffer(), indexBuffer.type());
		IParticleBatchStrategy batchStrategy = renderer.getBatchStrategy();
		for (ParticleLayout.Slice slice : particleLayout.slices().values()) {
			SingleQuadParticle.Layer layer = slice.layer();
			boolean translucent = layer.translucent();
			if (translucent != groupTranslucent
				|| particleLayout.slices().get(batchStrategy.renderKey(layer)) != slice) {
				continue;
			}
			RenderPipeline pipeline = layer.pipelineProvider().apply(stage);
			if (pipeline == null) {
				throw new IllegalStateException("No pipeline for particle layer " + layer + " with OIT stage " + stage);
			}
			renderPass.setPipeline(RenderSystem.getCompiledPipeline(of(pipeline, translucent), renderPass.activeSubpass()));
			TextureHandle texture = textureManager.getTexture(layer.textureAtlasLocation());
			renderPass.setUniform("Sampler0", texture.textureView(), texture.sampler());
			renderPass.drawIndexed(slice.indexCount(), 1, 0, slice.vertexOffset(), 0);
		}
	}
}
