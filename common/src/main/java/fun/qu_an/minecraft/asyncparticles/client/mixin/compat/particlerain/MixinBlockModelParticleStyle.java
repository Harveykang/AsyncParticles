package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlerain;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import pigcart.particlerain.config.ParticleData;

@Pseudo
@Mixin(targets = "pigcart.particlerain.config.ParticleData$ParticleStyle$2", remap = false)
public class MixinBlockModelParticleStyle {
	@WrapMethod(method = "spawn")
	private void wrapSpawn(ClientLevel level, double x, double y, double z, ParticleData data, Operation<Void> original) {
		if (ThreadUtil.isOnParticleThread()) {
			ThreadUtil.enqueueClientTask(() -> {
				if (LevelBundle.isLevelAvailable(level)) {
					original.call(level, x, y, z, data);
				}
			});
		} else {
			original.call(level, x, y, z, data);
		}
	}
}
