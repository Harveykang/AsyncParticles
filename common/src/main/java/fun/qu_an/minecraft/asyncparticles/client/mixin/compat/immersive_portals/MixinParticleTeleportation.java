package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "qouteall.imm_ptl.core.teleportation.ParticleTeleportation", remap = false)
public class MixinParticleTeleportation {
	@ModifyReturnValue(method = "canCrossMore()Z", at = @At("RETURN"), require = 0, expect = 0)
	private static boolean canCrossMore(boolean original) {
		return original && ThreadUtil.isOnMainThread();
	}
}
