package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
public class MixinLevelRenderer {
	@Shadow
	private ClientLevel level;

	@ModifyExpressionValue(method = "addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)Lnet/minecraft/client/particle/Particle;",
		require = 0, expect = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getPosition()Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 getParticleCameraPos(Vec3 original) {
		return ((ImmPtlCompat.ParticleView) level).asyncparticles$getParticleCameraPos(original);
	}

	@WrapOperation(method = "addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)Lnet/minecraft/client/particle/Particle;",
		require = 0, expect = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/particle/ParticleEngine;createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;"))
	private Particle createParticle(ParticleEngine engine, ParticleOptions options, double x, double y, double z,
									double dx, double dy, double dz, Operation<Particle> original) {
		ClientLevel previous = ImmPtlCompat.SPAWN_LEVEL.get();
		if (previous == level) {
			return original.call(engine, options, x, y, z, dx, dy, dz);
		}
		ImmPtlCompat.SPAWN_LEVEL.set(level);
		try {
			return original.call(engine, options, x, y, z, dx, dy, dz);
		} finally {
			ImmPtlCompat.SPAWN_LEVEL.set(previous);
		}
	}
}
