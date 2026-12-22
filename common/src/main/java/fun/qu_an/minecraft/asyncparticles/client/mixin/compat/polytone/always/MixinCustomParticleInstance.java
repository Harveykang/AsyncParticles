package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.always;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleInstance;
import net.minecraft.world.level.block.state.BlockState;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CustomParticleInstance.class)
public abstract class MixinCustomParticleInstance {
	@SuppressWarnings("UnqualifiedMemberReference")
	@ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD", remap = false,
		target = "Lnet/mehvahdjukaar/polytone/content/particle/custom/CustomParticleInstance;STATE_HACK", // Fabric remap fix
		opcode = Opcodes.GETSTATIC))
	private BlockState getSpawnState(BlockState original) {
		return PolytoneCompat.SPAWN_STATE.get();
	}

	@Inject(method = "setStateHack", at = @At("HEAD"), cancellable = true, remap = false)
	private static void setSpawnState(BlockState state, CallbackInfo ci) {
		PolytoneCompat.SPAWN_STATE.set(state);
		ci.cancel();
	}
}
