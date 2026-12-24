package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;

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
			view.asyncparticles$setParticleCameraPos(mc.gameRenderer.getMainCamera().getPosition());
		}
		if (ClientWorldLoader.isClientRemoteTicking) {
			ci.cancel();
		}
	}

	@WrapOperation(method = "tickParticle", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/Particle;tick()V"))
	private void selectSpawnLevel(Particle instance, Operation<Void> original) {
		ClientLevel previous = ImmPtlCompat.SPAWN_LEVEL.get();
		ClientLevel level = ((IEParticle) instance).portal_getWorld();
		if (previous == level) {
			original.call(instance);
			return;
		}
		ImmPtlCompat.SPAWN_LEVEL.set(level);
		try {
			original.call(instance);
		} finally {
			ImmPtlCompat.SPAWN_LEVEL.set(previous);
		}
	}

	@ModifyArg(method = "makeParticle", index = 1, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/ParticleProvider;createParticle(Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;"))
	private ClientLevel getSpawnLevel(ClientLevel original) {
		ClientLevel level = ImmPtlCompat.SPAWN_LEVEL.get();
		return level == null ? original : level;
	}
}
