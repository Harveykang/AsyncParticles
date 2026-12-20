package fun.qu_an.minecraft.asyncparticles.client.mixin.fabric.compat.particlestorm;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, priority = 2000)
public abstract class MixinParticleEngine_Late {
	@Inject(method = "clearParticles", at = @At("HEAD"))
	private void releaseRenderer(CallbackInfo ci) {
		if ((Object) this == Minecraft.getInstance().particleEngine) {
			ParticleStormCompat.release();
		}
	}
}
