package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuQuadParticleRenderState;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(QuadParticleRenderState.class)
public abstract class MixinQuadParticleRenderState implements GpuQuadParticleRenderState {
	@Definition(id = "particleCount", field = "Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;particleCount:I")
	@Expression("this.particleCount > 0")
	@ModifyExpressionValue(method = "submit", at = @At("MIXINEXTRAS:EXPRESSION"))
	private boolean submitStorm(boolean original) {
		return original || (asyncparticles$getGroup() != null && ParticleStormCompat.hasGpuParticles());
	}
}
