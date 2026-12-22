package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.renderpearl.api.vertex.VertexFormat;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.iris.IrisEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.ParticleTransformFeedbackShader;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;

import java.util.Collection;

public class ParticlePipeline implements IGlParticlePipeline<ParticlePipeline.State>,
	IVkParticlePipeline<ParticlePipeline.State> {
	private static final VertexFormat BASE_INPUT = GpuParticlePipelines.RAW_PARTICLE;
	public static final VertexFormat INPUT = IParticleBatchStrategy.inputFormat(BASE_INPUT);
	private static final VertexFormat IRIS_INPUT = IrisEarlyCompat.PARTICLE_ID_SUPPORTED ? IrisCompat.withParticleId(INPUT) : null;

	@Override
	public VertexFormat getInputFormat() {
		return IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse() ? IRIS_INPUT : INPUT;
	}

	@Override
	public boolean updateInputFormat(State state) {
		if (!IrisEarlyCompat.PARTICLE_ID_SUPPORTED) {
			return false;
		}
		boolean needsParticleId = IrisCompat.isShaderPackInUse();
		if (needsParticleId == state.needsParticleId) {
			return false;
		}
		AsyncTickBehavior.getInstance().awaitParticleTasks();
		state.needsParticleId = needsParticleId;
		return true;
	}

	@Override
	public State createContext() {
		return new State();
	}

	@Override
	public int extractBatch(State state,
							Collection<? extends SingleQuadParticle> particles,
							LayerBatch batch,
							long address,
							long bufferAddress,
							Vec3 cameraPos,
							boolean appending) {
		boolean needsParticleId = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && state.needsParticleId;
		int vertexSize = (needsParticleId ? IRIS_INPUT : INPUT).getVertexSize();
		LayerBatch.ExtraData extra = batch.extraData;
		int baseSize = extra == null ? vertexSize : vertexSize - extra.size;
		Vec3 origin = batch.positionOrigin(cameraPos);
		final double cx = origin.x;
		final double cy = origin.y;
		final double cz = origin.z;
		int count = 0;
		for (SingleQuadParticle particle : particles) {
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
			if (needsParticleId) {
				MemoryUtil.memPutInt(address + 68L, IrisCompat.getParticleId(particle));
			}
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
		private boolean needsParticleId = IrisEarlyCompat.PARTICLE_ID_SUPPORTED && IrisCompat.isShaderPackInUse();
	}
}
