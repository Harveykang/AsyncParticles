package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import com.mojang.blaze3d.vertex.PoseStack;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ComputeExecutionStage;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class MixinLevelRenderer {
	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void onRenderLevelHead(PoseStack poseStack, float partialTick, long finishNanoTime,
								   boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer,
								   LightTexture lightTexture, Matrix4f projectionMatrix, CallbackInfo ci) {
		if (ConfigHelper.isGpuParticles()) {
			ParticleStormCompat.beginFrame(partialTick);
		}
	}

	@Inject(method = "renderLevel", at = @At(value = "CONSTANT", args = "stringValue=sky"))
	private void onRenderLevelSky(PoseStack poseStack, float partialTick, long finishNanoTime,
								  boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer,
								  LightTexture lightTexture, Matrix4f projectionMatrix, CallbackInfo ci) {
		if (ConfigHelper.isGpuParticles()
			&& ConfigHelper.getComputeExecutionStage() == ComputeExecutionStage.LEVEL_RENDERING) {
			ParticleStormCompat.compute(camera, partialTick);
		}
	}
}
