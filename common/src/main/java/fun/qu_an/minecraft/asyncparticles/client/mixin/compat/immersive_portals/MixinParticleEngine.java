package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;

@Mixin(value = ParticleEngine.class)
public class MixinParticleEngine {
	/**
	 * Pairs with the cancellation of ImmPtl's onTickParticle to avoid double ticking.
	 * @see fun.qu_an.minecraft.asyncparticles.client.coremod.cancellers.AsyncParticlesMixinMemberCanceller#shouldCancelMethod
	 */
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void onRemoteTick(CallbackInfo ci) {
		if (ClientWorldLoader.isClientRemoteTicking) {
			Minecraft mc = Minecraft.getInstance();
			((ImmPtlCompat.RemoteView) mc.level).asyncparticles$setRemoteCameraPos(mc.gameRenderer.getMainCamera().getPosition());
			ci.cancel();
		}
	}

	@ModifyArg(method = "makeParticle", index = 1, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/ParticleProvider;createParticle(Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;"))
	private ClientLevel getSpawnLevel(ClientLevel original) {
		ClientLevel level = ImmPtlCompat.SPAWN_LEVEL.get();
		return level == null ? original : level;
	}
}
