package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleGroupAddition;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = QuadParticleGroup.class, priority = 1500)
public abstract class MixinQuadParticleGroup {
	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/SingleQuadParticle;extract(Lnet/minecraft/client/renderer/state/QuadParticleRenderState;Lnet/minecraft/client/Camera;F)V"))
	private boolean skipGpuParticle(SingleQuadParticle particle, QuadParticleRenderState state, Camera camera, float partialTick) {
		return !(particle instanceof ParticleStormParticle storm) || !ParticleStormCompat.isGpuParticle(storm.asyncparticles$getGpuGeneration());
	}

	@Dynamic
	@TargetHandler(mixin = "org.mesdag.particlestorm.mixin.QuadParticleGroupMixin", name = "particlestorm$extractLocalSpaceRenderState")
	@WrapOperation(method = "@MixinSquared:Handler", remap = false, require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/SingleQuadParticle;extract(Lnet/minecraft/client/renderer/state/QuadParticleRenderState;Lnet/minecraft/client/Camera;F)V"))
	private void extractAlive(SingleQuadParticle particle, QuadParticleRenderState state, Camera camera, float partialTick, Operation<Void> original) {
		if (!particle.isAlive() || !skipGpuParticle(particle, state, camera, partialTick)) {
			return;
		}
		if (!ImmPtlEarlyCompat.AVAILABLE && ParticleCoreEarlyCompat.RENDER_DISTANCE_ENABLED
			&& !ParticleCoreCompat.shouldExtractParticle(particle, camera.position())) {
			return;
		}
		if (((ParticleGroupAddition) this).asyncparticles$canTickAsync() && !ConfigHelper.isGpuOnlyAsyncParticleTick()
			&& !((ParticleAddon) particle).asyncparticles$isTicked()) {
			partialTick += 1f;
		}
		original.call(particle, state, camera, partialTick);
	}
}
