package fun.qu_an.minecraft.asyncparticles.client.coremod;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;
import com.bawnorton.mixinsquared.ext.ExtensionRegistrar;
import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particle_core.ParticleCoreEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.config.MixinConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.coremod.adjusters.*;
import fun.qu_an.minecraft.asyncparticles.client.coremod.cancellers.AsyncParticlesMixinCanceller;
import fun.qu_an.minecraft.asyncparticles.client.coremod.cancellers.AsyncParticlesMixinMemberCanceller;
import fun.qu_an.minecraft.asyncparticles.client.coremod.mixin_extension.class_adjuster.MixinClassAdjusterRegistrar;
import fun.qu_an.minecraft.asyncparticles.client.coremod.mixin_extension.member_canceller.ExtensionMemberCancelApplication;
import fun.qu_an.minecraft.asyncparticles.client.coremod.mixin_extension.member_canceller.MixinMemberCancellerRegistrar;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;

public class AsyncParticlesMixinPlugin implements IMixinConfigPlugin {
	public static final ILogger LOGGER = MixinService.getService().getLogger("asyncparticles:plugin");

	@Override
	public void onLoad(String mixinPackage) {
		if (!IS_CLIENT) {
			return;
		}
		Mixins.registerErrorHandlerClass(AsyncParticlesMixinErrorHandler.class.getName());

		ExtensionRegistrar.register(new ExtensionMemberCancelApplication());

		MixinClassAdjusterRegistrar.register(new AdjusterParticlesNoLightCache());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockProvider());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockRequired_Tick());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockRequired_Extract());
		MixinClassAdjusterRegistrar.register(new AdjusterReplaceRandom());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesAsyncTickableGroup());
		MixinMemberCancellerRegistrar.register(new AsyncParticlesMixinMemberCanceller());
		MixinCancellerRegistrar.register(new AsyncParticlesMixinCanceller());

		if (PARTICLE_CORE_LOADED) {
			ParticleCoreEarlyCompat.initEarly();
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null; // see neoforge/build.gradle:processResources:filesMatching('asyncparticles-common.mixins.json')
	}

	//	private static final int L = "fun.qu_an.minecraft.asyncparticles.client.mixin.".length();
	private static final int PACKAGE_LENGTH = AsyncParticlesClient.class.getPackage().getName().length() +
		".mixin.".length();

	/// - mixins located in `mixin/fabric` or `mixin/<mod_id>/fabric` package only take effect on fabric.
	/// - mixins located in `mixin/fabric/<mod_id>` take effect on fabric or Sinytra Connector.
	/// - others take effect on any platform.
	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (!IS_CLIENT) {
			return false;
		}
		String mixinPackageName = mixinClassName.substring(PACKAGE_LENGTH);
		String[] split = mixinPackageName.split("\\.");
		if (split.length == 1) {
			return true;
		}
		return switch (split[0]) {
			case "conditional" -> switch (split[1]) {
				case "MixinClassInstanceMultiMap_SafeEntityAccess_On",
					 "MixinEntitySectionStorage_SafeEntityAccess_On",
					 "MixinEntityLookup_SafeEntityAccess_On" ->
					MixinConfigHelper.isSafeEntityAccess();
				case "MixinClassInstanceMultiMap_SafeEntityAccess_Off" -> !MixinConfigHelper.isSafeEntityAccess();
				case "MixinEntitySectionStorage_SafeEntityAccess_Off",
					 "MixinEntityLookup_SafeEntityAccess_Off" ->
					!ASYNC_LOADED && !MixinConfigHelper.isSafeEntityAccess();
				case "MixinLevelChunk_SafeBlockEntityMap_On" -> MixinConfigHelper.isSafeBlockEntityMap();
				case "MixinLevelChunk_SafeBlockEntityMap_Off" -> !MixinConfigHelper.isSafeBlockEntityMap();
				case "MixinLegacyRandomSource_SafeLegacyRandom_On" -> !ASYNC_OVERRIDES_LEGACY_RANDOM && MixinConfigHelper.isSafeLegacyRandom();
				default -> true;
			};
			case "fabric" -> switch (split[1]) {
				case "core" -> !IS_FORGE;
				case "compat" -> throw new IllegalStateException("Unknown fabric compat mixin: " + mixinClassName);
				default -> throw new IllegalArgumentException("Unknown fabric mixin: " + mixinClassName);
			};
			case "core" -> true;
			case "off_thread_access" -> !ASYNC_OVERRIDES_LEGACY_RANDOM || !"MixinLegacyRandomSource".equals(split[1]);
			case "compat" -> switch (split[1]) {
				case "immersive_portals" -> ImmPtlEarlyCompat.AVAILABLE;
				case "iris" -> IRIS_LOADED && (!"MixinParticleEngine".equals(split[2])
					// MixinParticleEngine requires PARTICLE_IDS (Iris 1.12.5+).
					|| classExists("net.irisshaders.iris.mixin.MixinParticleCreation"));
				case "vulkanmod" -> VULKAN_MOD_0_6;
				case "beryl" -> BERYL_LOADED;
				case "modernui" -> MODERN_UI_LOADED;
				case "sodium_extra" -> SODIUM_EXTRA_LOADED;
				case "a_good_place" -> A_GOOD_PLACE_LOADED;
				case "cloth_config" -> CLOTH_CONFIG_LOADED;
				case "particlerain" -> PARTICLERAIN_LOADED;
				case "polytone" -> "safety".equals(split[2]) ? PolytoneEarlyCompat.SAFETY_ENABLED : PolytoneEarlyCompat.AVAILABLE;
				case "particlestorm" -> ParticleStormEarlyCompat.SUPPORTED && switch (split[2]) {
					case "MixinQuadParticleGroup_ImmPtl" -> ImmPtlEarlyCompat.AVAILABLE;
					case "MixinMolangParticleInstance_LocalSpace" -> ParticleStormEarlyCompat.AVAILABLE || ImmPtlEarlyCompat.AVAILABLE;
					default -> ParticleStormEarlyCompat.AVAILABLE;
				};
				case "cosycritters" -> COSYCRITTERS_LOADED;
				case "particletweaks" -> PARTICLE_TWEAKS_LOADED;
				default -> throw new IllegalStateException("Unknown compat mixin: " + mixinClassName);
			};
			default -> throw new IllegalArgumentException("Unknown mixin: " + mixinClassName);
		};
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

	}

}
