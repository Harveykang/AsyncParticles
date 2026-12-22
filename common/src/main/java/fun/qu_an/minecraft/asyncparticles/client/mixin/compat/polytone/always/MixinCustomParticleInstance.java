package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.always;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import net.mehvahdjukaar.polytone.particle.CustomParticleType;
import net.minecraft.world.level.block.state.BlockState;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CustomParticleType.Instance.class)
public abstract class MixinCustomParticleInstance {
	@SuppressWarnings("UnqualifiedMemberReference")
	@ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD", remap = false,
		target = "Lnet/mehvahdjukaar/polytone/particle/CustomParticleType;STATE_HACK", // Fabric remap fix
		opcode = Opcodes.GETSTATIC))
	private BlockState getSpawnState(BlockState original) {
		return PolytoneCompat.SPAWN_STATE.get();
	}
}
