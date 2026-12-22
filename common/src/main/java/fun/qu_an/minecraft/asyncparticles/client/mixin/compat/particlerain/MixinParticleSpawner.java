package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlerain;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalLongRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.Phase;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;
import pigcart.particlerain.ParticleSpawner;

@Mixin(ParticleSpawner.class)
public class MixinParticleSpawner {
	@WrapMethod(method = "tick")
	private static void wrapTick(ClientLevel level, Vec3 cameraPos, Operation<Void> original) {
		if (ConfigHelper.isTickWeatherAsync()
			&& AsyncTickBehavior.getInstance().isTailTick()) {
			AsyncTickBehavior.getInstance().addTaskEnsureLevelRunning(
				() -> original.call(level, cameraPos), Diagnostic::errorAsyncWeatherTick, Phase.WEATHER_TICK);
		} else {
			original.call(level, cameraPos);
		}
	}

	@WrapOperation(method = "tickBlockFX", require = 0, expect = 0,
		slice = @Slice(from = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;", remap = false)),
		at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
	private static Holder<Biome> wrapGetBiome(ClientLevel level, BlockPos pos, Operation<Holder<Biome>> original,
	                                          @Share("biomePos") LocalLongRef biomePos,
	                                          @Share("biome") LocalRef<Holder<Biome>> biome) {
		Holder<Biome> cached = biome.get();
		long key = pos.asLong();
		if (cached == null || biomePos.get() != key) {
			cached = original.call(level, pos);
			biomePos.set(key);
			biome.set(cached);
		}
		return cached;
	}

	@WrapWithCondition(method = "tickBlockFX", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/particle/ParticleEngine;add(Lnet/minecraft/client/particle/Particle;)V"))
	private static boolean onTickBlockFX(ParticleEngine instance, Particle particle) {
		return particle != null;
	}
}
