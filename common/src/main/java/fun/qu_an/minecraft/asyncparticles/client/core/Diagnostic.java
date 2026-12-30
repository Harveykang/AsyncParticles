package fun.qu_an.minecraft.asyncparticles.client.core;

import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.config.ParticleAsyncMode;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.IParticleRenderer;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration.opengl.MappingFailure;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionTracker;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.ref.WeakReference;
import java.util.function.Supplier;

import static fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil.toThrowDirectly;

public class Diagnostic {
	private static final Logger LOGGER = LogManager.getLogger();
	private static boolean warnedWorkerLegacyRandom = false;
	private static boolean illegalEntityStorageAccess = false;
	private static boolean warnedBlockEntityStorageAccess = false;
	private static final Object PARTICLE_TICK_ERROR_LOCK = new Object();
	private static WeakReference<LevelBundle> firstFailedParticleTick;
	private static boolean particleRenderFailed = false;
	private static boolean temporaryMark_gpuOnlyAsyncParticleTick = false;
	private static boolean temporaryMark_disableAnimationTick = false;
	private static boolean temporaryMark_disableAsyncRainTick = false;
	private static boolean temporaryMark_disableAsyncParticleTick = false;
	private static final ExceptionTracker.ExceptionQueue GPU_MAPPING_FAILURES = new ExceptionTracker.ExceptionQueue();
	private static boolean temporaryMark_DisableGpuParticles;
	private static String gpuMappingFailureReason = "";
	private static String shaderFailureReason;
	private static boolean warnedGetGpuLightFailure;

	public static boolean isTemporaryDisableGpuParticles() {
		return temporaryMark_DisableGpuParticles;
	}

	public static void onGpuMappingFailure(MappingFailure failure, IParticleRenderer renderer) {
		boolean repeated = GPU_MAPPING_FAILURES.push(30_000, 6);
		if (repeated) {
			onRepeatedGpuMappingFailure(failure);
		}
		if (failure.canReleaseGlResources) {
			try {
				renderer.close();
			} catch (Throwable e) {
				failure.addSuppressed(e);
			}
		}
		LOGGER.error("[AsyncParticles] {}: {}", renderer.getClass().getSimpleName(), repeated
			? "6 buffer mapping failures within 30s. GPU particle acceleration temporarily disabled"
			: "GPU buffer mapping failed. Rebuilding the renderer on next use", failure);
	}

	public static void onRepeatedGpuMappingFailure(Exception failure) {
		gpuMappingFailureReason = "GPU mapping failure: " + failure.getClass().getSimpleName() + ": " + failure.getMessage();
		temporaryMark_DisableGpuParticles = true;
		AsyncTickBehavior.getInstance().reloadLater();
	}

	public static String getReasonsForDisablingGpuParticles() {
		return shaderFailureReason != null ? shaderFailureReason : gpuMappingFailureReason;
	}

	public static void onShaderLinkFailure(Throwable e) {
		shaderFailureReason = "Shader failure: " + e;
		temporaryMark_DisableGpuParticles = true;
	}

	private static void sendChat(Supplier<MutableComponent> component) {
		Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.getChat()
			.addMessage(component.get().withStyle(ChatFormatting.DARK_RED)));
	}

	public static void onWorkerLegacyRandomAccess() {
		if (warnedWorkerLegacyRandom) {
			return;
		}
		warnedWorkerLegacyRandom = true;
		LOGGER.warn("[AsyncParticles] Particle worker accessed LegacyRandomSource.", new IllegalStateException("LegacyRandomSource access on particle worker"));
		sendChat(() -> {
			Component link = Component.literal("GitHub Issue")
				.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
				.withStyle(ChatFormatting.UNDERLINE);
			return Component.literal("[AsyncParticles] ").append(MixinConfigHelper.isSafeLegacyRandom()
				? Component.translatable("chat.asyncparticles.warn.worker_access_legacy_random.unexpected", link)
				: Component.translatable("chat.asyncparticles.warn.worker_access_legacy_random",
					Component.translatable("config.asyncparticles.mixin.safeLegacyRandom"), link));
		});
	}

	public static void illegalEntityStorageAccess() {
		if (!ThreadUtil.isOnParticleThread()) {
			return;
		}
		if (!MixinConfigHelper.isSafeEntityAccess()) {
			switch (AsyncTickBehavior.PHASE.get()) {
				case ANIMATE_TICK -> errorAsyncAnimateTick(new IllegalStateException(""));
				case WEATHER_TICK -> errorAsyncWeatherTick(new IllegalStateException(""));
				default -> {
					synchronized (PARTICLE_TICK_ERROR_LOCK) {
						if (illegalEntityStorageAccess) {
							return;
						}
						illegalEntityStorageAccess = true;
					}
					LOGGER.error("""
										 [AsyncParticles] Entity storage accessed off the main thread!
										 Consider enabling 'safeEntityAccess'.""", new IllegalStateException(""));
					sendChat(() -> Component.literal("[AsyncParticles] ").append(
						Component.translatable("chat.asyncparticles.warn.get_entities_off_main_thread",
							Component.translatable("config.asyncparticles.mixin.safeEntityAccess"),
							Component.literal("GitHub Issue")
							.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
							.withStyle(ChatFormatting.UNDERLINE))));
				}
			}
		} else {
			switch (AsyncTickBehavior.PHASE.get()) {
				case ANIMATE_TICK -> {
					synchronized (PARTICLE_TICK_ERROR_LOCK) {
						if (temporaryMark_disableAnimationTick) {
							return;
						}
						temporaryMark_disableAnimationTick = true;
					}
					LOGGER.error("[AsyncParticles] Safe Entity Access blocked a query on an unsupported entity list. Temporarily disabled 'Async Animation Tick'.",
								 new IllegalStateException(""));
					sendChat(() -> {
						Component issue = Component.literal("GitHub Issue")
							.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
							.withStyle(ChatFormatting.UNDERLINE);
						return Component.literal("[AsyncParticles] ")
							.append(Component.translatable("chat.asyncparticles.warn.unsupported_entity_list.disabled",
														   Component.translatable("config.asyncparticles.mixin.safeEntityAccess"),
														   Component.translatable("config.asyncparticles.tick.animationTickMode"),
														   issue));
					});
				}
				case WEATHER_TICK -> {
					synchronized (PARTICLE_TICK_ERROR_LOCK) {
						if (temporaryMark_disableAsyncRainTick) {
							return;
						}
						temporaryMark_disableAsyncRainTick = true;
					}
					LOGGER.error("[AsyncParticles] Safe Entity Access blocked a query on an unsupported entity list. Temporarily disabled 'Async Weather Tick'.",
								 new IllegalStateException(""));
					sendChat(() -> {
						Component issue = Component.literal("GitHub Issue")
							.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
							.withStyle(ChatFormatting.UNDERLINE);
						return Component.literal("[AsyncParticles] ")
							.append(Component.translatable("chat.asyncparticles.warn.unsupported_entity_list.disabled",
														   Component.translatable("config.asyncparticles.mixin.safeEntityAccess"),
														   Component.translatable("config.asyncparticles.tick.tickWeatherAsync"),
														   issue));
					});
				}
				default -> {
					synchronized (PARTICLE_TICK_ERROR_LOCK) {
						if (illegalEntityStorageAccess) {
							return;
						}
						illegalEntityStorageAccess = true;
					}
					LOGGER.error("[AsyncParticles] Safe Entity Access blocked a query on an unsupported entity list.",
								 new IllegalStateException(""));
					sendChat(() -> {
						Component issue = Component.literal("GitHub Issue")
							.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
							.withStyle(ChatFormatting.UNDERLINE);
						return Component.literal("[AsyncParticles] ")
							.append(Component.translatable("chat.asyncparticles.warn.unsupported_entity_list",
														   Component.translatable("config.asyncparticles.mixin.safeEntityAccess"),
														   issue));
					});
				}
			}
		}
	}

	public static void illegalBlockEntityStorageAccess() {
		if (!ThreadUtil.isOnParticleThread()) {
			return;
		}
		switch (AsyncTickBehavior.PHASE.get()) {
			case ANIMATE_TICK -> {
				errorAsyncAnimateTick(new IllegalStateException("Block entity storage write during animateTick"));
				return;
			}
			case WEATHER_TICK -> {
				errorAsyncWeatherTick(new IllegalStateException("Block entity storage write during weather tick"));
				return;
			}
		}
		if (warnedBlockEntityStorageAccess) {
			return;
		}
		warnedBlockEntityStorageAccess = true;
		LOGGER.error("""
			[AsyncParticles] Block entity storage accessed off the main thread!
			Consider enabling 'safeBlockEntityMap'.""", new IllegalStateException(""));
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.get_block_entity_off_main_thread",
				Component.translatable("config.asyncparticles.mixin.safeBlockEntityMap"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))));
	}

	public static void errorParticleRenderOnMainThread(Exception e) {
		if (particleRenderFailed || AsyncParticlesConfig.tick$gpuOnlyAsyncParticleTick
			|| AsyncParticlesConfig.tick$particleAsyncMode == ParticleAsyncMode.DISABLE) {
			throw toThrowDirectly(e);
		}
		particleRenderFailed = true;
		temporaryMark_gpuOnlyAsyncParticleTick = true;
		LOGGER.error("""
				[AsyncParticles] Unexpected error while rendering particles on the main thread.
				Temporarily enabled 'gpuOnlyAsyncParticleTick' internally. You may also want to turn it on manually,\
				 otherwise this error will recur after restarting the game.
				If crashes persist after this fallback takes effect, the cause may be unrelated to AsyncParticles.
				It is highly recommended to report this error to {} to help the author identify and fix potential issues.""",
			AsyncParticlesClient.ISSUE_URL, e);
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.error_during_main_thread_particle_rendering",
				e.toString(),
				Component.translatable("config.asyncparticles.tick.gpuOnlyAsyncParticleTick"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))));
	}

	public static void errorAsyncParticleTick(Exception e) {
		boolean gpuOnly;
		synchronized (PARTICLE_TICK_ERROR_LOCK) {
			if (temporaryMark_disableAsyncParticleTick) {
				return;
			}
			LevelBundle batch = AsyncTickBehavior.getInstance().getLevelBundle();
			if (firstFailedParticleTick != null && firstFailedParticleTick.refersTo(batch)) {
				return;
			}
			gpuOnly = AsyncParticlesConfig.tick$gpuOnlyAsyncParticleTick || firstFailedParticleTick != null;
			if (!gpuOnly) {
				firstFailedParticleTick = new WeakReference<>(batch);
				temporaryMark_gpuOnlyAsyncParticleTick = true;
			}
		}
		if (gpuOnly) {
			errorAsyncGpuParticleTick(e);
			return;
		}
		LOGGER.error("""
				[AsyncParticles] Unexpected error while ticking particles asynchronously.
				This is likely caused by a race condition between the particle tick and render methods.
				Temporarily enabled 'gpuOnlyAsyncParticleTick' internally. You may also want to turn it on manually,\
				 otherwise this error will recur after restarting the game.
				It is highly recommended to report this error to {} to help the author identify and fix potential issues.""",
			AsyncParticlesClient.ISSUE_URL, e);
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.error_during_async_particle_tick",
				e.toString(),
				Component.translatable("config.asyncparticles.tick.gpuOnlyAsyncParticleTick"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))));
	}

	public static boolean isTemporaryGpuOnlyAsyncParticleTick() {
		return temporaryMark_gpuOnlyAsyncParticleTick;
	}

	public static void errorAsyncGpuParticleTick(Exception e) {
		synchronized (PARTICLE_TICK_ERROR_LOCK) {
			if (temporaryMark_disableAsyncParticleTick) {
				return;
			}
			temporaryMark_disableAsyncParticleTick = true;
		}
		AsyncTickBehavior.getInstance().reloadLater();
		LOGGER.error("""
				[AsyncParticles] Unexpected error while ticking GPU particles asynchronously.
				The cause is currently unknown.
				Temporarily disabled 'Async Particle Tick' internally.
				It is highly recommended to report this error to {} to help the author identify and fix potential issues.""",
			AsyncParticlesClient.ISSUE_URL, e);
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.error_during_async_gpu_particle_tick",
				e.toString(),
				Component.translatable("config.asyncparticles.tick.particleAsyncMode"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))));
	}

	public static boolean isTemporaryDisableAsyncParticleTick() {
		return temporaryMark_disableAsyncParticleTick;
	}

	public static void errorAsyncAnimateTick(Exception e) {
		synchronized (PARTICLE_TICK_ERROR_LOCK) {
			if (temporaryMark_disableAnimationTick) {
				return;
			}
			temporaryMark_disableAnimationTick = true;
		}
		LOGGER.error("""
			[AsyncParticles] Error during animateTick.
			This is likely caused by an incompatible injection into the animateTick method.
				Temporarily disabled 'Async Animation Tick' internally. You may also want to turn it off manually,\
				 otherwise this error will recur after restarting the game.""", e);
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.error_during_async_incompatible_injection",
				"animateTick",
				e.toString(),
				Component.translatable("config.asyncparticles.tick.animationTickMode"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))
		));
	}

	public static boolean isTemporaryDisableAnimationTick() {
		return temporaryMark_disableAnimationTick;
	}

	public static void errorAsyncWeatherTick(Exception e) {
		synchronized (PARTICLE_TICK_ERROR_LOCK) {
			if (temporaryMark_disableAsyncRainTick) {
				return;
			}
			temporaryMark_disableAsyncRainTick = true;
		}
		LOGGER.error("""
			[AsyncParticles] Error during rain tick.
			This is likely caused by an incompatible injection into the rain tick method.
				Temporarily disabled 'Async Weather Tick' internally. You may also want to turn it off manually,\
				 otherwise this error will recur after restarting the game.""", e);
		sendChat(() -> Component.literal("[AsyncParticles] ").append(
			Component.translatable("chat.asyncparticles.warn.error_during_async_incompatible_injection",
				"tickRain",
				e.toString(),
				Component.translatable("config.asyncparticles.tick.tickWeatherAsync"),
				Component.literal("GitHub Issue")
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
					.withStyle(ChatFormatting.UNDERLINE))
		));
	}

	public static boolean isTemporaryDisableAsyncRainTick() {
		return temporaryMark_disableAsyncRainTick;
	}

	public static void reset() {
		GPU_MAPPING_FAILURES.clear();
		gpuMappingFailureReason = "";
		temporaryMark_DisableGpuParticles = shaderFailureReason != null;
		warnedWorkerLegacyRandom = false;
		illegalEntityStorageAccess = false;
		warnedBlockEntityStorageAccess = false;
		firstFailedParticleTick = null;
		particleRenderFailed = false;
		temporaryMark_gpuOnlyAsyncParticleTick = false;
		temporaryMark_disableAnimationTick = false;
		temporaryMark_disableAsyncRainTick = false;
		temporaryMark_disableAsyncParticleTick = false;
	}

	public static void onWorkerEntityLifecycle() {
		switch (AsyncTickBehavior.PHASE.get()) {
			case ANIMATE_TICK -> errorAsyncAnimateTick(new IllegalStateException("Entity lifecycle operation on a particle thread"));
			case WEATHER_TICK -> errorAsyncWeatherTick(new IllegalStateException("Entity lifecycle operation on a particle thread"));
			default -> {
				synchronized (PARTICLE_TICK_ERROR_LOCK) {
					if (temporaryMark_disableAsyncParticleTick) {
						return;
					}
					temporaryMark_disableAsyncParticleTick = true;
				}
				AsyncTickBehavior.getInstance().reloadLater();
				LOGGER.error("[AsyncParticles] A particle thread attempted an entity lifecycle operation. Temporarily disabling async particle ticking.",
					new IllegalStateException("Entity lifecycle operation on a particle thread"));
				sendChat(() -> Component.literal("[AsyncParticles] ").append(
					Component.translatable("chat.asyncparticles.warn.entity_lifecycle_on_particle_thread",
						Component.translatable("config.asyncparticles.tick.particleAsyncMode"),
						Component.literal("GitHub Issue")
							.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, AsyncParticlesClient.ISSUE_URL)))
							.withStyle(ChatFormatting.UNDERLINE))
				));
			}
		}
	}

	public static synchronized void onGetGpuLightFailure(Exception e) {
		if (!warnedGetGpuLightFailure) {
			warnedGetGpuLightFailure = true;
			LOGGER.error("Error while getting GPU light level. This is likely caused by an incompatible mod.", e);
		}
	}
}
