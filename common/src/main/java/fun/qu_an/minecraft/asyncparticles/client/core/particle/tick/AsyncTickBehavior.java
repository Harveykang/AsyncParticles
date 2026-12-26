package fun.qu_an.minecraft.asyncparticles.client.core.particle.tick;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleGroup;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleGroupAddition;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.DevRuntimeDebug;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.ParticleCleanupStrategy;
import fun.qu_an.minecraft.asyncparticles.client.core.Phase;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IterationSafeEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import oshi.ffm.SystemInfo;
import oshi.hardware.CentralProcessor;

import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class AsyncTickBehavior {
	static final Logger LOGGER = LogManager.getLogger();
	public static final ParticleThreadLocal<Phase> PHASE = ParticleThreadLocal.withInitial(ThreadUtil::isOnMainThread, () -> Phase.NONE);
	public static final int THREADS;

	static {
		int available = Runtime.getRuntime().availableProcessors();
		int logical;
		int physical;
		try {
			CentralProcessor cpu = new SystemInfo().getHardware().getProcessor();
			logical = Math.min(available, cpu.getLogicalProcessorCount());
			physical = Math.min(cpu.getPhysicalProcessorCount(), logical);
		} catch (Throwable e) {
			LOGGER.warn("Failed to query CPU topology, using {} available processors", available, e);
			logical = physical = available;
		}
		if (physical <= 2) {
			THREADS = 1;
		} else if (logical > physical) {
			THREADS = Math.clamp(logical - Math.max(logical / physical, 2), 2, 6);
		} else {
			THREADS = Math.clamp(logical - 1, 2, 6);
		}
	}

	public static final String THREAD_PREFIX = "AsyncParticleTickWorker";
	private static final AsyncTickBehavior INSTANCE = new AsyncTickBehavior();

	private final ForkJoinPool EXECUTOR;
	private Consumer<String> debugConsumer;
	private boolean particlePhase;
	private final AtomicLong timeUsageNano = new AtomicLong(0L);
	private LevelBundle levelBundle;

	{
		AtomicInteger workerCount = new AtomicInteger(1);
		EXECUTOR = new ForkJoinPool(THREADS, (forkJoinPool) -> {
			ForkJoinWorkerThread forkJoinWorkerThread = new AsyncTickerThread(forkJoinPool);
			forkJoinWorkerThread.setName(THREAD_PREFIX + "-" + workerCount.getAndIncrement());
			forkJoinWorkerThread.setDaemon(true);
			return forkJoinWorkerThread;
		}, Util::onThreadException, true);
	}

	private final TaskHelper tickTaskHelper = new TaskHelper(EXECUTOR);
	private final TaskHelper cleanupTaskHelper = new TaskHelper(EXECUTOR);
	private final TickExceptionHandler exceptionHandler = new TickExceptionHandler(this);
	private boolean reloadLater;
	private boolean isTailTick;
	private boolean lastFrozenStep;

	private final Set<Class<?>> syncAnimationTypes = new ReferenceOpenHashSet<>();
	private final Set<Class<?>> syncParticleTypes = new ReferenceOpenHashSet<>();

	public static AsyncTickBehavior getInstance() {
		return INSTANCE;
	}

	public void ensureLevelRunning(Runnable r, Consumer<Exception> exceptionHandler) {
		LevelBundle levelBundle = getLevelBundle();
		if (levelBundle == null || levelBundle.isLevelReset()) {
			return;
		}
		try {
			r.run();
		} catch (Exception e) {
			if (!levelBundle.isLevelReset()) {
				exceptionHandler.accept(e);
			}
		}
	}

	public void ensureLevelRunning(Runnable r, Consumer<Exception> exceptionHandler, Phase phase) {
		LevelBundle levelBundle = getLevelBundle();
		if (levelBundle == null || levelBundle.isLevelReset()) {
			return;
		}
		PHASE.set(phase);
		try {
			r.run();
		} catch (Exception e) {
			if (!levelBundle.isLevelReset()) {
				exceptionHandler.accept(e);
			}
		} finally {
			PHASE.set(Phase.NONE);
		}
	}

	public void addTaskEnsureLevelRunning(Runnable r, Consumer<Exception> exceptionHandler) {
		getTickTaskManager().addTask(() -> ensureLevelRunning(r, exceptionHandler));
	}

	public void addTaskEnsureLevelRunning(Runnable r, Consumer<Exception> exceptionHandler, @NotNull Phase phase) {
		getTickTaskManager().addTask(() -> ensureLevelRunning(r, exceptionHandler, phase));
	}

	public boolean shouldRemove(Particle particle) {
		if (!particle.isAlive()) {
			return true;
		}
		ParticleAddon particleAddon = (ParticleAddon) particle;
		if (ConfigHelper.isAsyncParticleTick() && particleAddon.asyncparticles$isTicked()) {
			particleAddon.asyncparticles$resetTicked();
		}
		return false;
	}

	public void preTick(boolean isTailTick) {
		tickTaskHelper.waitForCompletion(exceptionHandler::tickExceptionally);
		tryReload();
		this.isTailTick = isTailTick;
		if (!LevelBundle.isLevelRunning()) {
			lastFrozenStep = false;
			return;
		}
		TickRateManager tickRate = Minecraft.getInstance().level.tickRateManager();
		boolean frozen = tickRate.isFrozen();
		// Minecraft.tick() consumes the current step after this hook.
		int remainingSteps = frozen ? tickRate.frozenTicksToRun() : 0;
		lastFrozenStep = remainingSteps == 1;
		if (frozen && remainingSteps <= 0) {
			// Before Minecraft.tick(), runsNormally() still describes the previous tick.
			if (tickRate.runsNormally() && ConfigHelper.isGpuParticles()) {
				GpuParticleBehavior.getInstance().publishFrozenSnapshot();
			}
			return;
		}
		this.isTailTick = isTailTick || frozen;
		if (ConfigHelper.isAsyncParticleTick() && ConfigHelper.getParticleCleanupStrategy() == ParticleCleanupStrategy.PARALLEL_WITH_TICK) {
			if (cleanupTaskHelper.isRunning()) {
				cleanupTaskHelper.waitForCompletion(ExceptionUtil::toThrowDirectly);
			}
			prepareCleanupTasks(cleanupTaskHelper);
			cleanupTaskHelper.submitAll();
		}
	}

	public void prepareCleanupTasks(@Nullable TaskHelper taskHelper) {
		Minecraft mc = Minecraft.getInstance();
		if (PolytoneEarlyCompat.AVAILABLE) {
			PolytoneCompat.updateFrustum(mc);
		}
		for (ParticleGroup<?> group : mc.particleEngine.particles.values()) {
			if (group.isEmpty()) {
				continue;
			}
			ParticleGroupAddition addon = (ParticleGroupAddition) group;
			if (taskHelper == null) {
				addon.asyncparticles$removeDeadParticles();
			} else {
				taskHelper.addTask(addon::asyncparticles$removeDeadParticles);
			}
		}
		Queue<TrackingEmitter> trackingEmitters = mc.particleEngine.trackingEmitters;
		if (!trackingEmitters.isEmpty()) {
			if (taskHelper == null) {
				doEmittersRemoveIf(trackingEmitters);
			} else {
				taskHelper.addTask(() -> doEmittersRemoveIf(trackingEmitters));
			}
		}
		if (taskHelper != null) {
			taskHelper.groupTasks(true);
		}
	}

	public void doEmittersRemoveIf(Queue<? extends TrackingEmitter> queue) {
		if (queue.isEmpty()) {
			return;
		}
		doRemoveIf(queue, p -> !p.isAlive());
	}

	public void doParticlesRemoveIf(ParticleEngine engine, Queue<? extends Particle> particles, boolean isGpu) {
		if (particles.isEmpty()) {
			return;
		}
		doRemoveIf(particles, p -> {
			boolean b = isGpu ? !p.isAlive() : shouldRemove(p);
			if (b) {
				p.getParticleLimit().ifPresent(options -> engine.updateCount(options, -1));
			} else if (PolytoneEarlyCompat.AVAILABLE && isGpu && !isParticlePhase()) {
				PolytoneCompat.notifyInFrustum(p);
			}
			return b;
		});
	}

	public <T extends Particle> void doRemoveIf(Queue<T> particles, Predicate<? super T> shouldRemove) {
		if (ConfigHelper.isParallelQueueRemoval() && particles instanceof IterationSafeEvictingQueue<T> iseq) {
			iseq.parallelRemoveIf(shouldRemove,
				ConfigHelper.isParallelQueueEviction(),
				AsyncTickBehavior.THREADS,
				EXECUTOR);
		} else {
			particles.removeIf(shouldRemove);
		}
	}

	public void postTick() {
		cleanupTaskHelper.waitForCompletion(ExceptionUtil::toThrowDirectly);
		tryReload();
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		Entity cameraEntity = mc.getCameraEntity();
		boolean levelAvailable = level != null && player != null && cameraEntity != null;
		boolean levelRunning = levelAvailable && !mc.isPaused();
		ParticleEngineAddon particleEngineAddon = (ParticleEngineAddon) mc.particleEngine;
		particleEngineAddon.asyncparticles$switchToTickQueue();
		boolean levelTicked = levelRunning && level.tickRateManager().runsNormally();
		if (!levelRunning || (levelTicked && !isTailTick())) {
			particleEngineAddon.asyncparticles$discardParticlesToAdd();
			if (!levelAvailable) {
				tickTaskHelper.disposeTasks();
				return;
			}
		}
		if (levelTicked && isTailTick()) {
			tryDebug();
			tickTaskHelper.groupTasks(false);
			if (ConfigHelper.isAsyncParticleTick()) {
				ParticleCleanupStrategy cleanupStrategy = ConfigHelper.getParticleCleanupStrategy();
				if (cleanupStrategy == ParticleCleanupStrategy.BLOCK_MAIN_THREAD) {
					prepareCleanupTasks(cleanupTaskHelper);
					cleanupTaskHelper.submitAll();
					cleanupTaskHelper.waitForCompletion(ExceptionUtil::toThrowDirectly);
				} else if (cleanupStrategy == ParticleCleanupStrategy.MAIN_THREAD) {
					prepareCleanupTasks(null);
				}
				tickParticleEngine(mc.particleEngine);
			}
		}
		tickTaskHelper.submitAll(() -> {
			timeUsageNano.setRelease(System.nanoTime());
			levelBundle = new LevelBundle(level, player, cameraEntity);
			particleEngineAddon.asyncparticles$addDefers();
		}, () -> {
			levelBundle = null;
			timeUsageNano.setRelease(System.nanoTime() - timeUsageNano.getAcquire());
		}, e -> {
			LevelBundle levelBundle = getLevelBundle();
			if (levelBundle != null && !levelBundle.isLevelReset()) {
				throw ExceptionUtil.toThrowDirectly(e);
			}
			// else level reset
		}, particleEngineAddon::asyncparticles$addDefers);
	}

	public void reloadLater() {
		reloadLater = true;
	}

	private void tryReload() {
		if (reloadLater) {
			reload();
			reloadLater = false;
		}
	}

	@SuppressWarnings("ConstantValue")
	private void reload() { // Redirect to clearParticles
		ParticleEngine particleEngine = Minecraft.getInstance().particleEngine;
		if (particleEngine != null) {
			particleEngine.clearParticles();
		}
	}

	public void awaitParticleTasks() {
		tickTaskHelper.waitForCompletion(exceptionHandler::tickExceptionally);
		cleanupTaskHelper.waitForCompletion(ExceptionUtil::toThrowDirectly);
		if (PolytoneEarlyCompat.AVAILABLE) {
			PolytoneCompat.awaitTicks();
		}
	}

	public void reset() {
		awaitParticleTasks();
		lastFrozenStep = false;
		tickTaskHelper.disposeTasks();
		cleanupTaskHelper.disposeTasks();
		syncAnimationTypes.clear();
		syncAnimationTypes.addAll(ConfigHelper.getSyncAnimationClassesTick());
		syncParticleTypes.clear();
		syncParticleTypes.addAll(ConfigHelper.getSyncParticleClassesTick());
		if (!MixinConfigHelper.isSafeEntityAccess()) {
			syncParticleTypes.add(VibrationSignalParticle.class);
		}
	}

	public void debugLater(Consumer<String> consumer) {
		debugConsumer = consumer;
	}

	public void tryDebug() {
		if (debugConsumer == null) {
			return;
		}
		debugConsumer.accept("""
			[AsyncParticles Debug]
			last tick duration: %.3f ms,
			particle task count: %d,
			particle limit: %d,
			particles groups (render order, size):
			%s,
			particles to add size: %d
			sync particle types: %s,
			Backend: %s
			%s"""
			.formatted(
				timeUsageNano.getAcquire() / 1000000d,
				tickTaskHelper.taskCount(),
				ConfigHelper.getParticleLimit(),
				Minecraft.getInstance().particleEngine.particles.entrySet()
					.stream()
					.collect(Collectors.toMap(Map.Entry::getKey, e -> {
						ParticleGroup<?> group = e.getValue();
						String s = "{total: " + group.size();
						if (group instanceof GpuParticleGroup) {
							s += ", GPU: " + ((GpuParticleGroup) group).asyncparticles$getGpuParticles().size();
						}
						s += "}";
						return s;
					})),
				Minecraft.getInstance().particleEngine.particlesToAdd.size(),
				syncParticleTypes.stream().map(Class::getName).toList(),
				Backends.debugInfo(),
				ParticleStormEarlyCompat.AVAILABLE ? ParticleStormCompat.debugInfo() : ""
			));

		debugConsumer = null;
	}

	public boolean shouldSync(Particle particle) {
		return syncParticleTypes.contains(((ParticleAddon) particle).asyncparticles$getRealClass())
			|| DevRuntimeDebug.isSyncAllParticles()
			|| (ModListHelper.PARTICLE_STORM_LOADED && ParticleStormEarlyCompat.shouldSync(particle))
			|| (ModListHelper.POLYTONE_LOADED && (PolytoneEarlyCompat.AVAILABLE
				? PolytoneCompat.shouldSync(particle) : PolytoneEarlyCompat.isCustomParticle(particle)));
	}

	public boolean shouldSyncAnimateTick(Object block) {
		return syncAnimationTypes.contains(block.getClass());
	}

	public boolean isTailTick() {
		return isTailTick;
	}

	public boolean isLastFrozenStep() {
		return lastFrozenStep;
	}

	public ExecutorService getExecutor() {
		return tickTaskHelper.executor();
	}

	public TaskHelper getTickTaskManager() {
		return tickTaskHelper;
	}

	public TaskHelper getCleanupTaskManager() {
		return cleanupTaskHelper;
	}

	public void tickParticleEngine(ParticleEngine engine) {
		particlePhase = true;
		try {
			engine.tick();
		} finally {
			particlePhase = false;
		}
	}

	public boolean isParticlePhase() {
		return particlePhase;
	}

	public void dumpParticles() {
		ParticleEngine particleEngine = Minecraft.getInstance().particleEngine;
		for (Map.Entry<ParticleRenderType, ParticleGroup<?>> entry : particleEngine.particles.entrySet()) {
			ParticleRenderType particleRenderType = entry.getKey();
			ParticleGroup<?> value = entry.getValue();
			LOGGER.info("Particle group: {}, size: {}, particles: ", value, value.size());
			for (Particle particle : value.particles) {
				LOGGER.info("{{}, {}}", particle, particle.getClass());
			}
			if (value instanceof GpuParticleGroup gpuGroup) {
				LOGGER.info("GPU particles: ");
				for (SingleQuadParticle particle : gpuGroup.asyncparticles$getGpuParticles()) {
					LOGGER.info("{{}, {}}", particle, particle.getClass());
				}
			}
		}
	}

	public LevelBundle getLevelBundle() {
		return levelBundle;
	}

	public TickExceptionHandler getExceptionHandler() {
		return exceptionHandler;
	}
}
