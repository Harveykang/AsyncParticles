package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.iris;

import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Iris.class, remap = false)
public abstract class MixinIris {
	@Inject(method = "reload", at = @At("RETURN"))
	private static void onReload(CallbackInfo ci) {
		if (!LevelBundle.isLevelAvailable() || !ConfigHelper.isGpuParticles()) {
			return;
		}
		ThreadUtil.assertOnMainThread();
		AsyncTickBehavior.getInstance().awaitParticleTasks();
		GpuParticleBehavior gpu = GpuParticleBehavior.getInstance();
		// The particle format must be updated first.
		gpu.beginFrame(gpu.getPartialTicks());
		Minecraft mc = Minecraft.getInstance();
		gpu.publishGpuSnapshot(mc.particleEngine.particles);
		if (ParticleStormEarlyCompat.AVAILABLE && ConfigHelper.isParticleStormGpuRendering()) {
			ParticleStormCompat.afterTick(mc.particleEngine.particles.get(ParticleRenderType.SINGLE_QUADS), mc.gameRenderer.getMainCamera());
		}
	}
}
