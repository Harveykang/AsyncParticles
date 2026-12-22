package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = QuadParticleGroup.class, priority = 1500)
public abstract class MixinQuadParticleGroup_ImmPtl {
	@Dynamic
	@TargetHandler(mixin = "org.mesdag.particlestorm.mixin.QuadParticleGroupMixin", name = "particlestorm$extractLocalSpaceRenderState")
	@WrapWithCondition(method = "@MixinSquared:Handler", remap = false, require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/SingleQuadParticle;extract(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lnet/minecraft/client/Camera;F)V"))
	private boolean shouldExtract(SingleQuadParticle particle, QuadParticleRenderState state, Camera camera, float partialTick) {
		return ImmPtlCompat.shouldExtractParticle(particle, partialTick);
	}
}
