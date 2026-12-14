package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.opallight;

import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, priority = 9999)
public abstract class MixinParticleEngine_Late {
	@Inject(method = "destroy",
		at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/phys/shapes/VoxelShape;forAllBoxes(Lnet/minecraft/world/phys/shapes/Shapes$DoubleLineConsumer;)V"))
	private void fixBlackDestroyParticle2(CallbackInfo ci) {
		if (ThreadUtil.isOnMainThread() && ConfigHelper.isGpuParticles() && ConfigHelper.isOpalLightDestructionColorPrediction()) {
			OpalLightCompat.endDestroy();
		}
	}
}
