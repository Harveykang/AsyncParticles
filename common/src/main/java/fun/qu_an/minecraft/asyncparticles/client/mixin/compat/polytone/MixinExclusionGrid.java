package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleTypeAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleType;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.content.particle.custom.ExclusionGrid", remap = false)
public abstract class MixinExclusionGrid {
	/**
	 * Polytone 5.3.9+.
	 * @see MixinCustomParticleType#selectExclusionQueue
	 */
	@ModifyReceiver(method = "<init>(Lnet/mehvahdjukaar/polytone/content/particle/custom/CustomParticleType;)V",
		require = 0, expect = 0, at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
	private Map<?, ?> selectExclusionQueue(Map<?, ?> queues, Object layer, @Local(argsOnly = true) CustomParticleType type) {
		if (ConfigHelper.isPolytoneGpuRendering() && layer != ParticleRenderType.CUSTOM
			&& ((PolytoneParticleTypeAddon) type).asyncparticles$isSimpleQuad()) {
			return GpuParticleBehavior.getInstance().getGpuParticles();
		}
		return queues;
	}
}
