package fun.qu_an.minecraft.asyncparticles.client.mixin.core.weather;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Phase;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Lower priority for fail-safe
@Mixin(value = LevelRenderer.class, priority = 900)
public class MixinLevelRenderer_TickRain {
	@WrapMethod(method = "tickRain")
	private void wrapTickRain(Camera camera, Operation<Void> original) {
		if (ConfigHelper.isTickWeatherAsync()
			&& AsyncTickBehavior.getInstance().isTailTick()) {
			AsyncTickBehavior.getInstance().addTaskEnsureLevelRunning(() -> original.call(camera), Diagnostic::errorAsyncWeatherTick, Phase.WEATHER_TICK);
		} else {
			original.call(camera);
		}
	}

	@Redirect(method = "tickRain", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/util/RandomSource;create(J)Lnet/minecraft/util/RandomSource;"))
	private RandomSource asyncparticles$createRainRandom(long l) {
		return new SingleThreadedRandomSource(l);
	}
}
