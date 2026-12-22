package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cosycritters;

import fun.qu_an.minecraft.asyncparticles.client.compat.cosycritters.CosyCrittersCompat;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import pigcart.cosycritters.particle.SpiderParticle;

@Mixin(SpiderParticle.class)
public class MixinSpiderParticle {
	@Redirect(method = "<init>", require = 0, expect = 0, at = @At(value = "FIELD", remap = false,
		target = "Lpigcart/cosycritters/CosyCritters;spiders:I", opcode = Opcodes.PUTSTATIC))
	private void incrementSpiders(int value) {
		CosyCrittersCompat.SPIDERS.getAndAdd(1);
	}

	@Redirect(method = "remove", require = 0, expect = 0, at = @At(value = "FIELD", remap = false,
		target = "Lpigcart/cosycritters/CosyCritters;spiders:I", opcode = Opcodes.PUTSTATIC))
	private void decrementSpiders(int value) {
		CosyCrittersCompat.SPIDERS.getAndAdd(-1);
	}
}
