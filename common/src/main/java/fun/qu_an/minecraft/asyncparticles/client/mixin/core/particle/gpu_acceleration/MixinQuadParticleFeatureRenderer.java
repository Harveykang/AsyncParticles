package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle.gpu_acceleration;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import fun.qu_an.minecraft.asyncparticles.client.config.ComputeExecutionStage;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticlePipelines;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleLayout;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.oit.OitStage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(QuadParticleFeatureRenderer.class)
public class MixinQuadParticleFeatureRenderer {
	@Inject(method = "prepareGroup", at = @At("HEAD"))
	private void computeBeforeRenderPass(CallbackInfo ci) {
		// compute out of the render pass
		if (ConfigHelper.isGpuParticles() && ConfigHelper.getComputeExecutionStage() == ComputeExecutionStage.PARTICLE_RENDERING) {
			GpuParticleBehavior.getInstance().compute();
		}
	}

	@Inject(method = "executeGroup", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;pushDebugGroup(Ljava/util/function/Supplier;)V"))
	public void executeGroupPreDraw(FeatureFrameContext context,
									@Nullable OitStage stage,
									RenderPass renderPass,
									int groupIndex,
									List<QuadParticleFeatureRenderer.Submit> submits,
									boolean strictlyOrdered,
									CallbackInfo ci,
									@Share("particleLayout") LocalRef<ParticleLayout> layoutRef,
									@Share("indexBuffer") LocalRef<RenderSystem.AutoStorageIndexBuffer> indexBufferRef) {
		if (!ConfigHelper.isGpuParticles()) {
			return;
		}
		ParticleLayout particleLayout = GpuParticleBehavior.getInstance().ensureComputeReady();
		if (particleLayout == null) {
			return;
		}
		layoutRef.set(particleLayout);
		RenderSystem.AutoStorageIndexBuffer indexBuffer = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		indexBuffer.getBuffer(particleLayout.maxIndexCount());
		indexBufferRef.set(indexBuffer);
	}

	@Inject(method = "executeGroup", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/feature/QuadParticleFeatureRenderer;drawLayers(Lnet/minecraft/client/renderer/StagedVertexBuffer;Lnet/minecraft/client/renderer/feature/QuadParticleFeatureRenderer$PreparedGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/oit/OitStage;)V"))
	public void executeGroupPostDraw(FeatureFrameContext context,
									 @Nullable OitStage stage,
									 RenderPass renderPass,
									 int groupIndex,
									 List<QuadParticleFeatureRenderer.Submit> submits,
									 boolean strictlyOrdered,
									 CallbackInfo ci,
									 @Share("particleLayout") LocalRef<ParticleLayout> layoutRef,
									 @Local(ordinal = 0) QuadParticleFeatureRenderer.PreparedGroup group,
									 @Share("indexBuffer") LocalRef<RenderSystem.AutoStorageIndexBuffer> indexBufferRef) {
		ParticleLayout particleLayout = layoutRef.get();
		if (particleLayout == null) {
			return;
		}
		GpuParticlePipelines.draw(renderPass, context.textureManager(), group.translucent(),
			GpuParticleBehavior.getInstance().getRenderer(), particleLayout, indexBufferRef.get(), stage);
	}
}
