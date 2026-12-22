package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.Mappings;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.sodium.SodiumSpriteTracker;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.GlTfParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.vulkan.VkCompParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;

public class GpuParticleBehavior {
	public static final String RENDER_METHOD = Mappings.getRenderMethod();
	public static final String RENDER_ROTATED_QUAD_METHOD_1 = Mappings.getRenderRotatedQuadMethod1();
	public static final String RENDER_ROTATED_QUAD_METHOD_2 = Mappings.getRenderRotatedQuadMethod2();
	private static final GpuParticleBehavior INSTANCE = new GpuParticleBehavior();
	private IParticleRenderer renderer;
	/**
	 * Code adapted from <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/src/main/java/me/jellysquid/mods/sodium/mixin/features/render/particle/ParticleManagerMixin.java#L51">wahfl2/sodium-fabric</a>
	 * <p>
	 * License: <a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/README.md#-license">README.md#-license</a> and <a/><a href="https://github.com/wahfl2/sodium-fabric/blob/16768661afc57ab52e7dd580eb4e2b01373bab16/COPYING.LESSER">LGPL-3.0</a>
	 */
	private final List<Class<? extends Particle>> GPU_PARTICLE_CLASSES;
	private float partialTick;
//	private Frustum frustum = new Frustum(new Matrix4f(), new Matrix4f());

	{
		GPU_PARTICLE_CLASSES = new ReferenceArrayList<>(List.of(
			SingleQuadParticle.class,
			FlyTowardsPositionParticle.class,
			FireworkParticles.OverlayParticle.class,
			FireworkParticles.SparkParticle.class,
			DustColorTransitionParticle.class
		));
	}

	private final Reference2BooleanMap<Class<? extends SingleQuadParticle>> CAN_RENDER_FAST_CACHE =
		new Reference2BooleanOpenHashMap<>();
	private final Map<Class<? extends SingleQuadParticle>, Boolean> CAN_RENDER_FAST_CACHE_OFF_THREAD =
		new ConcurrentHashMap<>();
	private Vec3 perTickCameraPos = Vec3.ZERO;
	private int capacity = 4096;

	private GpuParticleBehavior() {
	}

	public static GpuParticleBehavior getInstance() {
		return INSTANCE;
	}

	public Vec3 getPerTickCameraPos() {
		return perTickCameraPos;
	}

//	public Vec3 getPrevCameraPos() {
//		return prevCameraPos;
//	}

	public boolean canRenderFast(Particle particle) {
		return particle instanceof SingleQuadParticle sqp && canRenderFast(sqp);
	}

	@SuppressWarnings("unchecked")
	public boolean canRenderFast(SingleQuadParticle sqp) {
		if (PolytoneEarlyCompat.AVAILABLE && sqp instanceof PolytoneParticleAddon polytone) {
			return ConfigHelper.isPolytoneGpuRendering() && polytone.asyncparticles$canRenderFast();
		}
		if (sqp.getFacingCameraMode() != SingleQuadParticle.FacingCameraMode.LOOKAT_XYZ) {
			return false;
		}
		if (ThreadUtil.isOnMainThread()) {
			return CAN_RENDER_FAST_CACHE.computeIfAbsent(((ParticleAddon) sqp).asyncparticles$getRealClass(), this::canRenderFast0);
		}
		return CAN_RENDER_FAST_CACHE_OFF_THREAD.computeIfAbsent(sqp.getClass(), k1 -> {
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
	private boolean canRenderFast0(Class<? extends SingleQuadParticle> k) {
		try {
			Class<?> renderMethodDeclaringClass = k.getMethod(RENDER_METHOD,
				QuadParticleRenderState.class,
				Camera.class,
				float.class).getDeclaringClass();
			Class<?> renderRotatedQuadMethod1DeclaringClass = findDeclaringClass(k,
				RENDER_ROTATED_QUAD_METHOD_1,
				QuadParticleRenderState.class,
				Camera.class,
				Quaternionf.class,
				float.class);
			Class<?> renderRotatedQuadMethod2DeclaringClass = findDeclaringClass(k,
				RENDER_ROTATED_QUAD_METHOD_2,
				QuadParticleRenderState.class,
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
		perTickCameraPos = camera.position();
	}

	public void publishGpuSnapshot(Map<ParticleRenderType, ParticleGroup<?>> groups) {
		int count = countGpuParticles(groups);
		if (count == 0 && renderer == null) {
			return;
		}
		IParticleRenderer target;
		try {
			setupNextTickRendering(count);
			target = getOrCreateRenderer();
			if (!target.isMapped()) {
				target.prepareBuffer();
			}
		} catch (MappingFailure e) {
			onMappingFailure(e);
			return;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		tickRenderer(groups);
		publishFrozenSnapshot();
	}

	public void tickRenderer(Map<ParticleRenderType, ParticleGroup<?>> groups) {
		if (renderer == null) {
			return;
		}
		Map<SingleQuadParticle.Layer, List<SingleQuadParticle>> particles = new Reference2ReferenceOpenHashMap<>();
		for (ParticleGroup<?> group : groups.values()) {
			if (!(group instanceof GpuParticleGroup gpuGroup)) {
				continue;
			}
			Queue<SingleQuadParticle> gpuParticles = gpuGroup.asyncparticles$getGpuParticles();
			if (gpuParticles.isEmpty()) {
				continue;
			}
			for (SingleQuadParticle sqp : gpuParticles) {
				particles.computeIfAbsent(((GpuParticleAddon) sqp).asyncparticles$getLayer(), a -> new ReferenceArrayList<>(128)).add(sqp);
			}
		}
		renderer.tick(getPerTickCameraPos(), particles);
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
		int capacity = ParticleBufferCapacity.next(this.capacity, required, AsyncParticlesConfig.DEFAULT_PARTICLE_LIMIT);
		if (capacity != this.capacity) {
			if (renderer != null) {
				renderer.resize(capacity, !AsyncTickBehavior.getInstance().isLastFrozenStep());
			}
			this.capacity = capacity;
		}
		initRendering();
	}

	public int countGpuParticles() {
		return countGpuParticles(Minecraft.getInstance().particleEngine.particles);
	}

	private static int countGpuParticles(Map<ParticleRenderType, ParticleGroup<?>> groups) {
		int count = 0;
		for (ParticleGroup<?> group : groups.values()) {
			if (group instanceof GpuParticleGroup gpuGroup) {
				count += gpuGroup.asyncparticles$getGpuParticles().size();
			}
		}
		return count;
	}

	public float getPartialTicks() {
		return partialTick;
	}

	/**
	 * Can also be called to update the particle format.
	 */
	public void beginFrame(float deltaPartialTick) {
		this.partialTick = deltaPartialTick;
		if (ParticleStormEarlyCompat.AVAILABLE) {
			ParticleStormCompat.beginFrame(deltaPartialTick);
		}
		if (renderer != null) {
			renderer.beginFrame(deltaPartialTick);
		}
	}

	public IParticleRenderer createRenderer() {
		if (Backends.isVk()) {
			return new VkCompParticleRenderer<>(capacity, new ParticlePipeline());
		}
		if (Backends.isGl() && Backends.glTf.isSupported()) {
			return new GlTfParticleRenderer<>(capacity, new ParticlePipeline());
		}
		throw new IllegalStateException("No compatible particle renderer found");
	}

	public void onClearParticles() {
		GpuParticleGroupRenderer.getInstance().clear();
		if (!ConfigHelper.isGpuParticles()) {
			close();
			return;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
		if (ParticleStormEarlyCompat.AVAILABLE) {
			ParticleStormCompat.onClearParticles();
		}
		if (renderer != null) {
			renderer.reset();
		}
	}

	public void compute() {
		compute(Minecraft.getInstance().gameRenderer.getMainCamera(), getPartialTicks());
	}

	public void compute(Camera camera, float partialTicks) {
		if (ParticleStormEarlyCompat.AVAILABLE) {
			ParticleStormCompat.compute(camera, partialTicks);
		}
		if (!hasGpuSnapshot()) {
			return;
		}
		renderer.compute(camera, partialTicks);
	}

	public boolean hasGpuSnapshot() {
		return renderer != null && !renderer.isShouldSkip();
	}

	public ParticleLayout ensureComputeReady() {
		if (!hasGpuSnapshot()) {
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

	public void onAddGpu(SingleQuadParticle particle) {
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

	public void reset() {
		AsyncTickBehavior.getInstance().awaitParticleTasks();
		if (ParticleStormEarlyCompat.AVAILABLE) {
			ParticleStormCompat.close();
		}
		if (renderer != null) {
			renderer.close();
			renderer = null;
		}
		if (ModListHelper.SODIUM_LOADED) {
			SodiumSpriteTracker.clear();
		}
	}

	public void close() {
		reset();
		capacity = 4096;
		perTickCameraPos = Vec3.ZERO;
	}
}
