package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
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
		shader.setDefaultUniforms(VertexFormat.Mode.QUADS,
			RenderSystem.getModelViewMatrix(),
			RenderSystem.getProjectionMatrix(),
			Minecraft.getInstance().getWindow());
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
