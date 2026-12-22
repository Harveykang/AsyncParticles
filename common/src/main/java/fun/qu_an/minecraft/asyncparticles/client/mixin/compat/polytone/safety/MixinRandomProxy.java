package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.safety;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.RealThreadLocalRandomSource;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.common.expressions.proxies.RandomProxy")
public abstract class MixinRandomProxy {
	@WrapOperation(method = "<clinit>", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/util/RandomSource;createNewThreadLocalInstance()Lnet/minecraft/util/RandomSource;"))
	private static RandomSource createGlobalRandom(Operation<RandomSource> original) {
		return new RealThreadLocalRandomSource(ThreadUtil::isOnMainThread);
	}
}
