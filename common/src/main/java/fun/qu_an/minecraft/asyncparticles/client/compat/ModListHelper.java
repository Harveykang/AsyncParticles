package fun.qu_an.minecraft.asyncparticles.client.compat;

import static fun.qu_an.minecraft.asyncparticles.client.Platform.PLATFORM;

public class ModListHelper {
	public static final boolean IS_FORGE = PLATFORM.isForge();
	public static final boolean IS_CLIENT = PLATFORM.isClient();
	public static final boolean DEV_ENV = PLATFORM.isDevelopmentEnvironment();
	public static final boolean FABRIC_API_LOADED = isModLoaded("fabric-api") || isModLoaded("fabric_api");
	/* LambDynamicLights */
	public static final boolean LAMBDYNLIGHTS_LOADED = isModLoaded("lambdynlights");
	/* Sodium */
	public static final boolean SODIUM_LOADED = isModLoaded("sodium");
	/* Sodium Extra */
	public static final boolean SODIUM_EXTRA_LOADED = isModLoaded("sodium-extra") || isModLoaded("sodium_extra");
	/* IRIS */
	public static final boolean IRIS_LOADED = isModLoaded("iris");
	/* Particle Rain */
	public static final boolean PARTICLERAIN_LOADED = isModLoaded("particlerain");
	/* Enhanced Block Entities */
//	public static final boolean ENHANCEDBLOCKENTITIES_LOADED = isModLoaded("enhancedblockentities");
	/* Particle Core */
	public static final boolean PARTICLE_CORE_LOADED = isModLoaded("particle_core");
	/* Physics Mod */
	public static final boolean PHYSICSMOD_LOADED = isModLoaded("physicsmod");
	/* A Good Place */
	public static final boolean A_GOOD_PLACE_LOADED = isModLoaded("a_good_place");
	/* Modern UI */
	public static final boolean MODERN_UI_LOADED = isModLoaded("modernui");
	/* Subtle Effects */
	public static final boolean SUBTLE_EFFECTS_LOADED = isModLoaded("subtle_effects");
	/* Vulkan Mod */
	public static final boolean VULKAN_MOD_LOADED = isModLoaded("vulkanmod");
	public static final boolean VULKAN_MOD_0_6 = VULKAN_MOD_LOADED && versionCheck("vulkanmod", "0.6", "0.7");
	/* Beryl */
	public static final boolean BERYL_LOADED = isModLoaded("beryl");
	/* Cloth Config */
	public static final boolean CLOTH_CONFIG_LOADED = isModLoaded("cloth_config") || isModLoaded("cloth-config");
	/* Porting Lib Base */
	public static final boolean FABRIC_PORTING_LIB_BASE_LOADED = isFabricModLoaded("porting_lib_base");
	/* Make Bubbles Pop */
	public static final boolean MAKE_BUBBLES_POP_LOADED = isModLoaded("make_bubbles_pop");
	/* Axiom */
	public static final boolean AXIOM_LOADED = isModLoaded("axiom");
	/* CosyCritters */
	public static final boolean COSYCRITTERS_LOADED = isModLoaded("cosycritters");
	/* Async */
	public static final boolean ASYNC_LOADED = isModLoaded("async");
	public static final boolean ASYNC_OVERRIDES_LEGACY_RANDOM = ASYNC_LOADED
		&& classExists("com.axalotl.async.common.mixin.utils.ThreadSafeLegacyRandomSourceMixin");
	public static final boolean ANCIENT_REMNANTS_LOADED = isModLoaded("ancient_remnants");
	public static final boolean SPAWN_LOADED = isModLoaded("spawn") && classExists("com.ninni.spawn.Spawn");
	public static final boolean FALLING_LEAVES_LOADED = isModLoaded("fallingleaves");
	public static final boolean PARTICLE_STORM_LOADED = isModLoaded("particlestorm");
	public static final boolean POLYTONE_LOADED = isModLoaded("polytone");
	public static final boolean IMMERSIVE_PORTALS_UPDATED_LOADED = isModLoaded("immersive_portals_updated");
	public static final boolean IMMERSIVE_PORTALS_LOADED = IMMERSIVE_PORTALS_UPDATED_LOADED
		|| isModLoaded("immersive_portals") || isModLoaded("immersive_portals_core")
		|| isModLoaded("imm_ptl") || isModLoaded("imm_ptl_core");
	/* Particle Tweaks */
	public static final boolean PARTICLE_TWEAKS_LOADED = isModLoaded("particletweaks");

	/* Ruok */
	public static final boolean RUOK_LOADED = isModLoaded("ruok") || isModLoaded("ruokmod");

	public static boolean isModLoaded(String modId) {
		return PLATFORM.isModLoaded(modId);
	}

	public static boolean versionCheck(String modId, String minInclusive, String maxExclusive) {
		return PLATFORM.versionCheck(modId, minInclusive, maxExclusive);
	}

	public static boolean versionCheck(String modId, String minVersion, boolean minInclusive, String maxVersion, boolean maxInclusive) {
		return PLATFORM.versionCheck(modId, minVersion, minInclusive, maxVersion, maxInclusive);
	}

	public static String versionToString(String modId) {
		return PLATFORM.versionToString(modId);
	}

	public static boolean isForgeModLoaded(String modId) {
		return PLATFORM.isForgeModLoaded(modId);
	}

	public static boolean isFabricModLoaded(String modId) {
		return PLATFORM.isFabricModLoaded(modId);
	}

	public static boolean classExists(String className) {
		return ModListHelper.class.getClassLoader().getResource(className.replace(".", "/") + ".class") != null;
	}

	public static boolean loadClass(String className) {
		try {
			Class.forName(className);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}
}
