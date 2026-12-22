package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreEarlyCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.Vec3;

import java.io.Closeable;
import java.util.Collection;
import java.util.Map;

public interface IParticleRenderer extends Closeable {
	static boolean shouldRenderParticle(GpuParticleAddon gpuParticle, Vec3 camPos) {
		return gpuParticle.asyncparticles$shouldRender()
			&& (ImmPtlEarlyCompat.AVAILABLE || !ParticleCoreEarlyCompat.RENDER_DISTANCE_ENABLED
				|| ParticleCoreCompat.shouldRenderParticle(gpuParticle, camPos));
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
	<T extends Collection<SingleQuadParticle>> void tick(Vec3 cameraPos, Map<SingleQuadParticle.Layer, T> particles);

	/**
	 * Appends a new particle to the rendering buffer.
	 * Must be called after tick().
	 * Must be called on main thread.
	 */
	void append(Vec3 cameraPos, SingleQuadParticle tsp);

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

	GpuBuffer getVertexBuffer();

	IParticleBatchStrategy getBatchStrategy();

	default void resize(int capacity) {
		resize(capacity, true);
	}

	/**
	 * @param preserveRendering When false, the renderer may discard the published frame. Preserve any in-progress tick data.
	 */
	void resize(int capacity, boolean preserveRendering);

	Collection<SingleQuadParticle.Layer> getComputeLayers();

	void reset();

	@Override
	void close();

	int pendingAppendCount();
}
