package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.bawnorton.mixinsquared.TargetHandler;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 1500)
public class MixinLevelRenderer {
	@Dynamic
	@TargetHandler(mixin = "qouteall.imm_ptl.core.mixin.client.render.MixinLevelRenderer", name = "ip_renderPortalsBeforeTranslucent")
	@Inject(method = "@MixinSquared:Handler", remap = false, require = 0, expect = 0, at = @At("RETURN"))
	private void restoreParticleView(CallbackInfo ci) {
		asyncparticles$restoreParticleView();
	}

	@Dynamic
	@TargetHandler(mixin = "qouteall.imm_ptl.core.mixin.client.render.MixinLevelRenderer", name = "ip_onAfterSolidPass")
	@Inject(method = "@MixinSquared:Handler", remap = false, require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lqouteall/imm_ptl/core/render/renderer/PortalRenderer;onBeforeTranslucentRendering(Lorg/joml/Matrix4f;)V", shift = At.Shift.AFTER))
	private void restoreParticleViewFork(CallbackInfo ci) {
		asyncparticles$restoreParticleView();
	}

	@Unique
	private static void asyncparticles$restoreParticleView() {
		// Nested views reuse the compute target. Restore the parent before either translucent pass opens.
		if (ConfigHelper.isGpuParticles()) {
			GpuParticleBehavior.getInstance().compute();
		}
	}
}
