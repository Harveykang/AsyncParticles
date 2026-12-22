package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Queue;

@Mixin(ParticleGroup.class)
public abstract class MixinParticleGroup {
	@ModifyExpressionValue(method = "isEmpty", at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z"))
	private boolean isEmpty(boolean original) {
		return original && (!ConfigHelper.isGpuParticles()
			|| !(this instanceof GpuParticleGroup group)
			|| group.asyncparticles$getGpuParticles().isEmpty());
	}

	@ModifyExpressionValue(method = "add", at = @At(value = "INVOKE", target = "Ljava/util/Queue;size()I"))
	private int injectAdd(int original) {
		if (!(this instanceof GpuParticleGroup gpuParticleGroup)) {
			return original;
		}
		return gpuParticleGroup.asyncparticles$getGpuParticles().size() + original;
	}

	@WrapOperation(method = "add", at = @At(value = "INVOKE", target = "Ljava/util/Queue;add(Ljava/lang/Object;)Z"))
	private boolean wrapAddToQueue(Queue<?> instance, Object particle, Operation<Boolean> original) {
		if (ConfigHelper.isGpuParticles() && AsyncTickBehavior.getInstance().isParticlePhase()
			&& this instanceof GpuParticleGroup gpuParticleGroup
			&& particle instanceof SingleQuadParticle sqp
			&& GpuParticleBehavior.getInstance().canRenderFast(sqp)) {
			GpuParticleBehavior.getInstance().onAddGpu(sqp);
			return gpuParticleGroup.asyncparticles$getGpuParticles().add(sqp);
		}
		return original.call(instance, particle);
	}

	@ModifyReturnValue(method = "size", at = @At("RETURN"))
	private int size(int original) {
		if (ConfigHelper.isGpuParticles() && this instanceof GpuParticleGroup group) {
			return original + group.asyncparticles$getGpuParticles().size();
		}
		return original;
	}
}
