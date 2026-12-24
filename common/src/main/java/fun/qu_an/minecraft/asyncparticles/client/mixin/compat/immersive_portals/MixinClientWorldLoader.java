package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;

@Mixin(value = ClientWorldLoader.class, remap = false)
public class MixinClientWorldLoader {
	@Inject(method = "disposeDimensionDynamically", at = @At("HEAD"), require = 0, expect = 0)
	private static void beforeDimensionRemoved(CallbackInfo ci) {
		AsyncTickBehavior.getInstance().awaitParticleTasks();
	}

	@Inject(method = "disposeDimensionDynamically", at = @At("RETURN"), require = 0, expect = 0)
	private static void onDimensionRemoved(CallbackInfo ci, @Local(ordinal = 0) ClientLevel clientWorld) {
		ImmPtlCompat.clearParticles(clientWorld);
	}
}
