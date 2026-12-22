package fun.qu_an.minecraft.asyncparticles.client.mixin.core.weather;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.Phase;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(WeatherEffectRenderer.class)
public class MixinWeatherEffectRenderer {
	@WrapMethod(method = "tickRainParticles")
	private void wrapTickRain(ClientLevel level,
	                          Camera camera,
	                          int ticks,
	                          ParticleStatus particleStatus,
	                          int weatherRadius,
	                          Operation<Void> original) {
		if (ConfigHelper.isTickWeatherAsync()
			&& AsyncTickBehavior.getInstance().isTailTick()) {
			AsyncTickBehavior.getInstance().addTaskEnsureLevelRunning(
				() -> original.call(level, camera, ticks, particleStatus, weatherRadius), Diagnostic::errorAsyncWeatherTick, Phase.WEATHER_TICK);
		} else {
			original.call(level, camera, ticks, particleStatus, weatherRadius);
		}
	}

	@Redirect(method = "tickRainParticles", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/util/RandomSource;create(J)Lnet/minecraft/util/RandomSource;"))
	private RandomSource asyncparticles$createRainRandom(long seed) {
		return new SingleThreadedRandomSource(seed);
	}
}
