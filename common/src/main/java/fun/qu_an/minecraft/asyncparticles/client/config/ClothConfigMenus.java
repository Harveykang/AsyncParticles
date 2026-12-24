package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;
import fun.qu_an.minecraft.asyncparticles.client.compat.cloth_config.AbstractConfigEntryAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.cloth_config.AbstractListListEntryAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.cloth_config.ButtonListEntry;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormDiagnostic;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.CompatibilityTryItButton.CompatibilityTryIt;
import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backend;
import fun.qu_an.minecraft.asyncparticles.client.core.backend.Backends;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.TranslatableEnum;
import me.shedaniel.clothconfig2.api.*;
import me.shedaniel.clothconfig2.gui.AbstractConfigScreen;
import me.shedaniel.clothconfig2.gui.entries.AbstractListListEntry;
import net.mehvahdjukaar.polytone.Polytone;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;

// No more NoClassDefFoundError
class ClothConfigMenus {
	public static Screen screen(Screen parent) {
		return screen(parent, ConfigBundle.create(), MixinConfigBundle.create(), 0, null);
	}

	static Screen screen(Screen parent,
						 ConfigBundle bundle,
						 MixinConfigBundle mixinBundle,
						 int selectedCategoryIndex,
						 @Nullable CompatibilityTryIt compatibilityTryIt) {
		ConfigBuilder builder = ConfigBuilder.create()
			.setParentScreen(parent)
			.setTitle(Component.translatable("gui.asyncparticles"))
			.setTransparentBackground(true);
		ConfigEntryBuilder entryBuilder = builder.entryBuilder();
		ConfigEntryBuilder revertButtonEntryBuilder = builder.entryBuilder()
			.setResetButtonKey(Component.translatable("gui.asyncparticles.revert"));

		buildParticleCategory(builder, entryBuilder, bundle);
		buildTickCategory(builder, entryBuilder, revertButtonEntryBuilder, bundle);
		buildRenderingCategory(builder, entryBuilder, bundle);
		buildIntegrationCategory(builder, entryBuilder, revertButtonEntryBuilder, bundle, mixinBundle);
		buildMixinCategory(builder, entryBuilder, revertButtonEntryBuilder, bundle, mixinBundle);
		buildMobileCategory(builder, entryBuilder, bundle);
		buildDevCategory(builder, entryBuilder);

		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesMixinConfig.MixinConfigObj displayMixinConfig = mixinBundle.displayConfig();
		builder.setSavingRunnable(() -> {
			boolean previousPolytoneAsyncTick = false;
			if (PolytoneEarlyCompat.AVAILABLE) {
				previousPolytoneAsyncTick = Polytone.CONFIGS.particlesOffThread.get();
			}
			try {
				displayConfig.flat();
				AsyncParticlesConfig.save();
				displayMixinConfig.flat();
				AsyncParticlesMixinConfig.save();
				DevRuntimeDebug.apply();
			} catch (Exception e) {
				AsyncParticlesConfig.LOGGER.error("Failed to save config", e);
				Minecraft mc = Minecraft.getInstance();
				Screen configScreen = mc.screen;
				ThreadUtil.enqueueClientTask(() -> {
					Screen prevScreen = mc.screen;
					mc.setScreen(new FallbackScreen(
						null,
						Component.translatable("gui.asyncparticles.error"),
						Component.translatable("gui.asyncparticles.failed-to-save", e.toString()),
						Component.translatable("gui.back"),
						current -> Minecraft.getInstance().setScreen(configScreen),
						Component.translatable("gui.continue"),
						current -> Minecraft.getInstance().setScreen(prevScreen)));
				});
			}
			AsyncTickBehavior.getInstance().reloadLater();
			if (PolytoneEarlyCompat.AVAILABLE
				&& previousPolytoneAsyncTick != Polytone.CONFIGS.particlesOffThread.get()) {
				ThreadUtil.enqueueClientTask(() -> Minecraft.getInstance().reloadResourcePacks());
			}
		});

		builder.setAfterInitConsumer(screen -> screen.addRenderableWidget(
			new CompatibilityTryItButton(screen, displayConfig, displayMixinConfig, compatibilityTryIt)));

		Screen screen = builder.build();
		((AbstractConfigScreen) screen).selectedCategoryIndex = selectedCategoryIndex;
		return screen;
	}

	private static void buildParticleCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigBundle bundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();
		// region Particle Category
		builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.particle"))
			.addEntry(modifyOriginal(entryBuilder
				.startIntField(Component.translatable("config.asyncparticles.particle.particleLimit"),
					displayConfig.particle.particleLimit)
				.setDefaultValue(defaultConfig.particle.particleLimit)
				.setTooltip(Component.translatable("config.asyncparticles.particle.particleLimit.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.particle.particleLimit = newValue)
				.setMin(AsyncParticlesConfig.MIN_PARTICLE_LIMIT)
				.setMax(AsyncParticlesConfig.MAX_PARTICLE_LIMIT)
				.build(), originalConfig.particle.particleLimit))
			.addEntry(modifyOriginal(entryBuilder
				.startEnumSelector(Component.translatable("config.asyncparticles.particle.cleanupStrategy"),
					ParticleCleanupStrategy.class, displayConfig.particle.cleanupStrategy)
				.setEnumNameProvider(value -> ((TranslatableEnum) value).getComponent())
				.setDefaultValue(defaultConfig.particle.cleanupStrategy)
				.setTooltip(Component.translatable("config.asyncparticles.particle.cleanupStrategy.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.particle.cleanupStrategy = newValue)
				.build(), originalConfig.particle.cleanupStrategy))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.particle.parallelQueueRemoval"),
					displayConfig.particle.parallelQueueRemoval)
				.setDefaultValue(defaultConfig.particle.parallelQueueRemoval)
				.setTooltip(Component.translatable("config.asyncparticles.particle.parallelQueueRemoval.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.particle.parallelQueueRemoval = newValue)
				.build(), originalConfig.particle.parallelQueueRemoval))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.particle.parallelQueueEviction"),
					displayConfig.particle.parallelQueueEviction)
				.setDefaultValue(defaultConfig.particle.parallelQueueEviction)
				.setTooltip(Component.translatable("config.asyncparticles.particle.parallelQueueEviction.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.particle.parallelQueueEviction = newValue)
				.build(), originalConfig.particle.parallelQueueEviction))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.particle.particleLightCache"),
					displayConfig.particle.particleLightCache)
				.setDefaultValue(defaultConfig.particle.particleLightCache)
				.setTooltip(Component.translatable("config.asyncparticles.particle.particleLightCache.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.particle.particleLightCache = newValue)
				.build(), originalConfig.particle.particleLightCache))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.particle.cullUnderwaterParticleType"),
					displayConfig.particle.cullUnderwaterParticleType)
				.setDefaultValue(defaultConfig.particle.cullUnderwaterParticleType)
				.setTooltipSupplier(() -> {
					if (SABLE_LOADED) {
						return limitedTooltip(
							Component.translatable("config.asyncparticles.particle.cullUnderwaterParticleType.tooltip"),
							"Sable");
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.particle.cullUnderwaterParticleType.tooltip")
						});
					}
				})
				.setRequirement(() -> !SABLE_LOADED)
				.setSaveConsumer(newValue -> displayConfig.particle.cullUnderwaterParticleType = newValue)
				.build(), originalConfig.particle.cullUnderwaterParticleType));
		// endregion
	}

	private static void buildTickCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigEntryBuilder revertButtonEntryBuilder, ConfigBundle bundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();
		// region Tick Category
		builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.tick"))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.tick.animationTickMode"),
					displayConfig.tick.animationTickMode)
				.setDefaultValue(defaultConfig.tick.animationTickMode)
				.setTooltip(Component.translatable("config.asyncparticles.tick.animationTickMode.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.animationTickMode = newValue)
				.setTooltipSupplier(() -> {
					if (REIGNOFNETHER_LOADED || IMMERSIVE_PORTALS_LOADED || PARTICLE_STORM_LOADED || PolytoneEarlyCompat.DISABLED) {
						return incompatibilityTooltip(
							Component.translatable("config.asyncparticles.tick.animationTickMode.tooltip"),
							REIGNOFNETHER_LOADED ? "Reign of Nether" : null,
							IMMERSIVE_PORTALS_LOADED ? "Immersive Portals" : null,
							PARTICLE_STORM_LOADED ? "Particle Storm" : null,
							PolytoneEarlyCompat.DISABLED ? "Polytone" : null);
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.tick.animationTickMode.tooltip")
						});
					}
				})
				.setRequirement(() -> !REIGNOFNETHER_LOADED && !IMMERSIVE_PORTALS_LOADED && !PARTICLE_STORM_LOADED && !PolytoneEarlyCompat.DISABLED)
				.build(), originalConfig.tick.animationTickMode))
			.addEntry(modifyOriginal(entryBuilder
				.startSelector(Component.translatable("config.asyncparticles.tick.particleAsyncMode"),
					POLYTONE_LOADED || PHYSICSMOD_LOADED ? new ParticleAsyncMode[]{ParticleAsyncMode.SEQUENTIAL, ParticleAsyncMode.DISABLE}
						: new ParticleAsyncMode[]{ParticleAsyncMode.SEQUENTIAL, ParticleAsyncMode.SPLIT, ParticleAsyncMode.DISABLE},
					displayConfig.tick.particleAsyncMode)
				.setNameProvider(ParticleAsyncMode::getComponent)
				.setDefaultValue(defaultConfig.tick.particleAsyncMode)
				.setTooltip(Component.translatable("config.asyncparticles.tick.particleAsyncMode.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.particleAsyncMode = newValue)
				.build(), originalConfig.tick.particleAsyncMode))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.tick.gpuOnlyAsyncParticleTick"),
					displayConfig.tick.gpuOnlyAsyncParticleTick)
				.setDefaultValue(defaultConfig.tick.gpuOnlyAsyncParticleTick)
				.setTooltip(Component.translatable("config.asyncparticles.tick.gpuOnlyAsyncParticleTick.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.gpuOnlyAsyncParticleTick = newValue)
				.build(), originalConfig.tick.gpuOnlyAsyncParticleTick))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.tick.tickWeatherAsync"),
					displayConfig.tick.tickWeatherAsync)
				.setDefaultValue(defaultConfig.tick.tickWeatherAsync)
				.setTooltip(Component.translatable("config.asyncparticles.tick.tickWeatherAsync.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.tickWeatherAsync = newValue)
				.setTooltipSupplier(() -> {
					if (PHYSICSMOD_LOADED) {
						return incompatibilityTooltip(
							Component.translatable("config.asyncparticles.tick.animationTickMode.tooltip"),
							"Physics Mod");
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.tick.animationTickMode.tooltip")
						});
					}
				})
				.setRequirement(() -> !PHYSICSMOD_LOADED)
				.build(), originalConfig.tick.tickWeatherAsync))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.tick.deferredTextureTick"),
					displayConfig.tick.deferredTextureTick)
				.setDefaultValue(defaultConfig.tick.deferredTextureTick)
				.setTooltipSupplier(() -> {
					if (AXIOM_LOADED) {
						return incompatibilityTooltip(
							Component.translatable("config.asyncparticles.tick.deferredTextureTick.tooltip"),
							"Axiom");
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.tick.deferredTextureTick.tooltip")
						});
					}
				})
				.setSaveConsumer(newValue -> displayConfig.tick.deferredTextureTick = newValue)
				.setRequirement(() -> !ModListHelper.AXIOM_LOADED)
				.build(), originalConfig.tick.deferredTextureTick))
			.addEntry(modifyOriginal(entryBuilder
				.startIntField(Component.translatable("config.asyncparticles.tick.failPerSecLimit"),
					displayConfig.tick.failPerSecLimit)
				.setDefaultValue(defaultConfig.tick.failPerSecLimit)
				.setTooltip(Component.translatable("config.asyncparticles.tick.failPerSecLimit.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.failPerSecLimit = newValue)
				.setMin(0)
				.setMax(256)
				.build(), originalConfig.tick.failPerSecLimit))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.tick.suppressCME"),
					displayConfig.tick.suppressCME)
				.setDefaultValue(defaultConfig.tick.suppressCME)
				.setTooltip(Component.translatable("config.asyncparticles.tick.suppressCME.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.tick.suppressCME = newValue)
				.build(), originalConfig.tick.suppressCME))
			.addEntry(modifyOriginal(revertButtonEntryBuilder
				.startStrList(Component.translatable("config.asyncparticles.tick.syncAnimationClasses"),
					new ArrayList<>(displayConfig.tick.syncAnimationClasses))
				.setDefaultValue(new ArrayList<>(originalConfig.tick.syncAnimationClasses))
				.setTooltip(Component.translatable("config.asyncparticles.tick.syncAnimationClasses.tooltip"),
					Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
				.setSaveConsumer(newValue -> {
					LinkedHashSet<String> set = new LinkedHashSet<>(newValue);
					set.addAll(defaultConfig.tick.syncAnimationClasses);
					displayConfig.tick.syncAnimationClasses = set;
				})
				.build(), originalConfig.tick.syncAnimationClasses))
			.addEntry(modifyOriginal(revertButtonEntryBuilder
				.startStrList(Component.translatable("config.asyncparticles.tick.syncParticleClasses"),
					new ArrayList<>(displayConfig.tick.syncParticleClasses))
				.setDefaultValue(new ArrayList<>(originalConfig.tick.syncParticleClasses))
				.setTooltip(Component.translatable("config.asyncparticles.tick.syncParticleClasses.tooltip"),
					Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
				.setSaveConsumer(newValue -> {
					LinkedHashSet<String> set = new LinkedHashSet<>(newValue);
					set.addAll(defaultConfig.tick.syncParticleClasses);
					displayConfig.tick.syncParticleClasses = set;
				})
				.build(), originalConfig.tick.syncParticleClasses));
		// endregion
	}

	private static void buildRenderingCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigBundle bundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();
		// region Rendering Category
		builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.rendering"))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.rendering.gpuAcceleration"),
					displayConfig.rendering.gpuAcceleration)
				.setDefaultValue(defaultConfig.rendering.gpuAcceleration)
				.setTooltipSupplier(() -> {
					if (Backends.supportsGpuAcceleration()) {
						MutableComponent component = Component.translatable("config.asyncparticles.rendering.gpuAcceleration.tooltip");
						if (Diagnostic.isTemporaryDisableGpuParticles()) {
							return Optional.of(new MutableComponent[]{component.withStyle(ChatFormatting.STRIKETHROUGH),
								Component.literal(Diagnostic.getReasonsForDisablingGpuParticles()).withStyle(ChatFormatting.YELLOW)});
						}
						return Optional.of(new MutableComponent[]{component});
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.rendering.gpuAcceleration.tooltip")
								.withStyle(ChatFormatting.STRIKETHROUGH),
							Component.translatable("config.asyncparticles.incompatibility.backend", "Unknown")
								.withStyle(ChatFormatting.YELLOW)
						});
					}
				}).setSaveConsumer(newValue -> displayConfig.rendering.gpuAcceleration = newValue)
				.setRequirement(Backends::supportsGpuAcceleration)
				.build(), originalConfig.rendering.gpuAcceleration))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.rendering.appendNewParticlesToRenderer"),
					displayConfig.rendering.appendNewParticlesToRenderer)
				.setDefaultValue(defaultConfig.rendering.appendNewParticlesToRenderer)
				.setTooltip(Component.translatable("config.asyncparticles.rendering.appendNewParticlesToRenderer.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.rendering.appendNewParticlesToRenderer = newValue)
				.build(), originalConfig.rendering.appendNewParticlesToRenderer))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.rendering.shrinkGpuParticleBuffers"),
					displayConfig.rendering.shrinkGpuParticleBuffers)
				.setDefaultValue(defaultConfig.rendering.shrinkGpuParticleBuffers)
				.setTooltip(Component.translatable("config.asyncparticles.rendering.shrinkGpuParticleBuffers.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.rendering.shrinkGpuParticleBuffers = newValue)
				.build(), originalConfig.rendering.shrinkGpuParticleBuffers))
			.addEntry(modifyOriginal(entryBuilder
				.startSelector(Component.translatable("config.asyncparticles.rendering.particleCulling"),
					ParticleCullingMode.values(), displayConfig.rendering.particleCulling)
				.setNameProvider(ParticleCullingMode::getComponent)
				.setDefaultValue(defaultConfig.rendering.particleCulling)
				.setTooltip(Component.translatable("config.asyncparticles.rendering.particleCulling.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.rendering.particleCulling = newValue)
				.build(), originalConfig.rendering.particleCulling))
			.addEntry(modifyOriginal(entryBuilder
				.startEnumSelector(Component.translatable("config.asyncparticles.rendering.computeExecutionStage"),
					ComputeExecutionStage.class, displayConfig.rendering.computeExecutionStage)
				.setEnumNameProvider(value -> ((TranslatableEnum) value).getComponent())
				.setDefaultValue(defaultConfig.rendering.computeExecutionStage)
				.setTooltipSupplier(() -> {
					if (ImmPtlEarlyCompat.AVAILABLE) {
						return limitedTooltip(
							Component.translatable("config.asyncparticles.rendering.computeExecutionStage.tooltip"),
							"Immersive Portals");
					} else if (Backends.backend != Backend.OPENGL_ON_ES) {
						return Optional.of(new MutableComponent[]{Component.translatable("config.asyncparticles.rendering.computeExecutionStage.tooltip")});
					} else {
						return Optional.of(new MutableComponent[]{
							Component.translatable("config.asyncparticles.rendering.computeExecutionStage.tooltip")
								.withStyle(ChatFormatting.STRIKETHROUGH),
							Component.translatable("config.asyncparticles.incompatibility.backend", "OpenGL on ES")
								.withStyle(ChatFormatting.YELLOW)});
					}
				})
				.setSaveConsumer(newValue -> displayConfig.rendering.computeExecutionStage = newValue)
				.setRequirement(() -> !ImmPtlEarlyCompat.AVAILABLE && Backends.backend != Backend.OPENGL_ON_ES)
				.build(), originalConfig.rendering.computeExecutionStage))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.rendering.tickRendererOnMainThread"),
					displayConfig.rendering.tickRendererOnMainThread)
				.setDefaultValue(defaultConfig.rendering.tickRendererOnMainThread)
				.setTooltip(Component.translatable("config.asyncparticles.rendering.tickRendererOnMainThread.tooltip"))
				.setSaveConsumer(newValue -> displayConfig.rendering.tickRendererOnMainThread = newValue)
				.build(), originalConfig.rendering.tickRendererOnMainThread))
			.addEntry(modifyOriginal(entryBuilder
				.startBooleanToggle(Component.translatable("config.asyncparticles.rendering.cullWeathers"),
					displayConfig.rendering.cullWeathers)
				.setDefaultValue(defaultConfig.rendering.cullWeathers)
				.setTooltipSupplier(() -> {
					if (CONFLUENCE_LOADED) {
						return incompatibilityTooltip(
							Component.translatable("config.asyncparticles.rendering.cullWeathers.tooltip"),
							"Confluence: Otherworld");
					} else if (MORE_CULLING_LOADED) {
						return limitedTooltip(
							Component.translatable("config.asyncparticles.rendering.cullWeathers.tooltip"),
							"More Culling");
					} else {
						return Optional.of(new MutableComponent[]{Component.translatable("config.asyncparticles.rendering.cullWeathers.tooltip")});
					}
				})
				.setSaveConsumer(newValue -> displayConfig.rendering.cullWeathers = newValue)
				.setRequirement(() -> !MORE_CULLING_LOADED && !CONFLUENCE_LOADED)
				.build(), originalConfig.rendering.cullWeathers));
		// endregion
	}

	private static void buildIntegrationCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigEntryBuilder revertButtonEntryBuilder, ConfigBundle bundle, MixinConfigBundle mixinBundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();

		AsyncParticlesMixinConfig.MixinConfigObj originalMixinConfig = mixinBundle.originalConfig();
		AsyncParticlesMixinConfig.MixinConfigObj defaultMixinConfig = mixinBundle.defaultConfig();
		AsyncParticlesMixinConfig.MixinConfigObj displayMixinConfig = mixinBundle.displayConfig();
		// region Compat Category
		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> vsEntries = new ArrayList<>();
		vsEntries.add(modifyOriginal(entryBuilder
			.startSelector(Component.translatable("config.asyncparticles.mod-compat.valkyrienskies.rainEffect"),
				RainEffect.values(), displayConfig.valkyrienSkies.rainEffect)
			.setNameProvider(RainEffect::getComponent)
			.setDefaultValue(defaultConfig.valkyrienSkies.rainEffect)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.valkyrienskies.rainEffect.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.valkyrienSkies.rainEffect = newValue)
			.setRequirement(() -> ModListHelper.VS_LOADED)
			.build(), originalConfig.valkyrienSkies.rainEffect));
		vsEntries.add(modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.valkyrienskies.fixParticleLights"),
				displayConfig.valkyrienSkies.fixParticleLights)
			.setDefaultValue(defaultConfig.valkyrienSkies.fixParticleLights)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.valkyrienskies.fixParticleLights.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.valkyrienSkies.fixParticleLights = newValue)
			.setRequirement(() -> ModListHelper.VS_LOADED)
			.build(), originalConfig.valkyrienSkies.fixParticleLights));

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> createEntries = new ArrayList<>();
		createEntries.add(modifyOriginal(entryBuilder
			.startEnumSelector(Component.translatable("config.asyncparticles.mod-compat.create.rainEffect"),
				RainEffect.class, displayConfig.create.rainEffect)
			.setEnumNameProvider(value -> ((TranslatableEnum) value).getComponent())
			.setDefaultValue(defaultConfig.create.rainEffect)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.create.rainEffect.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.create.rainEffect = newValue)
			.setRequirement(() -> ModListHelper.CREATE_LOADED)
			.build(), originalConfig.create.rainEffect));
		createEntries.add(modifyOriginal(entryBuilder
			.startIntField(Component.translatable("config.asyncparticles.mod-compat.create.tickRainBlockingRange"),
				displayConfig.create.tickRainBlockingRange)
			.setDefaultValue(defaultConfig.create.tickRainBlockingRange)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.create.tickRainBlockingRange.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.create.tickRainBlockingRange = newValue)
			.setRequirement(() -> ModListHelper.CREATE_LOADED)
			.build(), originalConfig.create.tickRainBlockingRange));
		List<String> contraptionNoParticleCollision = List.copyOf(originalMixinConfig.getContraptionNoParticleCollision());
		createEntries.add(modifyOriginal(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.create.contraptionsNoParticleCollision"), contraptionNoParticleCollision)
			.setDefaultValue(contraptionNoParticleCollision)
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(defaultMixinConfig.getContraptionNoParticleCollision());
				displayMixinConfig.setContraptionNoParticleCollision(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.mixin.create.contraptionsNoParticleCollision.tooltip"),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.setRequirement(() -> ModListHelper.CREATE_LOADED)
			.build()), originalMixinConfig.getContraptionNoParticleCollision()));

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> sableEntries = new ArrayList<>();
		sableEntries.add(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.sable.fixParticleLights"),
				displayConfig.sable.fixParticleLights)
			.setDefaultValue(defaultConfig.sable.fixParticleLights)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.sable.fixParticleLights.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.sable.fixParticleLights = newValue)
			.setRequirement(() -> SABLE_LOADED)
			.build());
		sableEntries.add(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.sable.simplifyParticleSkyLight"),
				displayConfig.sable.simplifyParticleSkyLight)
			.setDefaultValue(defaultConfig.sable.simplifyParticleSkyLight)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.sable.simplifyParticleSkyLight.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.sable.simplifyParticleSkyLight = newValue)
			.setRequirement(() -> SABLE_LOADED)
			.build());

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> immersivePortalsEntries = new ArrayList<>();
		immersivePortalsEntries.add(modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.immersivePortals.mixin"),
				displayMixinConfig.isImmersivePortalsMixinEnabled())
			.setDefaultValue(defaultMixinConfig.isImmersivePortalsMixinEnabled())
			.setTooltip(Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.mod-compat.immersivePortals.mixin.tooltip"))
			.setSaveConsumer(displayMixinConfig::setImmersivePortalsMixinEnabled)
			.setRequirement(() -> IMMERSIVE_PORTALS_LOADED)
			.requireRestart()
			.build(), originalMixinConfig.isImmersivePortalsMixinEnabled()));

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> polytoneEntries = new ArrayList<>();
		MixinMode mode = displayMixinConfig.getPolytoneMixinMode();
		MixinMode supported = PolytoneEarlyCompat.getSupportedMode();
		AbstractConfigListEntry<MixinMode> polytoneMixin = modifyOriginal(entryBuilder
			.startSelector(Component.translatable("config.asyncparticles.mod-compat.polytone.mixin"),
				supported == MixinMode.FULL || mode == MixinMode.FULL ? MixinMode.values()
					: new MixinMode[]{MixinMode.DEFAULT, MixinMode.OFF, MixinMode.SAFE}, mode)
			.setNameProvider(value -> Component.translatable("config.asyncparticles.enum.MixinMode." + value.name()))
			.setDefaultValue(defaultMixinConfig.getPolytoneMixinMode())
			.setTooltip(compatMixinTooltip("polytone", "Polytone", supported != MixinMode.OFF,
				PolytoneEarlyCompat.MIN_VERSION, PolytoneEarlyCompat.MAX_TESTED_VERSION))
			.setSaveConsumer(displayMixinConfig::setPolytoneMixinMode)
			.setRequirement(() -> supported != MixinMode.OFF)
			.requireRestart()
			.build(), originalMixinConfig.getPolytoneMixinMode());
		AbstractConfigListEntry<Boolean> polytoneAsyncTick = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.polytone.asyncTick"),
				displayConfig.polytone.asyncTick)
			.setDefaultValue(defaultConfig.polytone.asyncTick)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.polytone.asyncTick.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.polytone.asyncTick = newValue)
			.setRequirement(() -> supported == MixinMode.FULL && polytoneMixin.getValue() == MixinMode.FULL)
			.build(), originalConfig.polytone.asyncTick);
		AbstractConfigListEntry<Boolean> polytoneGpuRendering = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.polytone.gpuRendering"),
				displayConfig.polytone.gpuRendering)
			.setDefaultValue(defaultConfig.polytone.gpuRendering)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.polytone.gpuRendering.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.polytone.gpuRendering = newValue)
			.setRequirement(() -> supported == MixinMode.FULL && polytoneMixin.getValue() == MixinMode.FULL && polytoneAsyncTick.getValue()
				&& Backends.supportsGpuAcceleration())
			.build(), originalConfig.polytone.gpuRendering);
		AbstractConfigListEntry<Boolean> polytoneGpuOnlyAsyncTick = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.polytone.gpuOnlyAsyncTick"),
				displayConfig.polytone.gpuOnlyAsyncTick)
			.setDefaultValue(defaultConfig.polytone.gpuOnlyAsyncTick)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.polytone.gpuOnlyAsyncTick.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.polytone.gpuOnlyAsyncTick = newValue)
			.setRequirement(() -> supported == MixinMode.FULL && polytoneMixin.getValue() == MixinMode.FULL
				&& polytoneAsyncTick.getValue() && polytoneGpuRendering.getValue() && Backends.supportsGpuAcceleration())
			.build(), originalConfig.polytone.gpuOnlyAsyncTick);
		polytoneEntries.add(polytoneMixin);
		polytoneEntries.add(polytoneAsyncTick);
		polytoneEntries.add(polytoneGpuRendering);
		polytoneEntries.add(polytoneGpuOnlyAsyncTick);

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> particleStormEntries = new ArrayList<>();
		AbstractConfigListEntry<Boolean> particleStormMixin = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.particlestorm.mixin"),
				displayMixinConfig.isParticleStormMixinEnabled())
			.setDefaultValue(defaultMixinConfig.isParticleStormMixinEnabled())
			.setTooltip(compatMixinTooltip("particlestorm", "ParticleStorm", ParticleStormEarlyCompat.SUPPORTED,
				ParticleStormEarlyCompat.MIN_VERSION, ParticleStormEarlyCompat.MAX_TESTED_VERSION))
			.setSaveConsumer(displayMixinConfig::setParticleStormMixinEnabled)
			.requireRestart()
			.build(), originalMixinConfig.isParticleStormMixinEnabled());
		particleStormMixin.setRequirement(() -> ParticleStormEarlyCompat.SUPPORTED || particleStormMixin.getValue());
		AbstractConfigListEntry<Boolean> particleStormGpuRendering = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.particlestorm.gpuRendering"),
				displayConfig.particleStorm.gpuRendering)
			.setDefaultValue(defaultConfig.particleStorm.gpuRendering)
			.setTooltipSupplier(() -> {
				MutableComponent component = Component.translatable("config.asyncparticles.mod-compat.particlestorm.gpuRendering.tooltip");
				if (ParticleStormEarlyCompat.AVAILABLE && ParticleStormDiagnostic.isTemporaryDisableGpuParticles()) {
					return Optional.of(new MutableComponent[]{component.withStyle(ChatFormatting.STRIKETHROUGH),
						Component.literal(ParticleStormDiagnostic.getReasonOfDisableGpuParticles()).withStyle(ChatFormatting.YELLOW)});
				}
				return Optional.of(new MutableComponent[]{component});
			})
			.setSaveConsumer(newValue -> displayConfig.particleStorm.gpuRendering = newValue)
			.setRequirement(() -> ParticleStormEarlyCompat.SUPPORTED && particleStormMixin.getValue() && Backends.supportsGpuAcceleration())
			.build(), originalConfig.particleStorm.gpuRendering);
		particleStormEntries.add(particleStormMixin);
		particleStormEntries.add(particleStormGpuRendering);

		@SuppressWarnings("rawtypes")
		List<AbstractConfigListEntry> opalLightEntries = new ArrayList<>();
		AbstractConfigListEntry<Boolean> opalLightMixin = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.opallight.mixin"),
				displayMixinConfig.isOpalLightMixinEnabled())
			.setDefaultValue(defaultMixinConfig.isOpalLightMixinEnabled())
			.setTooltip(compatMixinTooltip("opallight", "OpalLight", OpalLightEarlyCompat.SUPPORTED,
				OpalLightEarlyCompat.MIN_VERSION, OpalLightEarlyCompat.MAX_TESTED_VERSION))
			.setSaveConsumer(displayMixinConfig::setOpalLightMixinEnabled)
			.requireRestart()
			.build(), originalMixinConfig.isOpalLightMixinEnabled());
		opalLightMixin.setRequirement(() -> OpalLightEarlyCompat.SUPPORTED || opalLightMixin.getValue());
		AbstractConfigListEntry<Boolean> opalLightGpuRenderingCompatibility = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.opallight.gpuRenderingCompatibility"),
				displayConfig.opalLight.gpuRenderingCompatibility)
			.setDefaultValue(defaultConfig.opalLight.gpuRenderingCompatibility)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.opallight.gpuRenderingCompatibility.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.opalLight.gpuRenderingCompatibility = newValue)
			.setRequirement(() -> OpalLightEarlyCompat.SUPPORTED && opalLightMixin.getValue() && Backends.supportsGpuAcceleration())
			.build(), originalConfig.opalLight.gpuRenderingCompatibility);
		AbstractConfigListEntry<Boolean> opalLightDestructionColorPrediction = modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mod-compat.opallight.destructionColorPrediction"),
				displayConfig.opalLight.destructionColorPrediction)
			.setDefaultValue(defaultConfig.opalLight.destructionColorPrediction)
			.setTooltip(Component.translatable("config.asyncparticles.mod-compat.opallight.destructionColorPrediction.tooltip"))
			.setSaveConsumer(newValue -> displayConfig.opalLight.destructionColorPrediction = newValue)
			.setRequirement(() -> OpalLightEarlyCompat.SUPPORTED && opalLightMixin.getValue() && opalLightGpuRenderingCompatibility.getValue()
				&& Backends.supportsGpuAcceleration())
			.build(), originalConfig.opalLight.destructionColorPrediction);
		opalLightEntries.add(opalLightMixin);
		opalLightEntries.add(opalLightGpuRenderingCompatibility);
		opalLightEntries.add(opalLightDestructionColorPrediction);

		builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.mod-compat"))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				// .startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.valkyrienskies"),
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.valkyrienskies"),
					vsEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				// .startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.create"),
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.create"),
					createEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				// .startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.valkyrienskies"),
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.sable"),
					sableEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.immersivePortals"),
					immersivePortalsEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.polytone"),
					polytoneEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.particlestorm"),
					particleStormEntries)
				.build()))
			.addEntry(new SubCategoryListEntryFix(entryBuilder
				.startSubCategory(Component.translatable("config.asyncparticles.category.mod-compat.opallight"),
					opalLightEntries)
				.build()));
		// endregion
	}

	private static void buildMobileCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigBundle bundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();

		if (Backends.backend == Backend.OPENGL_ON_ES) {
			builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.mobile"))
				.addEntry(modifyOriginal(entryBuilder
					.startBooleanToggle(Component.translatable("config.asyncparticles.mobile.multiDrawWorkaround"), displayConfig.mobile.multiDrawWorkaround)
					.setTooltip(Component.translatable("config.asyncparticles.mobile.multiDrawWorkaround.tooltip"))
					.setDefaultValue(defaultConfig.mobile.multiDrawWorkaround)
					.setSaveConsumer(newValue -> displayConfig.mobile.multiDrawWorkaround = newValue)
					.build(), originalConfig.mobile.multiDrawWorkaround));
		}
	}

	private static void buildMixinCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder, ConfigEntryBuilder revertButtonEntryBuilder, ConfigBundle bundle, MixinConfigBundle mixinBundle) {
		AsyncParticlesConfig.ConfigObj displayConfig = bundle.displayConfig();
		AsyncParticlesConfig.ConfigObj defaultConfig = bundle.defaultConfig();
		AsyncParticlesConfig.ConfigObj originalConfig = bundle.originalConfig();
		AsyncParticlesMixinConfig.MixinConfigObj displayMixinConfig = mixinBundle.displayConfig();
		AsyncParticlesMixinConfig.MixinConfigObj defaultMixinConfig = mixinBundle.defaultConfig();
		AsyncParticlesMixinConfig.MixinConfigObj originalMixinConfig = mixinBundle.originalConfig();

		ConfigCategory mixinCategory = builder.getOrCreateCategory(Component.translatable("config.asyncparticles.category.mixin"));

		mixinCategory.addEntry(modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mixin.safeEntityAccess"),
				displayMixinConfig.isSafeEntityAccess())
			.setDefaultValue(defaultMixinConfig.isSafeEntityAccess())
			.setSaveConsumer(displayMixinConfig::setSafeEntityAccess)
			.setTooltipSupplier(() -> {
				if (AsyncParticlesMixinConfig.REQUIRE_SAFE_ENTITY_ACCESS) {
					return limitedTooltip(
						Component.translatable("config.asyncparticles.mixin.safeEntityAccess.tooltip"),
						IRONS_SPELLBOOKS_LOADED && IRONS_SPELLBOOKS_LESS_THAN_3_13_0 ? "Irons Spellbooks" : null,
						ANCIENT_REMNANTS_LOADED ? "Ancient Remnants" : null,
						MAKE_BUBBLES_POP_LOADED ? "Make Bubbles Pop" : null,
						COSYCRITTERS_LOADED ? "CosyCritters" : null,
						IMMERSIVE_PORTALS_LOADED ? "Immersive Portals" : null,
						POLYTONE_LOADED ? "Polytone" : null,
						SPAWN_LOADED ? "Spawn" : null,
						FALLING_LEAVES_LOADED ? "Falling Leaves" : null,
						SUBTLE_EFFECTS_LOADED ? "Subtle Effects" : null
					);
				} else {
					return Optional.of(new Component[]{
						Component.translatable("text.cloth-config.restart_required")
							.withStyle(ChatFormatting.DARK_RED),
						Component.translatable("config.asyncparticles.mixin.safeEntityAccess.tooltip")
					});
				}
			})
			.requireRestart()
			.setRequirement(() -> !AsyncParticlesMixinConfig.REQUIRE_SAFE_ENTITY_ACCESS)
			.build(), originalMixinConfig.isSafeEntityAccess()));
		mixinCategory.addEntry(modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mixin.safeBlockEntityMap"),
				displayMixinConfig.isSafeBlockEntityMap())
			.setDefaultValue(defaultMixinConfig.isSafeBlockEntityMap())
			.setSaveConsumer(displayMixinConfig::setSafeBlockEntityMap)
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.mixin.safeBlockEntityMap.tooltip"))
			.requireRestart()
			.build(), originalMixinConfig.isSafeBlockEntityMap()));
		mixinCategory.addEntry(modifyOriginal(entryBuilder
			.startBooleanToggle(Component.translatable("config.asyncparticles.mixin.safeLegacyRandom"), displayMixinConfig.isSafeLegacyRandom())
			.setDefaultValue(defaultMixinConfig.isSafeLegacyRandom())
			.setSaveConsumer(displayMixinConfig::setSafeLegacyRandom)
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required").withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.mixin.safeLegacyRandom.tooltip"))
			.requireRestart()
			.build(), originalMixinConfig.isSafeLegacyRandom()));
		mixinCategory.addEntry(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.particle.noCulling"),
				List.copyOf(displayMixinConfig.getNoCulling()))
			.setDefaultValue(List.copyOf(originalMixinConfig.getNoCulling()))
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(displayMixinConfig.getNoCulling());
				displayMixinConfig.setNoCulling(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.build()));
		mixinCategory.addEntry(modifyOriginal(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.particle.noLightCache"),
				List.copyOf(displayMixinConfig.getNoLightCache()))
			.setDefaultValue(List.copyOf(originalMixinConfig.getNoLightCache()))
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(defaultMixinConfig.getNoLightCache());
				displayMixinConfig.setNoLightCache(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.build()), originalMixinConfig.getNoLightCache()));
		mixinCategory.addEntry(modifyOriginal(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.particle.lockProvider"), List.copyOf(displayMixinConfig.getLockProvider()))
			.setDefaultValue(List.copyOf(originalMixinConfig.getLockProvider()))
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(defaultMixinConfig.getLockProvider());
				displayMixinConfig.setLockProvider(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.build()), originalMixinConfig.getLockProvider()));
		mixinCategory.addEntry(modifyOriginal(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.particle.lockRequired"), List.copyOf(displayMixinConfig.getLockRequired()))
			.setDefaultValue(List.copyOf(originalMixinConfig.getLockRequired()))
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(defaultMixinConfig.getLockRequired());
				displayMixinConfig.setLockRequired(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.build()), originalMixinConfig.getLockRequired()));
		mixinCategory.addEntry(modifyOriginal(new StringListListEntryFixRestart(revertButtonEntryBuilder
			.startStrList(Component.translatable("config.asyncparticles.mixin.replaceRandom"), List.copyOf(displayMixinConfig.getReplaceRandom()))
			.setDefaultValue(List.copyOf(originalMixinConfig.getReplaceRandom()))
			.setSaveConsumer(l -> {
				LinkedHashSet<String> s = new LinkedHashSet<>(l);
				s.addAll(defaultMixinConfig.getReplaceRandom());
				displayMixinConfig.setReplaceRandom(Collections.unmodifiableSet(s));
			})
			.setTooltip(
				Component.translatable("text.cloth-config.restart_required")
					.withStyle(ChatFormatting.DARK_RED),
				Component.translatable("config.asyncparticles.mixin.replaceRandom.tooltip"),
				Component.translatable("config.asyncparticles.tooltip.list-how-to-reset"))
			.requireRestart()
			.build()), originalMixinConfig.getReplaceRandom()));
	}

	private static void buildDevCategory(ConfigBuilder builder, ConfigEntryBuilder entryBuilder) {
		// region Dev
		ConfigCategory category = builder.getOrCreateCategory(Component.literal("Dev"));
		if (Minecraft.getInstance().level != null) {
			category.addEntry(new ButtonListEntry(Component.literal("Test All Diagnostics"),
				Component.literal("Trigger"),
				DevRuntimeDebug::debugAllDiagnostics));
		}
		category.addEntry(new ButtonListEntry(Component.literal("Reset Diagnostics"), Component.literal("Reset"), () ->
			ThreadUtil.enqueueClientTask(() -> {
				AsyncTickBehavior.getInstance().reload();
				Diagnostic.reset();
			})))
			.addEntry(entryBuilder
				.startBooleanToggle(Component.literal("Debug Sync Particle Classes"), DevRuntimeDebug.syncAllParticles)
				.setTooltip(Component.literal("Never change it unless requested by the developer."))
				.setDefaultValue(false)
				.setSaveConsumer(newValue -> DevRuntimeDebug.syncAllParticles = newValue)
				.build())
			.addEntry(entryBuilder
				.startEnumSelector(Component.literal("GL TransformFeedback Command"),
					DevRuntimeDebug.TransformFeedbackGlCommand.class, DevRuntimeDebug.transformFeedbackGlCommand)
				.setTooltip(Component.literal("Never change it unless requested by the developer."))
				.setDefaultValue(DevRuntimeDebug.TransformFeedbackGlCommand.AUTO)
				.setSaveConsumer(newValue -> DevRuntimeDebug.transformFeedbackGlCommand = newValue)
				.build())
			.addEntry(entryBuilder
				.startEnumSelector(Component.literal("GL Direct State Access"),
					DevRuntimeDebug.TriState.class, DevRuntimeDebug.directStateAccess)
				.setTooltip(Component.literal("Never change it unless requested by the developer."))
				.setDefaultValue(DevRuntimeDebug.TriState.DEFAULT)
				.setSaveConsumer(newValue -> DevRuntimeDebug.directStateAccess = newValue)
				.build())
			.addEntry(entryBuilder.startTextDescription(Component.literal(Backends.debugInfo())
					.withStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, Backends.debugInfo()))))
				.setTooltip(Component.literal("Click the text to copy to clipboard."))
				.build());
	}

	@SuppressWarnings({"UnstableApiUsage", "unchecked"})
	static @NotNull <T, C extends AbstractListListEntry.AbstractListCell<T, C, SELF>, SELF extends AbstractListListEntry<T, C, SELF>> AbstractListListEntry<T, C, SELF>
	modifyOriginal(@NotNull AbstractListListEntry<T, C, SELF> entry, Collection<T> list) {
		((AbstractListListEntryAddon<T>) entry).asyncparticles$setOriginal(new ArrayList<>(list));
		return entry;
	}

	@SuppressWarnings({"unchecked"})
	static <T> AbstractConfigListEntry<T> modifyOriginal(@NotNull AbstractConfigListEntry<T> entry, T original) {
		((AbstractConfigEntryAddon<T>) entry).asyncparticles$setOriginal(original);
		return entry;
	}

	private static Component[] compatMixinTooltip(String modId, String modName, boolean supported,
	                                              String minVersion, String maxTestedVersion) {
		MutableComponent description = Component.translatable("config.asyncparticles.mod-compat." + modId + ".mixin.tooltip");
		Component versions = Component.translatable("config.asyncparticles.mod-compat.targetVersions", minVersion, maxTestedVersion)
			.withStyle(ChatFormatting.YELLOW);
		if (supported) {
			return new Component[]{Component.translatable("text.cloth-config.restart_required").withStyle(ChatFormatting.DARK_RED), description, versions};
		}
		MutableComponent reason = isModLoaded(modId)
			? Component.translatable("config.asyncparticles.incompatibility", modName + " v" + versionToString(modId))
			: Component.translatable("config.asyncparticles.modNotInstalled", modName);
		return new Component[]{description.withStyle(ChatFormatting.STRIKETHROUGH), reason.withStyle(ChatFormatting.YELLOW), versions};
	}

	private static Component formatModNames(Object... modNames) {
		return ComponentUtils.formatList(Arrays.stream(modNames).filter(Objects::nonNull).toList(),
			ComponentUtils.DEFAULT_NO_STYLE_SEPARATOR,
			name -> name instanceof Component component ? component : Component.literal(String.valueOf(name)));
	}

	@SuppressWarnings("SameParameterValue")
	private static Optional<Component[]> incompatibilityTooltip(MutableComponent description, Object... modNames) {
		return Optional.of(new MutableComponent[]{
			description.withStyle(ChatFormatting.STRIKETHROUGH),
			Component.translatable("config.asyncparticles.incompatibility", formatModNames(modNames))
				.withStyle(ChatFormatting.YELLOW)
		});
	}

	private static Optional<Component[]> limitedTooltip(MutableComponent description, Object... modNames) {
		return Optional.of(new MutableComponent[]{
			description.withStyle(ChatFormatting.STRIKETHROUGH),
			Component.translatable("config.asyncparticles.limited", formatModNames(modNames))
				.withStyle(ChatFormatting.YELLOW)
		});
	}

	record ConfigBundle(
		AsyncParticlesConfig.ConfigObj displayConfig,
		AsyncParticlesConfig.ConfigObj defaultConfig,
		AsyncParticlesConfig.@Nullable ConfigObj originalConfig) {
		public static ConfigBundle create() {
			return new ConfigBundle(AsyncParticlesConfig.getCurrentConfig(), AsyncParticlesConfig.getDefaultConfig(), null);
		}

		@Override
		public AsyncParticlesConfig.ConfigObj originalConfig() {
			return originalConfig == null ? displayConfig : originalConfig;
		}
	}

	record MixinConfigBundle(
		AsyncParticlesMixinConfig.MixinConfigObj displayConfig,
		AsyncParticlesMixinConfig.MixinConfigObj defaultConfig,
		AsyncParticlesMixinConfig.@Nullable MixinConfigObj originalConfig) {
		public static MixinConfigBundle create() {
			return new MixinConfigBundle(AsyncParticlesMixinConfig.getCurrentConfig(), AsyncParticlesMixinConfig.getDefaultConfig(), null);
		}

		@Override
		public AsyncParticlesMixinConfig.MixinConfigObj originalConfig() {
			return originalConfig == null ? displayConfig : originalConfig;
		}
	}
}
