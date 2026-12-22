package fun.qu_an.minecraft.asyncparticles.client.compat.iris;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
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
		VertexFormatElement particleId = null;
		try {
			if (IrisVertexFormats.class.getField("PARTICLE").get(null) instanceof VertexFormat particle) {
				int index = particle.getElementAttributeNames().indexOf("mc_Entity");
				if (index >= 0) {
					VertexFormatElement element = particle.getElements().get(index);
					if (element.type() == VertexFormatElement.Type.USHORT && element.count() == 2) {
						format = particle;
						particleId = element;
						getter = MethodHandles.publicLookup().findVirtual(SingleQuadParticle.class, "iris$getParticleId", MethodType.methodType(int.class));
					}
				}
			}
		} catch (Throwable ignored) {
		}
		PARTICLE = format;
		GET_PARTICLE_ID = getter;
		IRIS_RAW_PARTICLE = getter != null ? withParticleId(GpuParticlePipelines.RAW_PARTICLE) : null;
		IRIS_IDENTITY_PARTICLE = getter != null ? GpuParticlePipelines.particleFormat(particleId) : null;
	}

	public static VertexFormat withParticleId(VertexFormat input) {
		VertexFormat.Builder builder = VertexFormat.builder();
		for (int i = 0; i < input.getElements().size(); i++) {
			String name = input.getElementAttributeNames().get(i);
			builder.add(name, name.equals("Light") ? GpuParticlePipelines.IDENTITY_UV2 : input.getElements().get(i));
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
