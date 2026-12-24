package fun.qu_an.minecraft.asyncparticles.client.mixin.neoforge.core.particle.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.config.ComputeExecutionStage;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.ParticleCullingMode;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.ParticleLayout;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.CombinedIterable;
import fun.qu_an.minecraft.asyncparticles.client.util.FakeBufferBuilder;
import fun.qu_an.minecraft.asyncparticles.client.util.FakeTesselator;
import fun.qu_an.minecraft.asyncparticles.client.util.FrustumUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.function.Predicate;

// TODO: 分为两个 Mixin
@Mixin(value = ParticleEngine.class, priority = 500)
public abstract class MixinParticleEngine_Render implements ParticleEngineAddon {
	@Shadow
	public Map<ParticleRenderType, Queue<Particle>> particles;

	@Shadow
	@Final
	public TextureManager textureManager;

	@Shadow
	public static List<ParticleRenderType> RENDER_ORDER;

	@Shadow
	@Final
	private TextureAtlas textureAtlas;

	@Override
	public void asyncparticle$addRenderType(ParticleRenderType particleRenderType) {
	}

	/**
	 * @author
	 * @reason
	 */
	@Overwrite(remap = false)
	public void render(LightTexture lightTexture, Camera camera, float f, @Nullable Frustum ignored, Predicate<ParticleRenderType> renderTypePredicate) {
		ProfilerFiller profiler = Minecraft.getInstance().getProfiler();

		profiler.push("prepare");
		lightTexture.turnOnLightLayer();
		RenderSystem.activeTexture(33986);
		RenderSystem.activeTexture(33984);
		textureAtlas.setFilter(false, textureAtlas.mipmap);
		profiler.pop();

		ParticleLayout particleLayout = null;
		IParticleRenderer particleRenderer = null;
		if (ConfigHelper.isGpuParticles()) {
			if (ConfigHelper.getComputeExecutionStage() == ComputeExecutionStage.PARTICLE_RENDERING) {
				GpuParticleBehavior.getInstance().compute(camera, f);
			}
			particleLayout = GpuParticleBehavior.getInstance().ensureComputeReady();
			if (particleLayout != null) {
				particleRenderer = GpuParticleBehavior.getInstance().getOrCreateRenderer();
			}
		}

		Frustum frustum = FrustumUtil.getFrustum();
		ParticleCullingMode particleCullingMode = frustum == null ? ParticleCullingMode.DISABLED : ConfigHelper.getParticleCullingMode();
		Map<ParticleRenderType, Queue<TextureSheetParticle>> gpuParticles = GpuParticleBehavior.getInstance().getGpuParticles();
		for (ParticleRenderType particleRenderType : CombinedIterable.ofIdentitySet(gpuParticles.keySet(), particles.keySet())) {
			if (particleRenderType == ParticleRenderType.NO_RENDER
				|| !renderTypePredicate.test(particleRenderType)) {
				continue;
			}
			Queue<Particle> queue = particles.get(particleRenderType);
			boolean hasCpu = queue != null && !queue.isEmpty();
			ParticleLayout.Slice gpuSlice = particleLayout == null ? null
				: particleLayout.slices().get(particleRenderer.getBatchStrategy().renderKey(particleRenderType));
			if (!hasCpu && gpuSlice == null) {
				continue;
			}
			profiler.push("render_particles");
			Collection<? extends Particle> syncParticles;
			Tesselator toBegin;
			if (!hasCpu) {
				syncParticles = null;
				toBegin = FakeTesselator.INSTANCE;
			} else { // With this check we behave like vanilla if this method is called from other mod.
				syncParticles = queue;
				toBegin = Tesselator.getInstance();
			}
			// why ParticleRenderType#end() removed?...
			RenderSystem.enableCull();
			RenderSystem.enableDepthTest();
			// set shader before begin
			RenderSystem.setShader(GameRenderer::getParticleShader);
			// begin before sync particles to be compatible with some mod
			// We must ensure only call begin once in this method,
			// otherwise it will mess up some mod's mixins.
			BufferBuilder bufferBuilder = particleRenderType.begin(toBegin, this.textureManager);
			if (gpuSlice != null) {
				particleRenderer.render(gpuSlice);
			}
			if (bufferBuilder != null && hasCpu && !syncParticles.isEmpty()) {
				float f2 = f + 1f;
				for (Particle particle : syncParticles) {
					if (!particle.isAlive()) {
						continue;
					}
					float f3;
					ParticleAddon particleAddon = (ParticleAddon) particle;
					switch (particleCullingMode) {
						case AABB -> {
							f3 = particleAddon.asyncparticles$isTicked() ? f : f2;
							// Particle.getRenderBoundingBox is a Mixin target.
							if (particleAddon.asyncparticles$shouldCull() &&
								!FrustumUtil.isVisible(frustum, particle.getRenderBoundingBox(f3))) {
								continue;
							}
						}
						case SPHERE -> {
							if (particleAddon.asyncparticles$shouldCull() && !FrustumUtil.isVisible(frustum, particle)) {
								continue;
							}
							f3 = particleAddon.asyncparticles$isTicked() ? f : f2;
						}
						default -> f3 = particleAddon.asyncparticles$isTicked() ? f : f2;
					}
					try {
						particle.render(bufferBuilder, camera, f3);
					} catch (Exception e) {
						AsyncTickBehavior.getInstance().getExceptionHandler().onRenderParticleException(e);
						ByteBufferBuilder.Result result = bufferBuilder.buffer.build();
						if (result != null) {
							result.close();
						}
						bufferBuilder.building = false;
						bufferBuilder = null;
						break;
					}
				}
			}
			profiler.popPush("build_buffer");
			// Write like this to be compatible with TenshiLib
			if (bufferBuilder == null) {
				bufferBuilder = FakeBufferBuilder.INSTANCE;
			}
			MeshData meshData = bufferBuilder.build();
			if (meshData != null) {
				profiler.popPush("upload_particles");
				BufferUploader.drawWithShader(meshData);
			}
			// Qliphoth Awakening injects end() here so we can't use continue after begin() in this loop
			profiler.pop();
		}

		profiler.push("cleanup");
		RenderSystem.applyModelViewMatrix();
		// reset blend func and culling state
		// other mods may change them...
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableCull();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		lightTexture.turnOffLightLayer();
		profiler.pop();
	}

}
