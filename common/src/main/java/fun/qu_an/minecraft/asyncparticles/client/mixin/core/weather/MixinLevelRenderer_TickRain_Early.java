package fun.qu_an.minecraft.asyncparticles.client.mixin.core.weather;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Lower priority for fail-safe
@Mixin(value = LevelRenderer.class, priority = 500)
public class MixinLevelRenderer_TickRain_Early {
	@Redirect(method = "tickRain", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/util/RandomSource;create(J)Lnet/minecraft/util/RandomSource;"))
	private RandomSource asyncparticles$createRainRandom(long l) {
		return new SingleThreadedRandomSource(l);
	}
}
