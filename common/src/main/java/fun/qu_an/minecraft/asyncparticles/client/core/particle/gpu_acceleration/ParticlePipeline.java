package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;

import java.util.Collection;

public class ParticlePipeline implements IGlParticlePipeline<ParticlePipeline.State>,
	IVkParticlePipeline<ParticlePipeline.State> {
	public static final VertexFormat INPUT = IParticleBatchStrategy.inputFormat(ParticleVertexFormats.RAW_PARTICLE);

	@Override
	public VertexFormat getInputFormat() {
		return INPUT;
	}

	@Override
	public State createContext() {
		return new State();
	}

	@Override
	public int extractBatch(State state,
							Collection<? extends TextureSheetParticle> particles,
							LayerBatch batch,
							long address,
							long bufferAddress,
							Vec3 cameraPos,
							boolean appending) {
		int vertexSize = INPUT.getVertexSize();
		LayerBatch.ExtraData extra = batch.extraData;
		int baseSize = extra == null ? vertexSize : vertexSize - extra.size;
		Vec3 origin = batch.positionOrigin(cameraPos);
		final double cx = origin.x;
		final double cy = origin.y;
		final double cz = origin.z;
		int count = 0;
		for (TextureSheetParticle particle : particles) {
			GpuParticleAddon gpuParticle = (GpuParticleAddon) particle;
			// Appends keep the visibility decision made when queued.
			if (!appending && (!particle.isAlive() || !IParticleRenderer.shouldRenderParticle(gpuParticle, cameraPos))) {
				continue;
			}

			// Preserve getter order: some modded particles depend on it.
			MemoryUtil.memPutFloat(address, (float) (gpuParticle.asyncparticles$getXo() - cx));
			MemoryUtil.memPutFloat(address + 4L, (float) (gpuParticle.asyncparticles$getYo() - cy));
			MemoryUtil.memPutFloat(address + 8L, (float) (gpuParticle.asyncparticles$getZo() - cz));
			MemoryUtil.memPutFloat(address + 12L, (float) (gpuParticle.asyncparticles$getX() - cx));
			MemoryUtil.memPutFloat(address + 16L, (float) (gpuParticle.asyncparticles$getY() - cy));
			MemoryUtil.memPutFloat(address + 20L, (float) (gpuParticle.asyncparticles$getZ() - cz));
			MemoryUtil.memPutFloat(address + 24L, gpuParticle.asyncparticles$getQuadSize(0f));
			int oColor = gpuParticle.asyncparticles$getOColor();
			MemoryUtil.memPutInt(address + 48L, oColor);
			MemoryUtil.memPutFloat(address + 56L, gpuParticle.asyncparticles$getORoll());
			MemoryUtil.memPutInt(address + 64L, appending ? gpuParticle.asyncparticles$getCachedLight()
				: gpuParticle.asyncparticles$getGpuLightCoords(0f));
			MemoryUtil.memPutFloat(address + 32L, gpuParticle.asyncparticles$getU0());
			MemoryUtil.memPutFloat(address + 36L, gpuParticle.asyncparticles$getV0());
			MemoryUtil.memPutFloat(address + 40L, gpuParticle.asyncparticles$getU1());
			MemoryUtil.memPutFloat(address + 44L, gpuParticle.asyncparticles$getV1());
			MemoryUtil.memPutFloat(address + 28L, gpuParticle.asyncparticles$getQuadSize(1f));
			MemoryUtil.memPutInt(address + 52L, gpuParticle.asyncparticles$getColor(oColor));
			MemoryUtil.memPutFloat(address + 60L, gpuParticle.asyncparticles$getRoll());
			if (extra != null) {
				extra.extract(particle, address + baseSize);
			}

			gpuParticle.asyncparticles$postTick(address, appending);

			MemoryUtil.memCopy(address, bufferAddress, vertexSize);
			bufferAddress += vertexSize;
			count++;
		}
		return count;
	}

	@Override
	public ParticleTransformFeedbackShader getGlShader(State state) {
		return ParticleTransformFeedbackShader.getInstance();
	}

	public static class State {
	}
}
