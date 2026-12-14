package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.sound.ParticleSoundEmitter;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ParticleSoundEmitter.class, remap = false)
public abstract class MixinParticleSoundEmitter {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", remap = true, target =
		"Lnet/minecraft/world/level/Level;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"))
	private void playOnMain(Level level, double x, double y, double z, SoundEvent sound, SoundSource source,
		float volume, float pitch, boolean distanceDelay, Operation<Void> original) {
		if (ThreadUtil.isOnMainThread()) {
			original.call(level, x, y, z, sound, source, volume, pitch, distanceDelay);
		} else {
			PolytoneCompat.deferToMain(() -> original.call(level, x, y, z, sound, source, volume, pitch, distanceDelay));
		}
	}
}
