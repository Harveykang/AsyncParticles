package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.safety;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CustomParticleType.class, remap = false)
public abstract class MixinCustomParticleType {
	@ModifyExpressionValue(method = "createParticle", remap = true, order = 1500, at = @At(value = "INVOKE", remap = false,
		target = "Lnet/mehvahdjukaar/polytone/content/config/OptionHolder;get()Ljava/lang/Object;"))
	private Object guardAsyncInit(Object offThread) {
		// Polytone's pending list is main-thread-only.
		return ThreadUtil.isOnMainThread() ? offThread : false;
	}
}
