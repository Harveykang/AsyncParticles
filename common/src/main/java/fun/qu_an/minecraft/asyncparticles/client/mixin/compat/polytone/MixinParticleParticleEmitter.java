package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.particle.ParticleParticleEmitter;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ParticleParticleEmitter.class, remap = false)
public abstract class MixinParticleParticleEmitter {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", remap = true, target =
		"Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
	private void spawnOnMain(Level level, ParticleOptions options, double x, double y, double z,
		double dx, double dy, double dz, Operation<Void> original) {
		if (ThreadUtil.isOnMainThread()) {
			original.call(level, options, x, y, z, dx, dy, dz);
		} else {
			PolytoneCompat.deferToMain(() -> original.call(level, options, x, y, z, dx, dy, dz));
		}
	}
}
