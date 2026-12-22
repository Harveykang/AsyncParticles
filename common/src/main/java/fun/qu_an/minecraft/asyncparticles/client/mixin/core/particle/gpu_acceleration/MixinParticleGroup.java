package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ParticleGroup.class)
public abstract class MixinParticleGroup {
	@ModifyExpressionValue(method = "isEmpty", at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z"))
	private boolean isEmpty(boolean original) {
		return original && (!ConfigHelper.isGpuParticles()
			|| !(this instanceof GpuParticleGroup group)
			|| group.asyncparticles$getGpuParticles().isEmpty());
	}

	@ModifyReturnValue(method = "size", at = @At("RETURN"))
	private int size(int original) {
		if (ConfigHelper.isGpuParticles() && this instanceof GpuParticleGroup group) {
			return original + group.asyncparticles$getGpuParticles().size();
		}
		return original;
	}
}
