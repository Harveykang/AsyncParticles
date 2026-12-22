package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.opengl.GlConst;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.beryl.BerylCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleVertexBuffer;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.vulkanmod.render.engine.VkGpuDevice;
import org.jspecify.annotations.NonNull;
import org.lwjgl.opengl.ARBVertexAttribBinding;

import java.util.List;
import java.util.Map;

public class GpuParticlePipelines {
	public static final VertexFormatElement IDENTITY_COLOR = new VertexFormatElement(1, 0, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.GENERIC, 4);
	public static final VertexFormatElement IDENTITY_UV2 = new VertexFormatElement(4, 0, VertexFormatElement.Type.INT, VertexFormatElement.Usage.UV, 2);
	public static final VertexFormat RAW_PARTICLE = rawParticleBuilder().build();

	public static VertexFormat.Builder rawParticleBuilder() {
		return VertexFormat.builder()
			.add("oPosition", VertexFormatElement.POSITION)
			.add("Position", VertexFormatElement.POSITION)
			.add("Sizes", VertexFormatElement.UV0)
			.add("UVMin", VertexFormatElement.UV0)
			.add("UVMax", VertexFormatElement.UV0)
			.add("oColor", VertexFormatElement.COLOR)
			.add("Color", VertexFormatElement.COLOR)
			.add("Rolls", VertexFormatElement.UV0)
			.add("Light", VertexFormatElement.UV2);
	}

	public static final VertexFormat IDENTITY_PARTICLE = particleFormat(null);

	public static VertexFormat particleFormat(VertexFormatElement particleId) {
		VertexFormat.Builder builder = VertexFormat.builder()
			.add("Position", VertexFormatElement.POSITION)
			.add("UV0", VertexFormatElement.UV0)
			.add("Color", IDENTITY_COLOR)
			.add("UV2", particleId == null ? IDENTITY_UV2 : VertexFormatElement.UV2);
		if (particleId != null) {
			builder.add("mc_Entity", particleId);
		}
		VertexFormat format = builder.build();
		return new IdentityParticleVertexFormat(format.getElements(),
			format.getElementAttributeNames(), builder.offsets, format.getVertexSize());
	}

	public static boolean isParticleFormat(VertexFormat format) {
		return format == DefaultVertexFormat.PARTICLE || IrisEarlyCompat.PARTICLE_ID_SUPPORTED && format == IrisCompat.PARTICLE;
	}

	private static final Map<RenderPipeline, RenderPipeline> pipelines = new Reference2ReferenceOpenHashMap<>();

	public static RenderPipeline of(RenderPipeline original, boolean translucent) {
		boolean irisFormat = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse();
		Map<RenderPipeline, RenderPipeline> cache = irisFormat ? IrisCompat.PARTICLE_PIPELINES : pipelines;
		return cache.computeIfAbsent(original, original1 -> {
			if (!isParticleFormat(original1.getVertexFormat())) {
				throw new IllegalArgumentException("Invalid vertex format");
			}
			VertexFormat format = irisFormat ? IrisCompat.IRIS_IDENTITY_PARTICLE : IDENTITY_PARTICLE;
			RenderPipeline pipeline = new RenderPipeline(
				original1.getLocation(),
				original1.getVertexShader(),
				original1.getFragmentShader(),
				original1.getShaderDefines(),
				original1.getSamplers(),
				original1.getUniforms(),
				original1.getBlendFunction(),
				original1.getDepthTestFunction(),
				original1.getPolygonMode(),
				original1.isCull(),
				original1.isWriteColor(),
				original1.isWriteAlpha(),
				original1.isWriteDepth(),
				original1.getColorLogic(),
				format,
				original1.getVertexFormatMode(),
				original1.getDepthBiasScaleFactor(),
				original1.getDepthBiasConstant(),
				original1.getSortKey());
			if (ModListHelper.IRIS_LOADED) {
				IrisCompat.assignPipeline(pipeline, translucent);
			}
			if (ModListHelper.VULKAN_MOD_0_6) {
				VkGpuDevice device = (VkGpuDevice) RenderSystem.getDevice();
				device.precompilePipeline(pipeline, null);
				if (ModListHelper.BERYL_LOADED) {
					BerylCompat.linkParticleShaderPipeline(format, pipeline);
				}
			}
			return pipeline;
		});
	}

	public static void glBindAttr(VertexFormat format, ParticleVertexBuffer buffer) {
		buffer.bind();
		if (Backends.gl.vertexAttribBinding()) {
			List<VertexFormatElement> elements = format.getElements();
			for (int i = 0, offset = 0; i < elements.size(); i++) {
				VertexFormatElement element = elements.get(i);
				GlStateManager._enableVertexAttribArray(i);
				switch (element.usage()) {
					case POSITION, GENERIC, UV -> {
						if (element.type() == VertexFormatElement.Type.FLOAT) {
							ARBVertexAttribBinding.glVertexAttribFormat(
								i, element.count(), GlConst.toGl(element.type()), false, offset);
						} else {
							ARBVertexAttribBinding.glVertexAttribIFormat(
								i, element.count(), GlConst.toGl(element.type()), offset);
						}
					}
					case NORMAL, COLOR -> ARBVertexAttribBinding.glVertexAttribFormat(
						i, element.count(), GlConst.toGl(element.type()), true, offset);
				}
				ARBVertexAttribBinding.glVertexAttribBinding(i, 0);
				offset += element.byteSize();
			}
			ARBVertexAttribBinding.glBindVertexBuffer(0, buffer.vbo, 0L, format.getVertexSize());
		} else {
			int vertexSize = format.getVertexSize();
			List<VertexFormatElement> elements = format.getElements();
			for (int i = 0, offset = 0; i < elements.size(); i++) {
				VertexFormatElement element = elements.get(i);
				GlStateManager._enableVertexAttribArray(i);

				switch (element.usage()) {
					case POSITION, GENERIC, UV -> {
						if (element.type() == VertexFormatElement.Type.FLOAT) {
							GlStateManager._vertexAttribPointer(
								i, element.count(), GlConst.toGl(element.type()), false, vertexSize, offset);
						} else {
							GlStateManager._vertexAttribIPointer(
								i, element.count(), GlConst.toGl(element.type()), vertexSize, offset);
						}
					}
					case NORMAL, COLOR -> GlStateManager._vertexAttribPointer(
						i, element.count(), GlConst.toGl(element.type()), true, vertexSize, offset);
				}
				offset += element.byteSize();
			}
		}
		ParticleVertexBuffer.unbind();
	}

	private static class IdentityParticleVertexFormat extends VertexFormat {
		private final int identityColorOffset;
		private final int identityUv2Offset;

		private IdentityParticleVertexFormat(List<VertexFormatElement> elements, List<String> names, IntList offsets, int vertexSize) {
			super(elements, names, offsets, vertexSize);
			identityColorOffset = offsets.getInt(elements.indexOf(IDENTITY_COLOR));
			identityUv2Offset = offsets.getInt(names.indexOf("UV2"));
		}

		@Override
		public int getOffset(@NonNull VertexFormatElement element) {
			if (element == IDENTITY_COLOR) {
				return identityColorOffset;
			}
			if (element == IDENTITY_UV2) {
				return identityUv2Offset;
			}
			return super.getOffset(element);
		}
	}
}
