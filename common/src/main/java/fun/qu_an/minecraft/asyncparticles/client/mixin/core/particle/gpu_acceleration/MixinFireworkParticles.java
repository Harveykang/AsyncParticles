package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.FireworkParticles;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

public class MixinFireworkParticles {
	@Mixin(FireworkParticles.SparkParticle.class)
	public static abstract class SparkParticle extends TextureSheetParticle implements GpuParticleAddon {
		@Shadow
		private boolean flicker;

		protected SparkParticle(ClientLevel level, double x, double y, double z) {
			super(level, x, y, z);
		}

		@Override
		public boolean asyncparticles$shouldRender() {
			return !this.flicker || this.age < this.lifetime / 3 || (this.age + this.lifetime) / 3 % 2 == 0;
		}
	}

	@Mixin(FireworkParticles.OverlayParticle.class)
	public static abstract class OverlayParticle extends TextureSheetParticle implements GpuParticleAddon {
		protected OverlayParticle(ClientLevel level, double x, double y, double z) {
			super(level, x, y, z);
		}

		@ModifyArg(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/particle/FireworkParticles$OverlayParticle;setAlpha(F)V"))
		// Forge does not support a static
		private float clampExtrapolatedAlpha(float alpha, @Local(argsOnly = true) float partialTick) {
			return partialTick > 1f ? Mth.clamp(alpha, 0f, 1f) : alpha;
		}

		public int asyncparticles$getOColor() {
			float alpha = 0.6F - (this.age - 1) * 0.125f;
			return FastColor.ABGR32.color( // ABGR
				(int) (alpha * 255.0f),
				(int) (bCol * 255.0f),
				(int) (gCol * 255.0f),
				(int) (rCol * 255.0f));
		}

		public int asyncparticles$getColor(int oColor) {
			float alpha = 0.6F - this.age * 0.125f;
			this.setAlpha(alpha);
			return FastColor.ABGR32.color((int) (alpha * 255.0f), oColor);
		}
	}
}
