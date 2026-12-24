package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, priority = 1500)
public abstract class MixinParticleEngine_ClearParticles_Late {
	@Inject(method = "clearParticles", at = @At("HEAD"))
	private void onClearParticles(CallbackInfo ci) {
		ParticleHelper.onClearParticles((ParticleEngine) (Object) this);
	}
}
