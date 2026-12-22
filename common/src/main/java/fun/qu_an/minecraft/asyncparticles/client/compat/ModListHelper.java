package fun.qu_an.minecraft.asyncparticles.client.compat;

import dev.architectury.injectables.annotations.ExpectPlatform;
import fun.qu_an.minecraft.asyncparticles.client.compat.opallight.OpalLightEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.polytone.PolytoneEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import org.sinytra.connector.ConnectorEarlyLoader;

public class ModListHelper {
	public static final boolean IS_FORGE = isForge();
	public static final boolean IS_CLIENT = isClient();
	public static final boolean FABRIC_API_LOADED = isModLoaded("fabric-api") || isModLoaded("fabric_api");
	public static final boolean CONNECTOR_LOADED = isModLoaded("connector");
	/* Valkyrien Skies */
	public static final boolean VS_LOADED = isModLoaded("valkyrienskies");
	public static final boolean FABRIC_VS_LOADED = isFabricModLoaded("valkyrienskies");
	public static final boolean FORGE_VS_LOADED = isForgeModLoaded("valkyrienskies");
	/* LambDynamicLights */
	public static final boolean LAMBDYNLIGHTS_LOADED = isModLoaded("lambdynlights");
	/* Sodium */
	public static final boolean SODIUM_LOADED = isModLoaded("sodium");
	public static final boolean FABRIC_SODIUM_LOADED = isFabricModLoaded("sodium");
	public static final boolean FORGE_SODIUM_LOADED = isForgeModLoaded("sodium");
	public static final boolean FORGE_EMBEDDIUM_LOADED = isForgeModLoaded("embeddium");
	/* Sodium Extra */
	public static final boolean SODIUM_EXTRA_LOADED = isModLoaded("sodium-extra") || isModLoaded("sodium_extra");
	/* IRIS */
	// Oculus also provides Iris compatibility.
	public static final boolean IRIS_LIKE_LOADED = isModLoaded("iris") || isModLoaded("oculus");
	public static final boolean FABRIC_IRIS_LOADED = isFabricModLoaded("iris");
	public static final boolean FORGE_IRIS_LIKE_LOADED = isForgeModLoaded("iris") || isForgeModLoaded("oculus");
	public static final boolean FORGE_IRIS_LOADED = isForgeModLoaded("iris");
	public static final boolean FORGE_OCULUS_LOADED = isForgeModLoaded("oculus");
	public static final boolean IS_LEGACY_IRIS = versionCheck("iris", null, "1.7.999999");
	/* Dummmmmmy */
	public static final boolean DUMMMMMMY_LOADED = isModLoaded("dummmmmmy");
	/* Effectual */
	public static final boolean FABRIC_EFFECTUAL_LOADED = isFabricModLoaded("effectual");
	/* Flerovium */
	public static final boolean FORGE_FLEROVIUM_LOADED = isForgeModLoaded("flerovium");
	/* Effective */
	public static final boolean FORGE_EFFECTIVE_LOADED = isForgeModLoaded("effective");
	public static final boolean FABRIC_EFFECTIVE_LOADED = isFabricModLoaded("effective");
	/* Particle Rain */
	public static final boolean PARTICLERAIN_LOADED = isModLoaded("particlerain");
	public static final boolean FABRIC_PARTICLERAIN_LOADED = isFabricModLoaded("particlerain");
	public static final boolean FORGE_PARTICLERAIN_LOADED = isForgeModLoaded("particlerain");
	public static final boolean FORGE_PRETTY_RAIN_LOADED = isForgeModLoaded("particlerain") &&
														   versionCheck("particlerain", null, "1.999999");
	public static final boolean IS_LEGACY_PARTICLERAIN = versionCheck("particlerain", null, "3.999999");
	/* Flywheel */
	public static final boolean FLYWHEEL_LOADED = isModLoaded("flywheel");
	/* Create */
	public static final boolean CREATE_LOADED = isModLoaded("create");
	public static final boolean FABRIC_CREATE_LOADED = isFabricModLoaded("create");
	public static final boolean FORGE_CREATE_LOADED = isForgeModLoaded("create");
	/* Epic Fight */
	public static final boolean FORGE_EPICFIGHT_LOADED = isForgeModLoaded("epicfight");
	/* Tombstone */
	public static final boolean TOMBSTONE_LOADED = isModLoaded("tombstone");
	/* Hexcasting */
	public static final boolean HEXCASTING_LOADED = isModLoaded("hexcasting");
	/* Enhanced Block Entities */
//	public static final boolean ENHANCEDBLOCKENTITIES_LOADED = isModLoaded("enhancedblockentities");
	/* Particular */
	public static final boolean FABRIC_PARTICULAR_LOADED = isFabricModLoaded("particular");
	public static final boolean FORGE_PARTICULAR_LOADED = isForgeModLoaded("particular");
	/* Physics Mod */
	public static final boolean PHYSICSMOD_LOADED = isModLoaded("physicsmod");
	/* A Good Place */
	public static final boolean A_GOOD_PLACE_LOADED = isModLoaded("a_good_place");
	/* Modern UI */
	public static final boolean MODERN_UI_LOADED = isModLoaded("modernui");
	/* Subtle Effects */
	public static final boolean SUBTLE_EFFECTS_LOADED = isModLoaded("subtle_effects");
	public static final boolean FABRIC_SUBTLE_EFFECTS_LOADED = isFabricModLoaded("subtle_effects");
	public static final boolean FORGE_SUBTLE_EFFECTS_LOADED = isForgeModLoaded("subtle_effects");
	public static final boolean IS_SUBTLE_EFFECTS_LATER_THAN_1_12 = SUBTLE_EFFECTS_LOADED && versionCheck("subtle_effects", "1.12.0", null);
	/* What Are They Up To */
	public static final boolean WATUT_LOADED = isModLoaded("watut");
	/* Weather2 */
	public static final boolean FORGE_WEATHER2_LOADED = isForgeModLoaded("weather2");
	/* Simple Weather */
	public static final boolean FORGE_SIMPLE_WEATHER_LOADED = isForgeModLoaded("simple_weather");
	/* Vulkan Mod */
	public static final boolean VULKAN_MOD_LOADED = isModLoaded("vulkanmod");
	public static final boolean VULKAN_MOD_0_6 = isFabricModLoaded("vulkanmod")
		&& versionCheck("vulkanmod", "0.6", "0.7");
	/* Beryl */
	public static final boolean BERYL_LOADED = isModLoaded("beryl");
	/* Lodestone */
	public static final boolean LODESTONE_LOADED = isModLoaded("lodestone");
	/* Cloth Config */
	public static final boolean CLOTH_CONFIG_LOADED = isModLoaded("cloth_config") || isModLoaded("cloth-config");
	/* Photon Editor */
	public static final boolean PHOTON_EDITOR_LOADED = isModLoaded("photon");
	/* Fluffy Fur */
	public static final boolean FLUFFY_FUR_LOADED = isModLoaded("fluffy_fur");
	public static final boolean FORGE_FLUFFY_FUR_LOADED = isForgeModLoaded("fluffy_fur");
	/* Wizards Reborn */
	public static final boolean FORGE_WIZARDS_REBORN_LOADED = isForgeModLoaded("wizards_reborn");
	/* Porting Lib Base */
	public static final boolean FABRIC_PORTING_LIB_BASE_LOADED = isFabricModLoaded("porting_lib_base");
	/* Loot Beams Up */
	public static final boolean FABRIC_LOOT_BEAMS_UP_LOADED = isFabricModLoaded("lootbeams");
	/* Dynamic Surroundings */
	public static final boolean DSURROUND_LOADED = isModLoaded("dsurround");
	/* Immediately Fast */
	public static final boolean IMMEDIATELY_FAST_LOADED = isModLoaded("immediatelyfast");
	/* Iron's Spells 'n Spellbooks */
	public static final boolean IRONS_SPELLBOOKS_LOADED = isModLoaded("irons_spellbooks");
	public static final boolean IRONS_SPELLBOOKS_LESS_THAN_3_13_0 =
		IRONS_SPELLBOOKS_LOADED &&
		ModListHelper.versionCheck("irons_spellbooks", null, "1.21.1-3.13.0");
	/* Make Bubbles Pop */
	public static final boolean MAKE_BUBBLES_POP_LOADED = isModLoaded("make_bubbles_pop");
	/* More Culling */
	public static final boolean MORE_CULLING_LOADED = isModLoaded("moreculling");
	/* Figura */
	public static final boolean FIGURA_LOADED = isModLoaded("figura");
	/* Veil */
	public static final boolean VEIL_LOADED = isModLoaded("veil");
	/* Sable */
	public static final boolean SABLE_LOADED = isModLoaded("sable");
	/* Axiom */
	public static final boolean AXIOM_LOADED = isModLoaded("axiom");
	/* Particle Interactions */
	public static final boolean PARTICLE_INTERACTIONS_LOADED = isModLoaded("eg_particle_interactions");
	/* Immersive Portals */
	public static final boolean IMMERSIVE_PORTALS_UPDATED_LOADED = isModLoaded("immersive_portals_updated");
	public static final boolean IMMERSIVE_PORTALS_LOADED = IMMERSIVE_PORTALS_UPDATED_LOADED
		|| isModLoaded("immersive_portals") || isModLoaded("immersive_portals_core")
		|| isModLoaded("imm_ptl") || isModLoaded("imm_ptl_core");
	/* CosyCritters */
	public static final boolean COSYCRITTERS_LOADED = isModLoaded("cosycritters");
	/* Ancient Remnants */
	public static final boolean ANCIENT_REMNANTS_LOADED = isModLoaded("ancient_remnants");
	/* Spawn */
	public static final boolean SPAWN_LOADED = isModLoaded("spawn") && classExists("com.ninni.spawn.Spawn");
	public static final boolean FALLING_LEAVES_LOADED = isModLoaded("fallingleaves");
	/* Reign of Nether */
	public static final boolean REIGNOFNETHER_LOADED = isModLoaded("reignofnether");
	/* Particle Core */
	public static final boolean PARTICLE_CORE_LOADED = isModLoaded("particle_core");
	/* Polytone */
	public static final boolean POLYTONE_LOADED = isModLoaded("polytone");
	public static final boolean POLYTONE_LATER_THAN_5_1 = POLYTONE_LOADED
		&& versionCheck("polytone", "1.21-" + PolytoneEarlyCompat.MIN_VERSION, null);
	/* Goop */
	public static final boolean GOOP_LOADED = isModLoaded("goop");
	/* Async */
	public static final boolean ASYNC_LOADED = isModLoaded("async");
	/* Ruok */
	public static final boolean RUOK_LOADED = isModLoaded("ruok") || isModLoaded("ruokmod");
	/* Particle Storm */
	public static final boolean PARTICLE_STORM_LOADED = isModLoaded("particlestorm");
	public static final boolean FABRIC_PARTICLE_STORM_LOADED = isFabricModLoaded("particlestorm");
	public static final boolean FORGE_PARTICLE_STORM_LOADED = isForgeModLoaded("particlestorm");
	public static final boolean PARTICLE_STORM_LATER_THAN_1_4_3_1 = PARTICLE_STORM_LOADED
		&& versionCheck("particlestorm", ParticleStormEarlyCompat.MIN_VERSION, null);
	public static final boolean FORGE_PARTICLE_STORM_LATER_THAN_1_5_0 = FORGE_PARTICLE_STORM_LOADED
		&& versionCheck("particlestorm", "1.5.0", null);
	public static final boolean FORGE_PARTICLE_STORM_LATER_THAN_1_5_4 = FORGE_PARTICLE_STORM_LOADED
		&& versionCheck("particlestorm", "1.5.4", null);
	public static final boolean FORGE_PARTICLE_STORM_LATER_THAN_1_6_0 = FORGE_PARTICLE_STORM_LOADED
		&& versionCheck("particlestorm", "1.6.0", null);
	/* Confluence: Otherworld */
	public static final boolean CONFLUENCE_LOADED = isModLoaded("confluence");
	/* Opal Light */
	public static final boolean OPAL_LIGHT_LOADED = isForgeModLoaded("opallight");
	public static final boolean OPAL_LIGHT_LATER_THAN_1_2_3_3 = OPAL_LIGHT_LOADED
		&& versionCheck("opallight", OpalLightEarlyCompat.MIN_VERSION, null);

	@ExpectPlatform
	private static boolean isForge() {
		throw new AssertionError();
	}

	@ExpectPlatform
	private static boolean isClient() {
		throw new AssertionError();
	}

	@ExpectPlatform
	public static boolean isModLoaded(String modId) {
		throw new AssertionError();
	}

	@ExpectPlatform
	public static boolean versionCheck(String modId, String minInclusive, String maxExclusive) {
		// Suppressing the ConstantValue check because this is a generated method.
		ExceptionUtil.throwAssertionError();
		return true;
	}

	@ExpectPlatform
	public static String versionToString(String modId) {
		throw new AssertionError();
	}

	@SuppressWarnings("ConstantValue")
	public static boolean isForgeModLoaded(String modId) {
		return IS_FORGE && isModLoaded(modId) && (!CONNECTOR_LOADED || !ConnectorEarlyLoader.isConnectorMod(modId));
	}

	public static boolean isFabricModLoaded(String modId) {
		return IS_FORGE ? CONNECTOR_LOADED && ConnectorEarlyLoader.isConnectorMod(modId) : isModLoaded(modId);
	}

	@ExpectPlatform
	public static boolean isDevelopmentEnvironment() {
		ExceptionUtil.throwAssertionError();
		return false;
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
