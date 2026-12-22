package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public class MixinParticleEngine {
	@Inject(method = "extract", at = @At("HEAD"))
	private void captureFrustum(ParticlesRenderState state, Frustum frustum, Camera camera, float partialTick, CallbackInfo ci) {
		if (camera == Minecraft.getInstance().gameRenderer.getMainCamera()) {
			PolytoneCompat.captureFrustum(frustum);
		}
	}
}
