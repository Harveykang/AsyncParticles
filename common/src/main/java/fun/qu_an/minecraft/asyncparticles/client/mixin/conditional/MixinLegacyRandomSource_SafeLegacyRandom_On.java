package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import fun.qu_an.minecraft.asyncparticles.client.addon.LegacyRandomSourceAddon;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LegacyRandomSource.class)
public abstract class MixinLegacyRandomSource_SafeLegacyRandom_On {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void onConstruct(long seed, CallbackInfo ci) {
		if (((Object) this).getClass() == LegacyRandomSource.class) {
			((LegacyRandomSourceAddon) this).asyncparticles$initWorkerSeed(seed);
		}
	}
}
