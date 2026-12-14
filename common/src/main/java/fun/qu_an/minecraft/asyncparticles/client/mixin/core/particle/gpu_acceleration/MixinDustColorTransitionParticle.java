package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.DustColorTransitionParticle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DustColorTransitionParticle.class)
public abstract class MixinDustColorTransitionParticle extends TextureSheetParticle implements GpuParticleAddon {
	protected MixinDustColorTransitionParticle(ClientLevel level, double x, double y, double z) {
		super(level, x, y, z);
	}

	@Shadow
	protected abstract void lerpColors(float partialTickTime);

	@ModifyExpressionValue(method = "lerpColors", at = {
		@At(value = "INVOKE", target = "Lorg/joml/Vector3f;x()F", remap = false),
		@At(value = "INVOKE", target = "Lorg/joml/Vector3f;y()F", remap = false),
		@At(value = "INVOKE", target = "Lorg/joml/Vector3f;z()F", remap = false)
	})
	private static float clampExtrapolatedColor(float value, @Local(argsOnly = true) float partialTick) {
		return partialTick > 1f ? Mth.clamp(value, 0f, 1f) : value;
	}

	public int asyncparticles$getOColor() {
		lerpColors(0f);
		return FastColor.ABGR32.color( // ABGR
			(int) (alpha * 255.0f),
			(int) (bCol * 255.0f),
			(int) (gCol * 255.0f),
			(int) (rCol * 255.0f));
	}

	public int asyncparticles$getColor(int oColor) {
		lerpColors(1f);
		return FastColor.ABGR32.color( // ABGR
			oColor >>> 24,
			(int) (bCol * 255.0f),
			(int) (gCol * 255.0f),
			(int) (rCol * 255.0f));
	}
}
