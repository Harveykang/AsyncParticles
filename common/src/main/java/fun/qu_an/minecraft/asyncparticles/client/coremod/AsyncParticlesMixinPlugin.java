package fun.qu_an.minecraft.asyncparticles.client.coremod;

import com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar;
import com.bawnorton.mixinsquared.ext.ExtensionRegistrar;
import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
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
		ExtensionRegistrar.register(new ExtensionMemberCancelApplication());

		MixinClassAdjusterRegistrar.register(new AdjusterParticlesNoCulling());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesNoLightCache());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockProvider());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockRequired_Tick());
		MixinClassAdjusterRegistrar.register(new AdjusterParticlesLockRequired_Extract());
		MixinClassAdjusterRegistrar.register(new AdjusterReplaceRandom());
		MixinClassAdjusterRegistrar.register(new AdjusterContraptionNoParticleCollision());
		MixinMemberCancellerRegistrar.register(new AsyncParticlesMixinMemberCanceller());
		MixinCancellerRegistrar.register(new AsyncParticlesMixinCanceller());

		if (PARTICLE_CORE_LOADED) {
			ParticleCoreEarlyCompat.initEarly();
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	private static final int PACKAGE_LENGTH = AsyncParticlesClient.class.getPackage().getName().length() +
		".mixin.".length();

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (!IS_CLIENT) {
			return false;
		}
		String mixinPackageName = mixinClassName.substring(PACKAGE_LENGTH);
		String[] split = mixinPackageName.split("\\.");
		if (split.length == 1) {
			throw new IllegalArgumentException("Unknown mixin: " + mixinClassName);
		}
		return switch (split[0]) {
			case "core" -> switch (split[1]) {
				case "particle" -> switch (split[2]) {
					case "light_cache" -> switch (split[3]) {
						case "MixinParticle_LightCache_Byte" -> !OpalLightEarlyCompat.AVAILABLE;
						case "MixinParticle_LightCache_Int" -> OpalLightEarlyCompat.AVAILABLE;
						default -> true;
					};
					default -> true;
				};
				case "weather" -> !"MixinLevelRenderer_WeatherCulling".equals(split[2]) || !MORE_CULLING_LOADED;
				default -> true;
			};
			case "off_thread_access" -> true;
			case "conditional" -> switch (split[1]) {
				case "MixinClassInstanceMultiMap_SafeEntityAccess_On",
					 "MixinEntitySectionStorage_SafeEntityAccess_On",
					 "MixinEntityLookup_SafeEntityAccess_On", "MixinEntityLookup_SafeEntityAccess_On_Late" ->
					MixinConfigHelper.isSafeEntityAccess();
				case "MixinClassInstanceMultiMap_SafeEntityAccess_Off",
					 "MixinEntitySectionStorage_SafeEntityAccess_Off",
					 "MixinEntityLookup_SafeEntityAccess_Off" ->
					!MixinConfigHelper.isSafeEntityAccess();
				case "MixinLevelChunk_SafeBlockEntityMap_On_Late", "MixinLevelChunk_SafeBlockEntityMap_On" ->
					MixinConfigHelper.isSafeBlockEntityMap();
				case "MixinLevelChunk_SafeBlockEntityMap_Off", "MixinLevelChunk_SafeBlockEntityMap_Off_Late" -> !MixinConfigHelper.isSafeBlockEntityMap();
				case "MixinLegacyRandomSource_SafeLegacyRandom_On", "MixinLegacyRandomSource_SafeLegacyRandom_On_Early" -> MixinConfigHelper.isSafeLegacyRandom();
				default -> true;
			};
			case "compat" -> switch (split[1]) {
				case "polytone" -> "always".equals(split[2]) ? PolytoneEarlyCompat.SUPPORTED : PolytoneEarlyCompat.AVAILABLE;
				case "opallight" -> OpalLightEarlyCompat.AVAILABLE;
				case "particlestorm" -> ParticleStormEarlyCompat.AVAILABLE && switch (split[2]) {
					case "MixinMolangParticleManager" -> ParticleStormEarlyCompat.USES_MANAGER;
					case "MixinParticleEngine" -> !ParticleStormEarlyCompat.VANILLA_ENGINE;
					default -> true;
				};
				case "particlerain" -> PARTICLERAIN_LOADED;
				case "particlerain_vs" -> PARTICLERAIN_LOADED && VS_LOADED;
				case "particlerain_create" -> PARTICLERAIN_LOADED && CREATE_LOADED;
				case "modernui" -> MODERN_UI_LOADED;
				case "lambdynlights" -> LAMBDYNLIGHTS_LOADED;
				case "vs2" -> VS_LOADED;
				case "vs2_create" -> VS_LOADED && CREATE_LOADED;
				case "create" -> CREATE_LOADED; // 0.5.1~6.0.8
				case "iris_like" -> IRIS_LIKE_LOADED;
				case "flywheel" -> FLYWHEEL_LOADED &&
					versionCheck("flywheel", "1.0", "2.0");
				case "physicsmod" -> PHYSICSMOD_LOADED;
				case "physicsmod_create" -> PHYSICSMOD_LOADED && CREATE_LOADED;
				case "physicsmod_vs" -> PHYSICSMOD_LOADED && VS_LOADED;
				case "a_good_place" -> A_GOOD_PLACE_LOADED;
				case "watut" -> WATUT_LOADED && versionCheck("watut", "1.20.1-1.2.0", null);
				case "lodestone" -> LODESTONE_LOADED;
				case "fabric_api" -> FABRIC_API_LOADED; // Includes Forge version
				case "cloth_config" -> CLOTH_CONFIG_LOADED;
				case "photon_editor" -> PHOTON_EDITOR_LOADED;
				case "shimmer" -> SHIMMER_LOADED;
				case "immediatelyfast" -> IMMEDIATELY_FAST_LOADED;
				case "figura" -> FIGURA_LOADED;
				case "immersive_portals" -> ImmPtlEarlyCompat.AVAILABLE
					&& (!"MixinParticleTeleportation".equals(split[2]) || classExists(targetClassName));
				case "cosycritters" -> COSYCRITTERS_LOADED;
				case "goop" -> GOOP_LOADED;
				default -> throw new IllegalArgumentException("Unknown compat mixin: " + mixinClassName);
			};
			case "fabric" -> switch (split[1]) {
				case "core" -> !IS_FORGE;
				case "compat" -> switch (split[2]) {
					case "particlestorm" -> ParticleStormEarlyCompat.AVAILABLE && ParticleStormEarlyCompat.VANILLA_ENGINE;
					case "effective" -> FABRIC_EFFECTIVE_LOADED;
					case "effectual" -> FABRIC_EFFECTUAL_LOADED;
					case "particular" -> FABRIC_PARTICULAR_LOADED;
					case "vulkanmod" -> FABRIC_VULKAN_MOD_LOADED;
					case "iris" -> FABRIC_IRIS_LOADED;
					case "iris_else" -> !IS_FORGE && !FABRIC_IRIS_LOADED;
					case "porting_lib_base" -> FABRIC_PORTING_LIB_BASE_LOADED;
					case "loot_beams_up" -> FABRIC_LOOT_BEAMS_UP_LOADED;
					case "sodium_extra" -> FABRIC_SODIUM_EXTRA_LOADED;
					default -> throw new IllegalArgumentException("Unknown fabric compat mixin: " + mixinClassName);
				};
				default -> throw new IllegalArgumentException("Unknown fabric mixin: " + mixinClassName);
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
