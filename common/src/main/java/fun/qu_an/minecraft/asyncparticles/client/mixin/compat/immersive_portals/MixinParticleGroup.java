package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import net.minecraft.client.particle.ElderGuardianParticleGroup;
import net.minecraft.client.particle.ItemPickupParticleGroup;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.stream.Stream;

@Mixin({ItemPickupParticleGroup.class, ElderGuardianParticleGroup.class})
public class MixinParticleGroup {
	@ModifyExpressionValue(method = "extractRenderState", require = 0, expect = 0, at = @At(value = "INVOKE",
		target = "Ljava/util/Queue;stream()Ljava/util/stream/Stream;"))
	private static Stream<? extends Particle> filterParticles(Stream<? extends Particle> particles, @Local(argsOnly = true) float partialTick) {
		return particles.filter(p -> ImmPtlCompat.shouldExtractParticle(p, partialTick));
	}
}
