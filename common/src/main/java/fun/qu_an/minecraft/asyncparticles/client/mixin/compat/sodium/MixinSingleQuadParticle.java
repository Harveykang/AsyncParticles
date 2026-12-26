package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.sodium;

import com.bawnorton.mixinsquared.TargetHandler;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.FastColor;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import static fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper.colorChannel;

@Mixin(value = SingleQuadParticle.class, priority = 1500)
public abstract class MixinSingleQuadParticle {
	@Dynamic
	@TargetHandler(mixin = "net.caffeinemc.mods.sodium.mixin.features.render.particle.SingleQuadParticleMixin", name = "renderRotatedQuad")
	@Redirect(method = {"sodium$emitVertices", "@MixinSquared:Handler"}, require = 0, remap = false,
		at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/api/util/ColorABGR;pack(FFFF)I"))
	private static int packColor(float r, float g, float b, float a) {
		return FastColor.ABGR32.color(colorChannel(a), colorChannel(b), colorChannel(g), colorChannel(r));
	}
}
