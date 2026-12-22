package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Queue;

@Mixin(QuadParticleGroup.class)
public abstract class MixinQuadParticleGroup extends ParticleGroup<SingleQuadParticle> implements GpuParticleGroup {
	@Shadow
	@Final
	private QuadParticleRenderState particleTypeRenderState;
	@Unique
	private final Queue<SingleQuadParticle> asyncparticles$gpuParticles = ParticleHelper.newParticleQueue();

	protected MixinQuadParticleGroup(ParticleEngine engine) {
		super(engine);
	}

	@Override
	public Queue<SingleQuadParticle> asyncparticles$getGpuParticles() {
		return asyncparticles$gpuParticles;
	}

	@Override
	public QuadParticleRenderState asyncparticles$clearCpuRenderState() {
		particleTypeRenderState.clear();
		return particleTypeRenderState;
	}

	@Override
	public void asyncparticles$removeDeadGpuParticles() {
		AsyncTickBehavior.getInstance().doParticlesRemoveIf(engine, asyncparticles$gpuParticles, true);
	}
}
