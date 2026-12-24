package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TrackingEmitter;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;

@Mixin(TrackingEmitter.class)
public abstract class MixinTrackingEmitter {
	@WrapMethod(method = "tick")
	private void tick(Operation<Void> original) {
		ClientLevel previous = ImmPtlCompat.SPAWN_LEVEL.get();
		ClientLevel level = ((IEParticle) this).portal_getWorld();
		if (previous == level) {
			original.call();
			return;
		}
		ImmPtlCompat.SPAWN_LEVEL.set(level);
		try {
			original.call();
		} finally {
			ImmPtlCompat.SPAWN_LEVEL.set(previous);
		}
	}
}
