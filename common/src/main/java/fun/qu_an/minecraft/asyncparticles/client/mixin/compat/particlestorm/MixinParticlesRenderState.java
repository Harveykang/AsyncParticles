package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticlesRenderState.class)
public class MixinParticlesRenderState {
	@Inject(method = "submit", order = 1500, at = @At("RETURN"))
	private void submitStorm(SubmitNodeStorage submitNodeStorage, CameraRenderState camera, CallbackInfo ci) {
		ParticleStormCompat.submit(submitNodeStorage);
	}
}
