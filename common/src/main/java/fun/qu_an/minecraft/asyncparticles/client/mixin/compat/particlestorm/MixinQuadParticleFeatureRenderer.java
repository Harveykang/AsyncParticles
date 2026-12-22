package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.particlestorm;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleLayout;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(QuadParticleFeatureRenderer.class)
public class MixinQuadParticleFeatureRenderer {
	@Inject(method = "executeGroup", order = 1500, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuDevice;createCommandEncoder()Lcom/mojang/blaze3d/systems/CommandEncoder;"))
	private void prepareStorm(CallbackInfo ci,
	                          @Share("stormLayout") LocalRef<ParticleLayout> layoutRef,
	                          @Share("stormIndexBuffer") LocalRef<RenderSystem.AutoStorageIndexBuffer> indexBufferRef) {
		if (!ConfigHelper.isParticleStormGpuRendering()) {
			return;
		}
		ParticleLayout particleLayout = ParticleStormCompat.ensureComputeReady();
		if (particleLayout == null) {
			return;
		}
		layoutRef.set(particleLayout);
		RenderSystem.AutoStorageIndexBuffer indexBuffer = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		indexBuffer.getBuffer(particleLayout.maxIndexCount());
		indexBufferRef.set(indexBuffer);
	}

	@Inject(method = "executeGroup", order = 1500, at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/feature/QuadParticleFeatureRenderer;drawLayers(Lnet/minecraft/client/renderer/StagedVertexBuffer;Ljava/util/Map;Lcom/mojang/blaze3d/systems/RenderPass;Lnet/minecraft/client/renderer/texture/TextureManager;)V"))
	private void drawStorm(FeatureFrameContext context,
	                       int groupIndex,
	                       List<QuadParticleFeatureRenderer.Submit> submits,
	                       boolean strictlyOrdered,
	                       CallbackInfo ci,
	                       @Local(ordinal = 0) QuadParticleFeatureRenderer.PreparedGroup group,
	                       @Local(ordinal = 0) RenderPass renderPass,
	                       @Share("stormLayout") LocalRef<ParticleLayout> layoutRef,
	                       @Share("stormIndexBuffer") LocalRef<RenderSystem.AutoStorageIndexBuffer> indexBufferRef) {
		ParticleLayout particleLayout = layoutRef.get();
		if (particleLayout == null) {
			return;
		}
		GpuParticlePipelines.draw(renderPass, context.textureManager(), group.translucent(),
			ParticleStormCompat.getRenderer(), particleLayout, indexBufferRef.get());
	}
}
