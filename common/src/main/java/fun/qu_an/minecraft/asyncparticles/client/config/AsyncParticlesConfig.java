package fun.qu_an.minecraft.asyncparticles.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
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

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;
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
	public static boolean tick$animationTickMode;
	public static ParticleAsyncMode tick$particleAsyncMode;
	public static boolean tick$gpuOnlyAsyncParticleTick;
	public static boolean tick$tickWeatherAsync;
	public static boolean tick$deferredTextureTick;
	public static int tick$failPerSecLimit;
	public static FailBehavior tick$failBehavior;
	public static boolean tick$suppressCME;
	public static Set<String> tick$syncAnimationClasses = new LinkedHashSet<>();
	public static Set<String> tick$syncParticleClasses = new LinkedHashSet<>();
	public static boolean rendering$gpuAcceleration;
	public static boolean rendering$appendNewParticlesToRenderer;
	public static boolean rendering$shrinkGpuParticleBuffers;
	public static ComputeExecutionStage rendering$computeExecutionStage;
	public static boolean rendering$tickRendererOnMainThread;
	public static ParticleCullingMode rendering$particleCulling;
	public static boolean rendering$cullWeathers;
	public static RainEffect valkyrienSkies$rainEffect;
	public static boolean valkyrienSkies$fixParticleLights;
	public static boolean sable$fixParticleLights;
	public static boolean sable$simplifyParticleSkyLight;
	public static boolean polytone$asyncTick;
	public static boolean polytone$gpuOnlyAsyncTick;
	public static boolean polytone$gpuRendering;
	public static boolean particleStorm$gpuRendering;
	public static boolean opalLight$gpuRenderingCompatibility;
	public static boolean opalLight$destructionColorPrediction;
	public static RainEffect create$rainEffect;
	public static int create$tickRainBlockingRange;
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
		if (CLOTH_CONFIG_LOADED) {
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
			if (!Screen.hasShiftDown()) {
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
			if (Screen.hasShiftDown()) {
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
		mergeDefaults(configObj);

		configObj.flat();
		save(configObj);
	}

	private static void mergeDefaults(ConfigObj configObj) {
//		ConfigObj defaults = new ConfigObj();
//		configObj.tick.syncParticleClasses.addAll(defaults.tick.syncParticleClasses);
//		configObj.tick.syncAnimationClasses.addAll(defaults.tick.syncAnimationClasses);
		ConfigObj.Tick defaults = new ConfigObj.Tick();
		configObj.tick.syncParticleClasses.addAll(defaults.syncParticleClasses);
		configObj.tick.syncAnimationClasses.addAll(defaults.syncAnimationClasses);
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
		ValkyrienSkies valkyrienSkies = new ValkyrienSkies();
		Sable sable = new Sable();
		Polytone polytone = new Polytone();
		ParticleStorm particleStorm = new ParticleStorm();
		OpalLight opalLight = new OpalLight();
		Create create = new Create();
		Mobile mobile = new Mobile();

		void flat() {
			particle.flat();
			tick.flat();
			rendering.flat();
			valkyrienSkies.flat();
			sable.flat();
			polytone.flat();
			particleStorm.flat();
			opalLight.flat();
			create.flat();
			mobile.flat();
		}

		void fold() {
			particle.fold();
			tick.fold();
			rendering.fold();
			valkyrienSkies.fold();
			sable.fold();
			polytone.fold();
			particleStorm.fold();
			opalLight.fold();
			create.fold();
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
				particle$particleLimit = Mth.clamp(particleLimit, MIN_PARTICLE_LIMIT, MAX_PARTICLE_LIMIT);
				particle$cleanupStrategy = requireNonNullElse(cleanupStrategy, ParticleCleanupStrategy.PARALLEL_WITH_TICK);
				particle$parallelQueueRemoval = parallelQueueRemoval;
				particle$parallelQueueEviction = parallelQueueEviction;
				particle$particleLightCache = particleLightCache;
				particle$cullUnderwaterParticleType = SABLE_LOADED || cullUnderwaterParticleType;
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

			boolean animationTickMode = !REIGNOFNETHER_LOADED && !IMMERSIVE_PORTALS_LOADED && !PARTICLE_STORM_LOADED;
			ParticleAsyncMode particleAsyncMode = ParticleAsyncMode.SEQUENTIAL;
			boolean gpuOnlyAsyncParticleTick = false;
			boolean tickWeatherAsync = !PHYSICSMOD_LOADED;
			boolean deferredTextureTick = !AXIOM_LOADED;
			int failPerSecLimit = 5;
			FailBehavior failBehavior = FailBehavior.RAISE_CRASH;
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
				tick$animationTickMode = !REIGNOFNETHER_LOADED && !IMMERSIVE_PORTALS_LOADED && !PARTICLE_STORM_LOADED
					&& animationTickMode;
				tick$particleAsyncMode = (POLYTONE_LOADED || PHYSICSMOD_LOADED) && particleAsyncMode == ParticleAsyncMode.SPLIT
					? ParticleAsyncMode.SEQUENTIAL : requireNonNullElse(particleAsyncMode, ParticleAsyncMode.SEQUENTIAL);
				tick$gpuOnlyAsyncParticleTick = gpuOnlyAsyncParticleTick;
				tick$tickWeatherAsync = tickWeatherAsync && !PHYSICSMOD_LOADED;
				tick$deferredTextureTick = deferredTextureTick && !AXIOM_LOADED;
				tick$failPerSecLimit = Mth.clamp(failPerSecLimit, 0, 256);
				tick$failBehavior = requireNonNullElse(failBehavior, FailBehavior.RAISE_CRASH);
				tick$suppressCME = suppressCME;
				tick$syncAnimationClasses = new LinkedHashSet<>(syncAnimationClasses);
				tick$syncParticleClasses = new LinkedHashSet<>(syncParticleClasses);
			}

			private void fold() {
				animationTickMode = tick$animationTickMode;
				particleAsyncMode = tick$particleAsyncMode;
				gpuOnlyAsyncParticleTick = tick$gpuOnlyAsyncParticleTick;
				tickWeatherAsync = tick$tickWeatherAsync;
				deferredTextureTick = tick$deferredTextureTick;
				failPerSecLimit = tick$failPerSecLimit;
				failBehavior = tick$failBehavior;
				suppressCME = tick$suppressCME;
				syncAnimationClasses.addAll(tick$syncAnimationClasses);
				syncParticleClasses.addAll(tick$syncParticleClasses);
			}
		}

		static class Rendering {
			private Rendering() {
			}

			ParticleCullingMode particleCulling = ParticleCullingMode.SPHERE;
			boolean gpuAcceleration = Backends.supportsGpuAcceleration();
			boolean appendNewParticlesToRenderer = true;
			boolean shrinkGpuParticleBuffers = true;
			ComputeExecutionStage computeExecutionStage = ImmPtlEarlyCompat.AVAILABLE || Backends.backend == Backend.OPENGL_ON_ES
				? ComputeExecutionStage.PARTICLE_RENDERING : ComputeExecutionStage.LEVEL_RENDERING;
			public boolean tickRendererOnMainThread = false;
			boolean cullWeathers = !CONFLUENCE_LOADED;

			private void flat() {
				rendering$particleCulling = requireNonNullElse(particleCulling, ParticleCullingMode.SPHERE);
				rendering$gpuAcceleration = gpuAcceleration && Backends.supportsGpuAcceleration();
				rendering$appendNewParticlesToRenderer = appendNewParticlesToRenderer;
				rendering$shrinkGpuParticleBuffers = shrinkGpuParticleBuffers;
				rendering$computeExecutionStage = ImmPtlEarlyCompat.AVAILABLE || Backends.backend == Backend.OPENGL_ON_ES
					? ComputeExecutionStage.PARTICLE_RENDERING
					: requireNonNullElse(computeExecutionStage, ComputeExecutionStage.LEVEL_RENDERING);
				rendering$cullWeathers = !CONFLUENCE_LOADED && cullWeathers;
				rendering$tickRendererOnMainThread = tickRendererOnMainThread;
			}

			private void fold() {
				particleCulling = rendering$particleCulling;
				gpuAcceleration = rendering$gpuAcceleration;
				appendNewParticlesToRenderer = rendering$appendNewParticlesToRenderer;
				shrinkGpuParticleBuffers = rendering$shrinkGpuParticleBuffers;
				computeExecutionStage = rendering$computeExecutionStage;
				tickRendererOnMainThread = rendering$tickRendererOnMainThread;
				cullWeathers = rendering$cullWeathers;
			}
		}

		static class ValkyrienSkies {
			private ValkyrienSkies() {
			}

			RainEffect rainEffect = RainEffect.STATIONARY;
			boolean fixParticleLights = true;

			private void flat() {
				valkyrienSkies$rainEffect = requireNonNullElse(rainEffect, RainEffect.STATIONARY);
				valkyrienSkies$fixParticleLights = fixParticleLights;
			}

			private void fold() {
				rainEffect = valkyrienSkies$rainEffect;
				fixParticleLights = valkyrienSkies$fixParticleLights;
			}
		}

		static class Sable {
			private Sable() {
			}

			boolean fixParticleLights = true;
			boolean simplifyParticleSkyLight = true;

			private void flat() {
				sable$fixParticleLights = fixParticleLights;
				sable$simplifyParticleSkyLight = simplifyParticleSkyLight;
			}

			private void fold() {
				fixParticleLights = sable$fixParticleLights;
				simplifyParticleSkyLight = sable$simplifyParticleSkyLight;
			}
		}

		static class Polytone {
			private Polytone() {
			}

			boolean takeover = true;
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

		static class OpalLight {
			private OpalLight() {
			}

			boolean gpuRenderingCompatibility = true;
			boolean destructionColorPrediction = true;

			private void flat() {
				opalLight$gpuRenderingCompatibility = gpuRenderingCompatibility;
				opalLight$destructionColorPrediction = destructionColorPrediction;
			}

			private void fold() {
				gpuRenderingCompatibility = opalLight$gpuRenderingCompatibility;
				destructionColorPrediction = opalLight$destructionColorPrediction;
			}
		}

		static class Create {
			private Create() {
			}

			RainEffect rainEffect = RainEffect.ALWAYS;
			int tickRainBlockingRange = PARTICLERAIN_LOADED || PolytoneEarlyCompat.AVAILABLE ? 32 : 16;

			private void flat() {
				create$rainEffect = requireNonNullElse(rainEffect, RainEffect.ALWAYS);
				create$tickRainBlockingRange = Mth.clamp(tickRainBlockingRange, 10, 512);
			}

			private void fold() {
				rainEffect = create$rainEffect;
				tickRainBlockingRange = create$tickRainBlockingRange;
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
