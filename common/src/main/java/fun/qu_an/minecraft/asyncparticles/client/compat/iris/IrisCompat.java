package fun.qu_an.minecraft.asyncparticles.client.compat.iris;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pipeline.IrisPipelines;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.RenderPipelines;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

public class IrisCompat {
	public static final VertexFormat PARTICLE;
	static final MethodHandle GET_PARTICLE_ID;
	public static final VertexFormat IRIS_RAW_PARTICLE;
	public static final VertexFormat IRIS_IDENTITY_PARTICLE;
	public static final Map<RenderPipeline, RenderPipeline> PARTICLE_PIPELINES = new Reference2ReferenceOpenHashMap<>();

	static {
		VertexFormat format = null;
		MethodHandle getter = null;
		try {
			if (IrisVertexFormats.class.getField("PARTICLE").get(null) instanceof VertexFormat particle
				&& particle.contains("mc_Entity") && particle.getElement("mc_Entity").format() == GpuFormat.RG16_UINT) {
				format = particle;
				getter = MethodHandles.publicLookup().findVirtual(SingleQuadParticle.class, "iris$getParticleId", MethodType.methodType(int.class));
			}
		} catch (Throwable _) {
		}
		PARTICLE = format;
		GET_PARTICLE_ID = getter;
		IRIS_RAW_PARTICLE = getter != null ? withParticleId(GpuParticlePipelines.RAW_PARTICLE) : null;
		IRIS_IDENTITY_PARTICLE = getter != null ? GpuParticlePipelines.particleBuilder()
			.addAttribute("UV2", GpuFormat.RG16_SINT)
			.addAttribute("mc_Entity", GpuFormat.RG16_UINT).build() : null;
	}

	public static VertexFormat withParticleId(VertexFormat input) {
		VertexFormat.Builder builder = VertexFormat.builder(0);
		for (VertexFormatElement element : input.getElements()) {
			builder.addAttribute(element.name(), element.name().equals("Light") ? GpuFormat.RG32_SINT : element.format());
		}
		return builder.build();
	}

	public static boolean isShaderPackInUse() {
		return IrisApi.getInstance().isShaderPackInUse();
	}

	public static void assignPipeline(RenderPipeline pipeline, boolean translucent) {
		IrisPipelines.copyPipeline(translucent ? RenderPipelines.TRANSLUCENT_PARTICLE : RenderPipelines.OPAQUE_PARTICLE, pipeline);
	}

	public static int getParticleId(SingleQuadParticle particle) {
		try {
			return (int) GET_PARTICLE_ID.invokeExact(particle);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}
}
