package fun.qu_an.minecraft.asyncparticles.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Contract;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static java.util.Objects.requireNonNullElse;

public class AsyncParticlesConfig {
	public static final int MIN_PARTICLE_LIMIT = 1024;
	public static final int DEFAULT_PARTICLE_LIMIT = 16384;
	public static final int MAX_PARTICLE_LIMIT = 262144;
	public static final int VERSION = 2;
	public static final Path CONFIG_FILE = Path.of("config", AsyncParticlesClient.MOD_ID, AsyncParticlesClient.MOD_ID + ".json");
	static final Gson GSON = new GsonBuilder()
		.setLenient()
		.setPrettyPrinting()
		.disableHtmlEscaping()
		.create();
	static final Logger LOGGER = LogUtils.getLogger();
	public static int particle$particleLimit;
	public static ParticleCleanupStrategy particle$cleanupStrategy;
	public static boolean particle$parallelQueueRemoval;
	public static boolean particle$parallelQueueEviction;
	public static boolean particle$particleLightCache;
	public static boolean particle$cullUnderwaterParticleType;
	public static boolean tick$asyncAnimateTick;
	public static ParticleAsyncMode tick$particleAsyncMode;
	public static boolean tick$gpuOnlyAsyncParticleTick;
	public static boolean tick$tickWeatherAsync;
	public static boolean tick$deferredTextureTick;
	public static int tick$failPerSecLimit;
	public static boolean tick$suppressCME;
	public static Set<String> tick$syncAnimationClasses = new LinkedHashSet<>();
	public static Set<String> tick$syncParticleClasses = new LinkedHashSet<>();
	public static boolean rendering$gpuAcceleration;
	public static boolean rendering$appendNewParticlesToRenderer;
	public static boolean rendering$shrinkGpuParticleBuffers;
	public static ComputeExecutionStage rendering$computeExecutionStage;
	public static boolean rendering$tickRendererOnMainThread;
	public static boolean polytone$asyncTick;
	public static boolean polytone$gpuOnlyAsyncTick;
	public static boolean polytone$gpuRendering;
	public static boolean particleStorm$gpuRendering;

	public static boolean mobile$multiDrawWorkaround;

	static {
		LOGGER.debug("AsyncParticlesConfig initialized.");
		try {
			load();
		} catch (Throwable e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	public static Screen newConfigScreen(Screen parent) {
		if (ModListHelper.CLOTH_CONFIG_LOADED) {
			return ClothConfigMenus.screen(parent);
		} else {
			return fallBackScreen(parent);
		}
	}

	private static Screen fallBackScreen(Screen parent) {
		FallbackScreen fallbackScreen = new FallbackScreen(
			parent,
			Component.translatable("gui.asyncparticles.menu-unavailable"),
			Component.translatable("gui.asyncparticles.menu-unavailable.message"),
			Component.translatable("gui.back"),
			current -> Minecraft.getInstance().setScreen(current.parent),
			Component.translatable("gui.asyncparticles.reload"),
			current -> Minecraft.getInstance().setScreen(
				new ConfirmScreen(b -> {
					MutableComponent msg = Component.translatable("gui.asyncparticles.menu-unavailable.message");
					if (!b) {
						current.message = msg;
						Minecraft.getInstance().setScreen(current);
						return;
					}
					try {
						AsyncParticlesConfig.load();
					} catch (Exception e) {
						current.message = msg.append("\n").append(
							Component.translatable("gui.asyncparticles.failed-to-reload", e.toString())
								.withStyle(ChatFormatting.DARK_RED));
						Minecraft.getInstance().setScreen(current);
						return;
					} finally {
						AsyncTickBehavior.getInstance().reloadLater();
					}
					current.message = msg.append("\n").append(
						Component.translatable("gui.asyncparticles.reload-successfully")
							.withStyle(ChatFormatting.DARK_GREEN));
					Minecraft.getInstance().setScreen(current);
				},
					Component.translatable("gui.asyncparticles.menu-unavailable"),
					Component.translatable("gui.asyncparticles.reload-confirmation"))));
		@SuppressWarnings("unchecked")
		BiConsumer<FallbackScreen, Button>[] tickCallbacks = new BiConsumer[2];
		Consumer<FallbackScreen> reloadCallback = fallbackScreen.buttonRightCallback;
		tickCallbacks[0] = (fs, br) -> {
			if (!Minecraft.getInstance().hasShiftDown()) {
				return;
			}
			br.setMessage(Component.translatable("gui.asyncparticles.reset")
				.withStyle(ChatFormatting.RED));
			fs.buttonRightTick = tickCallbacks[1];
			fs.buttonRightCallback = current -> Minecraft.getInstance().setScreen(
				new ConfirmScreen(b -> {
					MutableComponent msg = Component.translatable("gui.asyncparticles.menu-unavailable.message");
					if (!b) {
						current.message = msg;
						Minecraft.getInstance().setScreen(current);
						return;
					}
					try {
						AsyncParticlesConfig.reset();
					} catch (Exception e) {
						current.message = msg.append("\n").append(
							Component.translatable("gui.asyncparticles.failed-to-reset", e.toString())
								.withStyle(ChatFormatting.DARK_RED));
						Minecraft.getInstance().setScreen(current);
						return;
					} finally {
						AsyncTickBehavior.getInstance().reloadLater();
					}
					current.message = msg.append("\n").append(
						Component.translatable("gui.asyncparticles.reset-successfully")
							.withStyle(ChatFormatting.DARK_GREEN));
					Minecraft.getInstance().setScreen(current);
				},
					Component.translatable("gui.asyncparticles.menu-unavailable"),
					Component.translatable("gui.asyncparticles.reset-confirmation")
						.withStyle(ChatFormatting.RED)));
		};
		tickCallbacks[1] = (fs, br) -> {
			if (Minecraft.getInstance().hasShiftDown()) {
				return;
			}
			br.setMessage(Component.translatable("gui.asyncparticles.reload"));
			fs.buttonRightTick = tickCallbacks[0];
			fs.buttonRightCallback = reloadCallback;
		};
		fallbackScreen.buttonRightTick = tickCallbacks[0];
		return fallbackScreen;
	}

	public static void load() throws IOException, JsonParseException {
		if (!Files.exists(CONFIG_FILE)) {
			Files.createDirectories(CONFIG_FILE.getParent());
			Files.createFile(CONFIG_FILE);
			reset();
			return;
		}

		ConfigObj configObj;
		try (BufferedReader json = Files.newBufferedReader(CONFIG_FILE)) {
			configObj = GSON.fromJson(json, ConfigObj.class);
		}
		if (configObj == null) {
			reset();
			return;
		}
		configObj = upgrade(configObj.version, configObj);
		ConfigObj.Tick defaults = new ConfigObj.Tick();
		configObj.tick.syncParticleClasses = mergeDefaults(defaults.syncParticleClasses, configObj.tick.syncParticleClasses);
		configObj.tick.syncAnimationClasses = mergeDefaults(defaults.syncAnimationClasses, configObj.tick.syncAnimationClasses);

		configObj.flat();
		save(configObj);
	}

	private static Set<String> mergeDefaults(Set<String> defaults, Set<String> configured) {
		if (configured != null) {
			defaults.addAll(configured);
		}
		return defaults;
	}

	@Contract
	private static ConfigObj upgrade(int ver, ConfigObj configObj) {
		if (VERSION != 2) {
			throw new RuntimeException("I forgot to update the upgrade method.");
		}
		return switch (ver) {
			case 2 -> configObj;
			case 1 -> {
				configObj.particle.parallelQueueEviction = false;
				configObj.particle.parallelQueueRemoval = false;
				yield configObj;
			}
			default -> new ConfigObj();
		};
	}

	public static void save() throws IOException, JsonParseException {
		ConfigObj configObj = new ConfigObj();
		configObj.fold();
		save(configObj);
	}

	public static void reset() throws IOException {
		ConfigObj configObj = new ConfigObj();
		configObj.flat();
		save(configObj);
	}

	private static void save(ConfigObj configObj) throws IOException {
		configObj.version = VERSION;
		try (BufferedWriter writer = Files.newBufferedWriter(CONFIG_FILE)) {
			GSON.toJson(configObj, writer);
		}
	}

	static ConfigObj getCurrentConfig() {
		ConfigObj configObj = new ConfigObj();
		configObj.fold();
		return configObj;
	}

	static ConfigObj getDefaultConfigExceptCollections() {
		ConfigObj configObj = new ConfigObj();
		ConfigObj currentConfig = getCurrentConfig();
		configObj.tick.syncAnimationClasses = currentConfig.tick.syncAnimationClasses;
		configObj.tick.syncParticleClasses = currentConfig.tick.syncParticleClasses;
		return configObj;
	}

	static ConfigObj getDefaultConfig() {
		return new ConfigObj();
	}

	static class ConfigObj {
		private ConfigObj() {
		}

		int version = 0; // 0 means no version, will reset to default values.
		Particle particle = new Particle();
		Tick tick = new Tick();
		Rendering rendering = new Rendering();
		Polytone polytone = new Polytone();
		ParticleStorm particleStorm = new ParticleStorm();
		Mobile mobile = new Mobile();

		void flat() {
			particle.flat();
			tick.flat();
			rendering.flat();
			polytone.flat();
			particleStorm.flat();
			mobile.flat();
		}

		void fold() {
			particle.fold();
			tick.fold();
			rendering.fold();
			polytone.fold();
			particleStorm.fold();
			mobile.fold();
		}

		static class Particle {
			private Particle() {
			}

			int particleLimit = DEFAULT_PARTICLE_LIMIT;
			ParticleCleanupStrategy cleanupStrategy = ParticleCleanupStrategy.PARALLEL_WITH_TICK;
			boolean parallelQueueRemoval = false;
			boolean parallelQueueEviction = false;
			boolean particleLightCache = true;
			boolean cullUnderwaterParticleType = true;

			private void flat() {
				particle$particleLimit = Math.clamp(particleLimit, MIN_PARTICLE_LIMIT, MAX_PARTICLE_LIMIT);
				particle$cleanupStrategy = requireNonNullElse(cleanupStrategy, ParticleCleanupStrategy.PARALLEL_WITH_TICK);
				particle$parallelQueueRemoval = parallelQueueRemoval;
				particle$parallelQueueEviction = parallelQueueEviction;
				particle$particleLightCache = particleLightCache;
				particle$cullUnderwaterParticleType = cullUnderwaterParticleType;
			}

			private void fold() {
				particleLimit = particle$particleLimit;
				cleanupStrategy = particle$cleanupStrategy;
				parallelQueueRemoval = particle$parallelQueueRemoval;
				parallelQueueEviction = particle$parallelQueueEviction;
				particleLightCache = particle$particleLightCache;
				cullUnderwaterParticleType = particle$cullUnderwaterParticleType;
			}
		}

		static class Tick {
			private Tick() {
			}

			boolean animationTickMode = !ModListHelper.IMMERSIVE_PORTALS_LOADED && !ModListHelper.PARTICLE_STORM_LOADED;
			ParticleAsyncMode particleAsyncMode = ParticleAsyncMode.SEQUENTIAL;
			boolean gpuOnlyAsyncParticleTick = false;
			boolean tickWeatherAsync = !ModListHelper.PHYSICSMOD_LOADED;
			boolean deferredTextureTick = !ModListHelper.AXIOM_LOADED;
			int failPerSecLimit = 5;
			boolean suppressCME = false;
			Set<String> syncAnimationClasses = new LinkedHashSet<>();
			Set<String> syncParticleClasses = new LinkedHashSet<>();

			{
				syncParticleClasses.add("pigcart.particlerain.particle.BlockDisplayParticle");
				syncParticleClasses.add("org.mesdag.particlestorm.particle.MolangParticleInstance");
				syncParticleClasses.add("com.goby56.wakes.particle.custom.SplashPlaneParticle");
				syncParticleClasses.add("com.leclowndu93150.wakes.particle.custom.SplashPlaneParticle");
				syncParticleClasses.add("com.endertech.minecraft.mods.adchimneys.particles.ModernSmokeParticle$Instance");
			}

			private void flat() {
				tick$asyncAnimateTick = !ModListHelper.IMMERSIVE_PORTALS_LOADED && !ModListHelper.PARTICLE_STORM_LOADED && animationTickMode;
				tick$particleAsyncMode = (ModListHelper.POLYTONE_LOADED || ModListHelper.PHYSICSMOD_LOADED) && particleAsyncMode == ParticleAsyncMode.SPLIT
					? ParticleAsyncMode.SEQUENTIAL : requireNonNullElse(particleAsyncMode, ParticleAsyncMode.SEQUENTIAL);
				tick$gpuOnlyAsyncParticleTick = gpuOnlyAsyncParticleTick;
				tick$tickWeatherAsync = tickWeatherAsync && !ModListHelper.PHYSICSMOD_LOADED;
				tick$deferredTextureTick = deferredTextureTick && !ModListHelper.AXIOM_LOADED;
				tick$failPerSecLimit = Math.clamp(failPerSecLimit, 0, 256);
				tick$suppressCME = suppressCME;
				tick$syncAnimationClasses = new LinkedHashSet<>(syncAnimationClasses);
				tick$syncParticleClasses = new LinkedHashSet<>(syncParticleClasses);
			}

			private void fold() {
				animationTickMode = tick$asyncAnimateTick;
				particleAsyncMode = tick$particleAsyncMode;
				gpuOnlyAsyncParticleTick = tick$gpuOnlyAsyncParticleTick;
				tickWeatherAsync = tick$tickWeatherAsync;
				deferredTextureTick = tick$deferredTextureTick;
				failPerSecLimit = tick$failPerSecLimit;
				suppressCME = tick$suppressCME;
				syncAnimationClasses.addAll(tick$syncAnimationClasses);
				syncParticleClasses.addAll(tick$syncParticleClasses);
			}
		}

		static class Rendering {
			private Rendering() {
			}

			boolean gpuAcceleration = Backends.supportsGpuAcceleration();
			boolean appendNewParticlesToRenderer = true;
			boolean shrinkGpuParticleBuffers = true;
			ComputeExecutionStage computeExecutionStage = ImmPtlEarlyCompat.AVAILABLE || Backends.backend == Backend.OPENGL_ON_ES
				? ComputeExecutionStage.PARTICLE_RENDERING : ComputeExecutionStage.LEVEL_RENDERING;
			public boolean tickRendererOnMainThread = false;

			private void flat() {
				rendering$gpuAcceleration = gpuAcceleration && Backends.supportsGpuAcceleration();
				rendering$appendNewParticlesToRenderer = appendNewParticlesToRenderer;
				rendering$shrinkGpuParticleBuffers = shrinkGpuParticleBuffers;
				rendering$computeExecutionStage = ImmPtlEarlyCompat.AVAILABLE || Backends.backend == Backend.OPENGL_ON_ES
					? ComputeExecutionStage.PARTICLE_RENDERING : requireNonNullElse(computeExecutionStage, ComputeExecutionStage.LEVEL_RENDERING);
				rendering$tickRendererOnMainThread = tickRendererOnMainThread;

			}

			private void fold() {
				gpuAcceleration = rendering$gpuAcceleration;
				appendNewParticlesToRenderer = rendering$appendNewParticlesToRenderer;
				shrinkGpuParticleBuffers = rendering$shrinkGpuParticleBuffers;
				computeExecutionStage = rendering$computeExecutionStage;
				tickRendererOnMainThread = rendering$tickRendererOnMainThread;
			}
		}

		static class Polytone {
			private Polytone() {
			}

			boolean asyncTick = true;
			boolean gpuOnlyAsyncTick = false;
			boolean gpuRendering = true;

			private void flat() {
				polytone$asyncTick = asyncTick;
				polytone$gpuOnlyAsyncTick = gpuOnlyAsyncTick;
				polytone$gpuRendering = gpuRendering;
			}

			private void fold() {
				asyncTick = polytone$asyncTick;
				gpuOnlyAsyncTick = polytone$gpuOnlyAsyncTick;
				gpuRendering = polytone$gpuRendering;
			}
		}

		static class ParticleStorm {
			private ParticleStorm() {
			}

			boolean gpuRendering = true;

			private void flat() {
				particleStorm$gpuRendering = gpuRendering;
			}

			private void fold() {
				gpuRendering = particleStorm$gpuRendering;
			}
		}

		static class Mobile {
			private Mobile() {
			}

			boolean multiDrawWorkaround = true;

			private void flat() {
				mobile$multiDrawWorkaround = multiDrawWorkaround;
			}

			private void fold() {
				multiDrawWorkaround = mobile$multiDrawWorkaround;
			}
		}
	}
}
