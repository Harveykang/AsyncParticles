package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cosycritters;

import fun.qu_an.minecraft.asyncparticles.client.compat.cosycritters.CosyCrittersCompat;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import pigcart.cosycritters.particle.MothParticle;

@Mixin(MothParticle.class)
public class MixinMothParticle {
	@Redirect(method = "<init>", require = 0, expect = 0, at = @At(value = "FIELD", remap = false,
		target = "Lpigcart/cosycritters/CosyCritters;moths:I", opcode = Opcodes.PUTSTATIC))
	private void incrementMoths(int value) {
		CosyCrittersCompat.MOTHS.getAndAdd(1);
	}

	@Redirect(method = "remove", require = 0, expect = 0, at = @At(value = "FIELD", remap = false,
		target = "Lpigcart/cosycritters/CosyCritters;moths:I", opcode = Opcodes.PUTSTATIC))
	private void decrementMoths(int value) {
		CosyCrittersCompat.MOTHS.getAndAdd(-1);
	}
}
