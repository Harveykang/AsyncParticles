package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.always;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticlesManager;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CustomParticlesManager.class, remap = false)
public abstract class MixinCustomParticlesManager {
	@Dynamic
	@Inject(method = "exclusionGrid", at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
	private void skipAsyncExclusion(CallbackInfoReturnable<?> cir) {
		if (!ThreadUtil.isOnMainThread()) {
			cir.setReturnValue(null);
		}
	}
}
