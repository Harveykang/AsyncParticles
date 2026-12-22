package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.always;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.common.exp.impl.ParticleContextExpression", remap = false)
public abstract class MixinParticleContextExpression {
	@ModifyArg(method = "<init>(Ljava/lang/String;Z)V", index = 1, require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/mehvahdjukaar/polytone/common/exp/PolytoneExpression;<init>(Ljava/lang/String;Z)V"))
	private static boolean useConcurrentExpression(boolean concurrent) {
		return true;
	}
}
