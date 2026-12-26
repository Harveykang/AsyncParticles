package fun.qu_an.minecraft.asyncparticles.client.core.particle.tick;

import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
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
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.GpuParticleBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.TaskHelper;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.IterationSafeEvictingQueue;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;

import java.util.*;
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
			THREADS = Mth.clamp(logical - Math.max(logical / physical, 2), 2, 6);
		} else {
			THREADS = Mth.clamp(logical - 1, 2, 6);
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
	private final Map<ParticleRenderType, Set<Particle>> syncParticles = new Reference2ReferenceOpenHashMap<>();
	private final Map<ParticleRenderType, Set<TextureSheetParticle>> syncGpuParticles = new Reference2ReferenceOpenHashMap<>();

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
		if (!ConfigHelper.isGpuOnlyAsyncParticleTick()) {
			Predicate<Particle> filter = this::shouldRemove;
			for (Queue<Particle> queue : mc.particleEngine.particles.values()) {
				cleanupQueue(taskHelper, queue, filter);
			}
		}
		if (ConfigHelper.isGpuParticles()) {
			for (Queue<TextureSheetParticle> queue : GpuParticleBehavior.getInstance().getGpuParticles().values()) {
				cleanupQueue(taskHelper, queue, p -> !p.isAlive());
			}
		}
		cleanupQueue(taskHelper, mc.particleEngine.trackingEmitters, p -> !p.isAlive());
		if (taskHelper != null) {
			taskHelper.groupTasks(true);
		}
	}

	private void cleanupQueue(@Nullable TaskHelper taskHelper, Queue<? extends Particle> queue, Predicate<Particle> filter) {
		if (queue.isEmpty()) {
			return;
		}
		if (taskHelper == null) {
			doRemoveIf(queue, filter);
		} else {
			taskHelper.addTask(() -> doRemoveIf(queue, filter));
		}
	}

	public void doEmittersRemoveIf(Queue<? extends TrackingEmitter> queue) {
		doRemoveIf(queue, p -> !p.isAlive());
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public void doRemoveIf(Collection<? extends Particle> particles, Predicate<? super Particle> shouldRemove) {
		if (ConfigHelper.isParallelQueueRemoval() && particles instanceof IterationSafeEvictingQueue<?> iseq) {
			iseq.parallelRemoveIf((Predicate) shouldRemove,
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
		// Will not add particles until addDefers(), and make sure switch to tick queue for next tick.
		particleEngineAddon.asyncparticles$switchToTickQueue();
		boolean worldTicked = levelRunning && level.tickRateManager().runsNormally();
		if (!levelRunning || (worldTicked && !isTailTick())) {
			particleEngineAddon.asyncparticles$discardParticlesToAdd();
			if (!levelAvailable) {
				tickTaskHelper.disposeTasks();
				return;
			}
		}
		if (worldTicked && isTailTick()) {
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
			// Add deferred particles to the tick queue for next tick.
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
		}, particleEngineAddon::asyncparticles$addDefers); // Add deferred particles to the tick queue for next tick.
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
	public void reload() { // Redirect to clearParticles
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
			// An unresolved entity target is looked up again on the first vibration tick.
			syncParticleTypes.add(VibrationSignalParticle.class);
		}
		syncParticles.clear();
		syncGpuParticles.clear();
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
			particles queues (render order, size): %s,
			GPU particles queues (render order, size): %s,
			particles to add size: %d
			sync particle types: %s,
			Backend: %s
			%s"""
			.formatted(
				timeUsageNano.getAcquire() / 1000000d,
				tickTaskHelper.taskCount(),
				ConfigHelper.getParticleLimit(),
				Minecraft.getInstance().particleEngine.particles.entrySet()
					.stream().map(e -> {
						Queue<Particle> queue = e.getValue();
						return e.getKey() + ": " + queue.size() + "/" + ((IterationSafeEvictingQueue<Particle>) queue).arraySize();
					}).toList(),
				GpuParticleBehavior.getInstance().getGpuParticles().entrySet()
					.stream().map(e -> {
						Queue<TextureSheetParticle> queue = e.getValue();
						return e.getKey() + ": " + queue.size() + "/" + ((IterationSafeEvictingQueue<TextureSheetParticle>) queue).arraySize();
					}).toList(),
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

	public boolean shouldSyncRenderType(Class<? extends ParticleRenderType> aClass) {
		return syncParticleTypes.contains(aClass);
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
		LOGGER.info((ModListHelper.IS_FORGE ? particleEngine.particles.keySet() : ParticleEngine.RENDER_ORDER)
			.stream()
			.collect(Collectors.toMap(ParticleRenderType::getClass, Object::toString)));
		LOGGER.info(particleEngine.particles);
		LOGGER.info(GpuParticleBehavior.getInstance().getGpuParticles());
	}

	public LevelBundle getLevelBundle() {
		return levelBundle;
	}

	public TickExceptionHandler getExceptionHandler() {
		return exceptionHandler;
	}

	public void removeSyncParticlesIf(Predicate<Particle> predicate) {
		syncParticles.values().forEach(sync -> sync.removeIf(predicate));
		syncGpuParticles.values().forEach(sync -> sync.removeIf(predicate));
	}

	public Set<Particle> getSyncParticles(ParticleRenderType renderType) {
		if (!ThreadUtil.isOnMainThread()) {
			return syncParticles.getOrDefault(renderType, Collections.emptySet());
		}
		return syncParticles.computeIfAbsent(renderType, k -> new ReferenceOpenHashSet<>());
	}

	@SuppressWarnings("unchecked")
	public <T extends Particle> Set<T> getSyncGpuParticles(ParticleRenderType renderType) {
		if (!ThreadUtil.isOnMainThread()) {
			return (Set<T>) syncGpuParticles.getOrDefault(renderType, Collections.emptySet());
		}
		return (Set<T>) syncGpuParticles.computeIfAbsent(renderType, k -> new ReferenceOpenHashSet<>());
	}

	public Map<ParticleRenderType, Set<TextureSheetParticle>> getSyncGpuParticles() {
		return syncGpuParticles;
	}
}
