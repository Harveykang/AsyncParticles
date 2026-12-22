package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuQuadParticleRenderState;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

	@Inject(method = "<init>", at = @At("RETURN"))
	private void onInit(CallbackInfo ci) {
		((GpuQuadParticleRenderState) particleTypeRenderState).asyncparticles$setGroup((QuadParticleGroup) (Object) this);
	}

	@ModifyReturnValue(method = "extractRenderState", at = @At("RETURN"))
	private ParticleGroupRenderState bindParticleGroup(ParticleGroupRenderState state) {
		if (state instanceof GpuQuadParticleRenderState quads && quads.asyncparticles$getGroup() == null) {
			quads.asyncparticles$setGroup((QuadParticleGroup) (Object) this);
		}
		return state;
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
