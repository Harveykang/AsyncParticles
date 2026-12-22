package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleType;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Queue;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.content.particle.custom.ExclusionGrid", remap = false)
public abstract class MixinExclusionGrid {
	/**
	 * Polytone 26.3-6.9.2+.
	 * @see MixinCustomParticleType#selectExclusionQueue
	 */
	@ModifyReceiver(method = "<init>(Lnet/mehvahdjukaar/polytone/content/particle/custom/CustomParticleType;)V",
		require = 0, expect = 0, at = @At(value = "INVOKE", target = "Ljava/util/Queue;iterator()Ljava/util/Iterator;"))
	private Queue<?> selectExclusionQueue(Queue<?> queue, @Local(argsOnly = true) CustomParticleType type, @Local ParticleGroup<?> group) {
		if (ConfigHelper.isPolytoneGpuRendering() && group instanceof GpuParticleGroup gpuGroup
			&& ((PolytoneParticleTypeAddon) type).asyncparticles$isSimpleQuad()) {
			return gpuGroup.asyncparticles$getGpuParticles();
		}
		return queue;
	}
}
