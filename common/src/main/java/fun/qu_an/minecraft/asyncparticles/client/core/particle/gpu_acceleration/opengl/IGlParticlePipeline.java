package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticlePipeline;

public interface IGlParticlePipeline<C> extends IParticlePipeline<C> {
	ParticleTransformFeedbackShader getGlShader(C context);
}
