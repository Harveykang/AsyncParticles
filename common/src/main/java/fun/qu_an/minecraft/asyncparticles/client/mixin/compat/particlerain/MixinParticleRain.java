package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlerain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pigcart.particlerain.ParticleRain;
import pigcart.particlerain.ParticleSpawner;
import pigcart.particlerain.config.ConfigManager;

@Mixin(ParticleRain.class)
public class MixinParticleRain {
	@WrapOperation(method = "getDebugLines", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lpigcart/particlerain/ParticleSpawner;getHeight(Lnet/minecraft/client/multiplayer/ClientLevel;II)I"))
	private static int getDebugHeight(ClientLevel level, int x, int z, Operation<Integer> original) {
		if (!ConfigManager.getConfig().compat.weatherIgnoreBlocks.getEntries().isEmpty()) {
			return ParticleSpawner.calculateHeight(level, x, z);
		}
		return original.call(level, x, z);
	}
}
