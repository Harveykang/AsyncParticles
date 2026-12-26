package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.sodium;

import com.bawnorton.mixinsquared.TargetHandler;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import static fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper.packColorABGR;

@Mixin(value = SingleQuadParticle.class, priority = 1500)
public abstract class MixinSingleQuadParticle {
	@Dynamic
	@TargetHandler(mixin = "me.jellysquid.mods.sodium.mixin.features.render.particle.BillboardParticleMixin", name = "buildGeometry")
	@Redirect(method = "@MixinSquared:Handler", require = 0, remap = false,
		at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/api/util/ColorABGR;pack(FFFF)I"))
	private int packSodiumColor(float r, float g, float b, float a) {
		return packColorABGR(r, g, b, a);
	}

	@Dynamic
	@TargetHandler(mixin = "me.jellysquid.mods.sodium.mixin.features.render.particle.BillboardParticleMixin", name = "buildGeometryFast")
	@Redirect(method = "@MixinSquared:Handler", require = 0, remap = false,
		at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/api/util/ColorABGR;pack(FFFF)I"))
	private int packEmbeddiumColor(float r, float g, float b, float a) {
		return packColorABGR(r, g, b, a);
	}
}
