package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesConfig.ConfigObj;
import fun.qu_an.minecraft.asyncparticles.client.config.AsyncParticlesMixinConfig.MixinConfigObj;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cloth_config.AccessorAbstractConfigScreen;
import fun.qu_an.minecraft.asyncparticles.client.util.TranslatableEnum;
import it.unimi.dsi.fastutil.Pair;
import me.shedaniel.clothconfig2.api.AbstractConfigEntry;
import me.shedaniel.clothconfig2.gui.AbstractConfigScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Supplier;

public class CompatibilityTryItButton extends Button {
	// can't remap owner.getFont() unless we use Screen class
	private final Screen owner;
	private final ConfigObj modified;
	private final MixinConfigObj mixinModified;
	private CompatibilityTryIt select = CompatibilityTryIt.DEFAULT;
	private boolean lastHoveredOrFocused;

	CompatibilityTryItButton(Screen owner, ConfigObj modified, MixinConfigObj mixinModified, @Nullable CompatibilityTryIt select) {
		// can't remap width unless we use Screen class
		super(owner.width - 5 - 120, 13, 120, 20, Component.translatable("config.asyncparticles.enum.CompatibilityTryIt"), button -> {
		}, DEFAULT_NARRATION);
		this.owner = owner;
		this.modified = modified; // Reference to the modified config object
		this.mixinModified = mixinModified;
		if (select != null) {
			this.select = select;
		} else {
			this.select = getSelect();
		}
	}

	@Override
	public void onPress() {
		super.onPress();

		CompatibilityTryIt select = getSelect(); // getSelect() will trigger a captured save
		CompatibilityTryIt[] values = CompatibilityTryIt.values();
		Minecraft mc = Minecraft.getInstance();
		do {
			select = values[(select.ordinal() + (Screen.hasShiftDown() ? -1 : 1) + values.length) % values.length];
		} while (select == CompatibilityTryIt.CUSTOM);
		Screen parent = ((AccessorAbstractConfigScreen) owner).getParent();

		Pair<ConfigObj, MixinConfigObj> pair = select.getConfig(modified, mixinModified);
		Screen screen = ClothConfigMenus.screen(parent,
			new ClothConfigMenus.ConfigBundle(pair.first(),
				AsyncParticlesConfig.getDefaultConfig(),
				AsyncParticlesConfig.getCurrentConfig()),
			new ClothConfigMenus.MixinConfigBundle(
				pair.second(),
				AsyncParticlesMixinConfig.getDefaultConfig(),
				AsyncParticlesMixinConfig.getCurrentConfig()
			),
			((AbstractConfigScreen) owner).selectedCategoryIndex,
			select);

		mc.setScreen(screen);
	}

	@Override
	protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float f) {
		this.setMessage(this.getComponent());
		super.renderWidget(graphics, mouseX, mouseY, f);
		if (isHovered()) {
			List<FormattedCharSequence> lines = Minecraft.getInstance().font.split(select.getTooltipComponent(), owner.width / 2);
			owner.setTooltipForNextRenderPass(lines);
		}
	}

	private Component getComponent() {
		if (!this.isHoveredOrFocused()) {
			lastHoveredOrFocused = false;
			return Component.translatable("config.asyncparticles.enum.CompatibilityTryIt");
		} else {
			if (!lastHoveredOrFocused) {
				lastHoveredOrFocused = true;
				select = getSelect();
			}
			CompatibilityTryIt select = this.select;
			if (select == CompatibilityTryIt.CUSTOM) {
				return CompatibilityTryIt.CUSTOM.getComponent();
			} else {
				return select.getComponent();
			}
		}
	}

	private CompatibilityTryIt getSelect() {
		for (Collection<AbstractConfigEntry<?>> entries : ((AbstractConfigScreen) owner).getCategorizedEntries().values()) {
			for (AbstractConfigEntry<?> entry : entries) {
				entry.save();
			}
		}
		CompatibilityTryIt[] values = CompatibilityTryIt.values();
		for (int i = select.ordinal(); i < values.length; i++) {
			CompatibilityTryIt compatibilityTryIt = values[i];
			if (compatibilityTryIt == CompatibilityTryIt.CUSTOM) {
				continue;
			}
			Pair<ConfigObj, MixinConfigObj> pair = compatibilityTryIt.getConfig(modified, mixinModified);
			if (isMatch(pair.left(), modified) && isMatch(pair.right(), mixinModified)) {
				return compatibilityTryIt;
			}
		}
		for (int i = 0; i < select.ordinal(); i++) {
			CompatibilityTryIt compatibilityTryIt = values[i];
			if (compatibilityTryIt == CompatibilityTryIt.CUSTOM) {
				continue;
			}
			Pair<ConfigObj, MixinConfigObj> pair = compatibilityTryIt.getConfig(modified, mixinModified);
			if (isMatch(pair.left(), modified) && isMatch(pair.right(), mixinModified)) {
				return compatibilityTryIt;
			}
		}
		return CompatibilityTryIt.CUSTOM;
	}

	private static boolean isMatch(MixinConfigObj o, MixinConfigObj mixinConfigObj) {
		return o.safeEntityAccess == mixinConfigObj.safeEntityAccess
			&& o.safeBlockEntityMap == mixinConfigObj.safeBlockEntityMap
			&& o.safeLegacyRandom == mixinConfigObj.safeLegacyRandom;
	}

	private static boolean isMatch(ConfigObj o, ConfigObj configObj) {
		return isMatch(o.particle, configObj.particle)
			&& isMatch(o.tick, configObj.tick)
			&& isMatch(o.rendering, configObj.rendering)
			&& isMatch(o.valkyrienSkies, configObj.valkyrienSkies)
			&& isMatch(o.sable, configObj.sable)
			&& isMatch(o.create, configObj.create)
			&& isMatch(o.polytone, configObj.polytone)
			&& isMatch(o.particleStorm, configObj.particleStorm)
			&& isMatch(o.opalLight, configObj.opalLight)
			&& isMatch(o.mobile, configObj.mobile);
	}

	private static boolean isMatch(ConfigObj.Particle o, ConfigObj.Particle particle) {
		return
//					particleLimit == particle.particleLimit &&
			o.parallelQueueRemoval == particle.parallelQueueRemoval
				&& o.parallelQueueEviction == particle.parallelQueueEviction
				&& o.particleLightCache == particle.particleLightCache
				&& o.cullUnderwaterParticleType == particle.cullUnderwaterParticleType
				&& o.cleanupStrategy == particle.cleanupStrategy;
	}

	private static boolean isMatch(ConfigObj.Tick o, ConfigObj.Tick tick) {
		return o.animationTickMode == tick.animationTickMode
			&& o.gpuOnlyAsyncParticleTick == tick.gpuOnlyAsyncParticleTick
			&& o.tickWeatherAsync == tick.tickWeatherAsync
			&& o.deferredTextureTick == tick.deferredTextureTick
			&& o.failPerSecLimit == tick.failPerSecLimit
			&& o.suppressCME == tick.suppressCME
			&& o.particleAsyncMode == tick.particleAsyncMode
			&& o.failBehavior == tick.failBehavior
//					&& syncParticleClasses.equals(tick.syncParticleClasses)
			;
	}

	private static boolean isMatch(ConfigObj.Rendering o, ConfigObj.Rendering rendering) {
		return o.gpuAcceleration == rendering.gpuAcceleration
			&& o.appendNewParticlesToRenderer == rendering.appendNewParticlesToRenderer
			&& o.shrinkGpuParticleBuffers == rendering.shrinkGpuParticleBuffers
			&& o.computeExecutionStage == rendering.computeExecutionStage
			&& o.tickRendererOnMainThread == rendering.tickRendererOnMainThread
			&& o.cullWeathers == rendering.cullWeathers
			&& o.particleCulling == rendering.particleCulling;
	}

	private static boolean isMatch(ConfigObj.ValkyrienSkies o, ConfigObj.ValkyrienSkies valkyrienSkies) {
		return true;
	}

	private static boolean isMatch(ConfigObj.Sable o, ConfigObj.Sable sable) {
		return true;
	}

	private static boolean isMatch(ConfigObj.Create o, ConfigObj.Create create) {
		return true;
	}

	private static boolean isMatch(ConfigObj.Polytone o, ConfigObj.Polytone polytone) {
		return true;
	}

	private static boolean isMatch(ConfigObj.ParticleStorm o, ConfigObj.ParticleStorm particleStorm) {
		return true;
	}

	private static boolean isMatch(ConfigObj.OpalLight o, ConfigObj.OpalLight opalLight) {
		return true;
	}

	private static boolean isMatch(ConfigObj.Mobile o, ConfigObj.Mobile mobile) {
		return o.multiDrawWorkaround == mobile.multiDrawWorkaround;
	}

	private static void preserve(ConfigObj modified, MixinConfigObj mixinModified, ConfigObj config, MixinConfigObj mixinConfig) {
		// preserve modified collections
		config.tick.syncAnimationClasses = modified.tick.syncAnimationClasses;
		config.tick.syncParticleClasses = modified.tick.syncParticleClasses;
		config.particle.particleLimit = modified.particle.particleLimit;
		config.valkyrienSkies.fixParticleLights = modified.valkyrienSkies.fixParticleLights;
		config.valkyrienSkies.rainEffect = modified.valkyrienSkies.rainEffect;
		config.sable.fixParticleLights = modified.sable.fixParticleLights;
		config.sable.simplifyParticleSkyLight = modified.sable.simplifyParticleSkyLight;
		config.polytone.asyncTick = modified.polytone.asyncTick;
		config.polytone.gpuOnlyAsyncTick = modified.polytone.gpuOnlyAsyncTick;
		config.polytone.gpuRendering = modified.polytone.gpuRendering;
		config.polytone.takeover = modified.polytone.takeover;
		config.particleStorm.gpuRendering = modified.particleStorm.gpuRendering;
		config.opalLight.gpuRenderingCompatibility = modified.opalLight.gpuRenderingCompatibility;
		config.opalLight.destructionColorPrediction = modified.opalLight.destructionColorPrediction;
		config.create.rainEffect = modified.create.rainEffect;
		config.create.tickRainBlockingRange = modified.create.tickRainBlockingRange;
		mixinConfig.setContraptionNoParticleCollision(mixinModified.getContraptionNoParticleCollision());
		mixinConfig.setNoCulling(mixinModified.getNoCulling());
		mixinConfig.setLockProvider(mixinModified.getLockProvider());
		mixinConfig.setLockRequired(mixinModified.getLockRequired());
		mixinConfig.setReplaceRandom(mixinModified.getReplaceRandom());
		mixinConfig.setNoLightCache(mixinModified.getNoLightCache());
		mixinConfig.setImmersivePortalsMixinEnabled(mixinModified.isImmersivePortalsMixinEnabled());
		mixinConfig.setPolytoneMixinEnabled(mixinModified.isPolytoneMixinEnabled());
		mixinConfig.setParticleStormMixinEnabled(mixinModified.isParticleStormMixinEnabled());
		mixinConfig.setOpalLightMixinEnabled(mixinModified.isOpalLightMixinEnabled());
	}

	enum CompatibilityTryIt implements TranslatableEnum {
		CUSTOM(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.CUSTOM"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.CUSTOM.tooltip").withStyle(ChatFormatting.YELLOW)) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getCurrentConfig();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getCurrentConfig();
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		},
		DEFAULT(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.DEFAULT"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.DEFAULT.tooltip").withStyle(ChatFormatting.YELLOW)) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getDefaultConfigExceptCollections();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getDefaultConfigExceptCollections();
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		},
		PARTICLE_ASYNC_ONLY(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.PARTICLE_ASYNC_ONLY"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.PARTICLE_ASYNC_ONLY.tooltip")) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getDefaultConfigExceptCollections();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getDefaultConfigExceptCollections();
				config.tick.animationTickMode = false;
				config.tick.deferredTextureTick = false;
				config.tick.tickWeatherAsync = false;
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		},
		THREAD_SAFE(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.THREAD_SAFE"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.THREAD_SAFE.tooltip")) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getDefaultConfigExceptCollections();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getDefaultConfigExceptCollections();
				mixinConfig.setSafeEntityAccess(true);
				mixinConfig.setSafeBlockEntityMap(true);
				mixinConfig.setSafeLegacyRandom(true);
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		},
		PARTICLE_ASYNC_ONLY_AND_THREAD_SAFE(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.PARTICLE_ASYNC_ONLY_AND_THREAD_SAFE"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.PARTICLE_ASYNC_ONLY_AND_THREAD_SAFE.tooltip")) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getDefaultConfigExceptCollections();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getDefaultConfigExceptCollections();
				config.tick.animationTickMode = false;
				config.tick.deferredTextureTick = false;
				config.tick.tickWeatherAsync = false;
				mixinConfig.setSafeEntityAccess(true);
				mixinConfig.setSafeBlockEntityMap(true);
				mixinConfig.setSafeLegacyRandom(true);
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		},
		MAIN_THREAD_EVERYTHING(() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.MAIN_THREAD_EVERYTHING"),
			() -> Component.translatable("config.asyncparticles.enum.CompatibilityTryIt.MAIN_THREAD_EVERYTHING.tooltip")) {
			@Override
			Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified) {
				ConfigObj config = AsyncParticlesConfig.getDefaultConfigExceptCollections();
				MixinConfigObj mixinConfig = AsyncParticlesMixinConfig.getDefaultConfigExceptCollections();
				config.tick.animationTickMode = false;
				config.tick.deferredTextureTick = false;
				config.tick.tickWeatherAsync = false;
				config.tick.particleAsyncMode = ParticleAsyncMode.DISABLE;
				config.particle.particleLightCache = false;
				config.particle.cleanupStrategy = ParticleCleanupStrategy.MAIN_THREAD;
				config.rendering.tickRendererOnMainThread = true;
				preserve(modified, mixinModified, config, mixinConfig);
				return Pair.of(config, mixinConfig);
			}
		};

		private final Supplier<Component> componentSupplier;
		private final Supplier<Component> tooltipSupplier;

		CompatibilityTryIt(Supplier<Component> componentSupplier, Supplier<Component> tooltipSupplier) {
			this.componentSupplier = componentSupplier;
			this.tooltipSupplier = tooltipSupplier;
		}

		@Override
		public Component getComponent() {
			return componentSupplier.get();
		}

		abstract Pair<ConfigObj, MixinConfigObj> getConfig(ConfigObj modified, MixinConfigObj mixinModified);

		public Component getTooltipComponent() {
			return tooltipSupplier.get();
		}
	}
}
