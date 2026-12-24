package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.Window;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreEarlyCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;

import java.io.Closeable;
import java.util.Collection;
import java.util.Map;

public interface IParticleRenderer extends Closeable {
	static boolean shouldRenderParticle(GpuParticleAddon gpuParticle, Vec3 camPos) {
		// Skip Particle Core distance culling because this camera position may not match portal views.
		return gpuParticle.asyncparticles$shouldRender()
			&& (ImmPtlEarlyCompat.AVAILABLE || !ParticleCoreEarlyCompat.RENDER_DISTANCE_ENABLED
			|| ParticleCoreCompat.shouldRenderParticle(gpuParticle, camPos));
	}

	static void prepareShader(ShaderInstance shader) {
		for (int i = 0; i < 12; ++i) {
			int j = RenderSystem.getShaderTexture(i);
			shader.setSampler("Sampler" + i, j);
		}

		if (shader.MODEL_VIEW_MATRIX != null) {
			shader.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
		}

		if (shader.PROJECTION_MATRIX != null) {
			shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
		}

//		if (shader.INVERSE_VIEW_ROTATION_MATRIX != null) {
//			shader.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
//		}

		if (shader.COLOR_MODULATOR != null) {
			shader.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
		}

		if (shader.GLINT_ALPHA != null) {
			shader.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
		}

		if (shader.FOG_START != null) {
			shader.FOG_START.set(RenderSystem.getShaderFogStart());
		}

		if (shader.FOG_END != null) {
			shader.FOG_END.set(RenderSystem.getShaderFogEnd());
		}

		if (shader.FOG_COLOR != null) {
			shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
		}

		if (shader.FOG_SHAPE != null) {
			shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
		}

		if (shader.TEXTURE_MATRIX != null) {
			shader.TEXTURE_MATRIX.set(RenderSystem.getTextureMatrix());
		}

		if (shader.GAME_TIME != null) {
			shader.GAME_TIME.set(RenderSystem.getShaderGameTime());
		}

		if (shader.SCREEN_SIZE != null) {
			Window window = Minecraft.getInstance().getWindow();
			shader.SCREEN_SIZE.set((float) window.getWidth(), (float) window.getHeight());
		}

//		if (shader.LINE_WIDTH != null && (this.mode == VertexFormat.Mode.LINES || this.mode == VertexFormat.Mode.LINE_STRIP)) {
//			shader.LINE_WIDTH.set(RenderSystem.getShaderLineWidth());
//		}

		RenderSystem.setupShaderLights(shader);
	}


	void beginFrame(float deltaPartialTick);

	/**
	 * Called per tick.
	 * Called on main thread.
	 *
	 * @return Required capacity (the max of the published tick and append counts).
	 */
	int flushBufferAndSwap(Vec3 prevGpuCamPos);

	/**
	 * Called per tick.
	 * Called on main thread.
	 */
	void prepareBuffer();

	boolean isMapped();

	boolean isShouldSkip();

	/**
	 * Called per tick.
	 * Extracts a tick snapshot after particle ticks, on the main or worker thread.
	 */
	<T extends Collection<TextureSheetParticle>> void tick(Vec3 cameraPos, Map<ParticleRenderType, T> particles);

	/**
	 * Appends a new particle to the rendering buffer.
	 * Must be called after tick().
	 * Must be called on main thread.
	 */
	void append(Vec3 cameraPos, TextureSheetParticle tsp);

	/**
	 * Called multiple per frame, recomputing when the camera or partial tick changes.
	 * Called on main thread.
	 */
	void compute(Camera camera, float partialTicks);

	/**
	 * Ensures the previously submitted compute dispatch has completed.
	 * Called on the render thread, right before the GPU particle draw.
	 */
	ParticleLayout awaitCompute();

	IParticleBatchStrategy getBatchStrategy();

	default void render(ParticleRenderType renderType) {
		ParticleLayout layout = awaitCompute();
		ParticleLayout.Slice slice = layout == null ? null : layout.slices().get(getBatchStrategy().renderKey(renderType));
		if (slice != null) {
			render(slice);
		}
	}

	void render(ParticleLayout.Slice slice);

	default void resize(int capacity) {
		resize(capacity, true);
	}

	/**
	 * @param preserveRendering When false, the renderer may discard the published frame. Preserve any in-progress tick data.
	 */
	void resize(int capacity, boolean preserveRendering);

	Collection<ParticleRenderType> getComputeLayers();

	void reset();

	@Override
	void close();

	int pendingAppendCount();
}
