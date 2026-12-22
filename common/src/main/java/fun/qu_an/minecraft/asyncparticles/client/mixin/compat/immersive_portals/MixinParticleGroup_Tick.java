package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;

@Mixin(ParticleGroup.class)
public abstract class MixinParticleGroup_Tick {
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
}
