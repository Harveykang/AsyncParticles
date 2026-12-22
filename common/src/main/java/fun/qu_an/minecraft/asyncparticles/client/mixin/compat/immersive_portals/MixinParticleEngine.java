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
	private void onTick(CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level instanceof ImmPtlCompat.ParticleView view) {
			view.asyncparticles$setParticleCameraPos(mc.gameRenderer.getMainCamera().position());
		}
		if (ClientWorldLoader.isClientRemoteTicking) {
			ci.cancel();
		}
	}

	@ModifyArg(method = "makeParticle", index = 1, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/ParticleProvider;createParticle(Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/util/RandomSource;)Lnet/minecraft/client/particle/Particle;"))
	private ClientLevel getSpawnLevel(ClientLevel original) {
		ClientLevel level = ImmPtlCompat.SPAWN_LEVEL.get();
		return level == null ? original : level;
	}
}
