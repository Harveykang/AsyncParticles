package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.iris;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.Object2ObjectConcurrentMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectFunctions;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, priority = 1500)
public class MixinParticleEngine {
	@Dynamic
	@Mutable
	@Final
	@Shadow(remap = false)
	private static Object2ObjectMap<?, ?> PARTICLE_IDS;

	@Inject(method = "<clinit>", at = @At("RETURN"))
	private static void onClinit(CallbackInfo ci) {
		if (!(PARTICLE_IDS instanceof Object2ObjectFunctions.SynchronizedFunction)) {
			PARTICLE_IDS = new Object2ObjectConcurrentMap<>(PARTICLE_IDS);
		}
	}
}
