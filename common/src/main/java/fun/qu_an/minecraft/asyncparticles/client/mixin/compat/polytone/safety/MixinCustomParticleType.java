package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.safety;

import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import net.mehvahdjukaar.polytone.particle.CustomParticleType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CustomParticleType.class, remap = false)
public abstract class MixinCustomParticleType {
	@Inject(method = "setStateHack", at = @At("HEAD"), cancellable = true)
	private static void setSpawnState(BlockState state, CallbackInfo ci) {
		PolytoneCompat.SPAWN_STATE.set(state);
		ci.cancel();
	}
}
