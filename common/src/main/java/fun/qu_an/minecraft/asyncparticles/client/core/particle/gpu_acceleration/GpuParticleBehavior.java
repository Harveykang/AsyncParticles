package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.vertex.VertexConsumer;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.Mappings;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.ParticleHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.GlTfParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.IGlParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.IVkParticlePipeline;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.*;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;

import static fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig.DEFAULT_PARTICLE_LIMIT;

public class GpuParticleBehavior {
	public static final String RENDER_METHOD = Mappings.getRenderMethod();
	public static final String RENDER_ROTATED_QUAD_METHOD_1 = Mappings.getRenderRotatedQuadMethod1();
	public static final String RENDER_ROTATED_QUAD_METHOD_2 = Mappings.getRenderRotatedQuadMethod2();
	private static final GpuParticleBehavior INSTANCE = new GpuParticleBehavior();
	private IParticleRenderer renderer;
	private final Map<ParticleRenderType, Queue<TextureSheetParticle>> gpuParticles = new Reference2ReferenceOpenHashMap<>();
	/**
	 * Code adapted from <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/src/main/java/me/jellysquid/mods/sodium/mixin/features/render/particle/ParticleManagerMixin.java#L51">wahfl2/sodium-fabric</a>
	 * <p>
	 * License: <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/README.md#-license">README.md#-license</a> and <a/><a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/COPYING.LESSER">LGPL-3.0</a>
	 */
	private final List<Class<? extends Particle>> GPU_PARTICLE_CLASSES;

	{
		GPU_PARTICLE_CLASSES = new ReferenceArrayList<>(List.of(
			SingleQuadParticle.class,
			TextureSheetParticle.class,
			FireworkParticles.OverlayParticle.class,
			FireworkParticles.SparkParticle.class,
			DustColorTransitionParticle.class
		));
	}

	private final Reference2BooleanMap<Class<? extends TextureSheetParticle>> CAN_RENDER_FAST_CACHE =
		new Reference2BooleanOpenHashMap<>();
	private final Map<Class<? extends TextureSheetParticle>, Boolean> CAN_RENDER_FAST_CACHE_OFF_THREAD =
		new ConcurrentHashMap<>();
	private Vec3 perTickCameraPos = Vec3.ZERO;
	private int capacity = 4096;

	public static void init() {
	}

	public static GpuParticleBehavior getInstance() {
		return INSTANCE;
	}

	public Vec3 getPerTickCameraPos() {
		return perTickCameraPos;
	}

	public boolean canRenderFast(Particle particle) {
		return particle instanceof TextureSheetParticle sqp && canRenderFast(sqp);
	}

	public boolean canRenderFast(TextureSheetParticle tsp) {
		if (PolytoneEarlyCompat.AVAILABLE && tsp instanceof PolytoneParticleAddon polytone) {
			return ConfigHelper.isPolytoneGpuRendering() && polytone.asyncparticles$canRenderFast();
		}
		if (tsp.getFacingCameraMode() != TextureSheetParticle.FacingCameraMode.LOOKAT_XYZ) {
			return false;
		}
		if (ThreadUtil.isOnMainThread()) {
			return CAN_RENDER_FAST_CACHE.computeIfAbsent(((ParticleAddon) tsp).asyncparticles$getRealClass(), this::canRenderFast0);
		}
		return CAN_RENDER_FAST_CACHE_OFF_THREAD.computeIfAbsent(tsp.getClass(), k1 -> {
			boolean b1 = canRenderFast0(k1);
			ThreadUtil.enqueueClientTask(() -> CAN_RENDER_FAST_CACHE.put(k1, b1));
			return b1;
		});
	}

	/**
	 * Code adapted from <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/src/main/java/me/jellysquid/mods/sodium/mixin/features/render/particle/ParticleManagerMixin.java#L180">wahfl2/sodium-fabric</a>
	 * <p>
	 * License: <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/README.md#-license">README.md#-license</a> and <a/><a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/COPYING.LESSER">LGPL-3.0</a>
	 */
	private boolean canRenderFast0(Class<? extends TextureSheetParticle> k) {
		try {
			Class<?> renderMethodDeclaringClass = k.getMethod(RENDER_METHOD,
				VertexConsumer.class,
				Camera.class,
				float.class).getDeclaringClass();
			Class<?> renderRotatedQuadMethod1DeclaringClass = findDeclaringClass(k, RENDER_ROTATED_QUAD_METHOD_1,
				VertexConsumer.class,
				Camera.class,
				Quaternionf.class,
				float.class);
			Class<?> renderRotatedQuadMethod2DeclaringClass = findDeclaringClass(k, RENDER_ROTATED_QUAD_METHOD_2,
				VertexConsumer.class,
				Quaternionf.class,
				float.class,
				float.class,
				float.class,
				float.class);
			return GPU_PARTICLE_CLASSES.contains(renderMethodDeclaringClass)
				&& GPU_PARTICLE_CLASSES.contains(renderRotatedQuadMethod1DeclaringClass)
				&& GPU_PARTICLE_CLASSES.contains(renderRotatedQuadMethod2DeclaringClass);
		} catch (NoSuchMethodException e) {
			return false;
		}
	}

	private static Class<?> findDeclaringClass(Class<?> clazz,
											   String methodName,
											   Class<?>... parameterTypes) throws NoSuchMethodException {
		while (clazz != null && clazz != Object.class) {
			try {
				return clazz.getDeclaredMethod(methodName, parameterTypes).getDeclaringClass();
			} catch (NoSuchMethodException e) {
				clazz = clazz.getSuperclass();
			}
		}
		throw new NoSuchMethodException();
	}

	@ApiStatus.Internal
	public void initRendering() {
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
//		frustum = new Frustum(camera.getCullFrustum()).offset(-3);
		perTickCameraPos = camera.getPosition();
	}

	public void publishFrozenSnapshot() {
		if (renderer != null && renderer.isMapped()) {
			try {
				renderer.flushBufferAndSwap(getPerTickCameraPos());
			} catch (MappingFailure failure) {
				onMappingFailure(failure);
				return;
			}
			if (ModListHelper.SODIUM_LOADED) {
				SodiumSpriteTracker.publish();
			}
		}
	}

	public int flushBufferAndSwap() {
		ThreadUtil.assertOnMainThread();
		if (renderer == null) {
			return 0;
		}
		int pendingAppends = renderer.pendingAppendCount();
		if (!renderer.isMapped()) {
			if (!renderer.isShouldSkip()) {
				// Keep the snapshot already published by a freeze.
				return capacity;
			}
			if (pendingAppends == 0) {
				return 0;
			}
		}
		int requiredAppends = Math.min(ConfigHelper.getParticleLimit(), pendingAppends);
		if (requiredAppends > capacity) {
			int newCapacity = ParticleBufferCapacity.roundUp(Math.max(countGpuParticles(), requiredAppends));
			renderer.resize(newCapacity, false);
			capacity = newCapacity;
		}
		int count = renderer.flushBufferAndSwap(getPerTickCameraPos());
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.publish();
		}
		return count;
	}

	@ApiStatus.Internal
	public void setupNextTickRendering(int required) {
		int capacity = getNextCapacity(required);
		if (capacity != this.capacity) {
			if (renderer != null) {
				renderer.resize(capacity, !AsyncTickBehavior.getInstance().isLastFrozenStep());
			}
			this.capacity = capacity;
		}
		initRendering();
	}

	private int getNextCapacity(int required) {
		int capacity = this.capacity;
		if (capacity < required) {
			capacity = ParticleBufferCapacity.roundUp(required);
		} else if (capacity > DEFAULT_PARTICLE_LIMIT && ConfigHelper.isShrinkGpuParticleBuffers()
			&& required < (capacity >> 2)) {
			capacity = ParticleBufferCapacity.roundUp(Math.max(required, DEFAULT_PARTICLE_LIMIT));
		}
		return capacity;
	}

	public Map<ParticleRenderType, Queue<TextureSheetParticle>> getGpuParticles() {
		return gpuParticles;
	}

	public int countGpuParticles() {
		int count = 0;
		for (Queue<?> queue : gpuParticles.values()) {
			count += queue.size();
		}
		return count;
	}

	public void beginFrame(float deltaPartialTick) {
		if (renderer != null) {
			renderer.beginFrame(deltaPartialTick);
		}
	}

	public IParticleRenderer createRenderer() {
		if (Backends.isVk()) {
			IVkParticlePipeline<?> pipeline = ImmPtlEarlyCompat.AVAILABLE
				? new ImmPtlParticlePipeline() : new ParticlePipeline();
			return new VkCompParticleRenderer<>(capacity, pipeline);
		}
		if (Backends.isGl() && Backends.glTf.isSupported()) {
			IGlParticlePipeline<?> pipeline = ImmPtlEarlyCompat.AVAILABLE
				? new ImmPtlParticlePipeline() : new ParticlePipeline();
			return new GlTfParticleRenderer<>(capacity, pipeline);
		}
		throw new IllegalStateException("No compatible particle renderer found");
	}

	public void onClearParticles() {
		gpuParticles.values().forEach(queue -> queue.forEach(ParticleHelper::removeIfAliveIgnoreExceptions));
		gpuParticles.clear();
		if (ParticleStormEarlyCompat.AVAILABLE && !ConfigHelper.isParticleStormGpuRendering()) {
			ParticleStormCompat.close();
		}
		if (!ConfigHelper.isGpuParticles()) {
			close();
			return;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		if (renderer != null) {
			renderer.reset();
		}
	}

	public void compute(Camera camera, float partialTick) {
		if (renderer == null || renderer.isShouldSkip()) {
			return;
		}
		renderer.compute(camera, partialTick);
	}

	public ParticleLayout ensureComputeReady() {
		if (renderer == null || renderer.isShouldSkip()) {
			return null;
		}
		return renderer.awaitCompute();
	}

	public IParticleRenderer getOrCreateRenderer() {
		if (!ConfigHelper.isGpuParticles()) {
			throw new IllegalStateException("GPU particle acceleration is not enabled");
		}
		return renderer == null ? renderer = createRenderer() : renderer;
	}

	public IParticleRenderer getRenderer() {
		return renderer;
	}

	public void onAddGpu(TextureSheetParticle particle) {
//		assert ConfigHelper.isGpuParticles();
		if (ConfigHelper.isAppendNewParticlesToRenderer() && AsyncTickBehavior.getInstance().isTailTick()) {
			getOrCreateRenderer().append(getPerTickCameraPos(), particle);
		}
	}

//	public Frustum getFrustum() {
//		return frustum;
//	}

	public void onMappingFailure(MappingFailure failure) {
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		IParticleRenderer failed = renderer;
		renderer = null;
		Diagnostic.onGpuMappingFailure(failure, failed);
	}

	public void close() {
		AsyncTickBehavior.getInstance().awaitParticleTasks();
		if (renderer != null) {
			renderer.close();
			renderer = null;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		capacity = 4096;
		perTickCameraPos = Vec3.ZERO;
	}
}
