package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.AsyncParticlesClient;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Unmodifiable;
import org.spongepowered.asm.mixin.throwables.MixinError;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper.*;

public class AsyncParticlesMixinConfig {
	public static final Path MIXIN_CONFIG_FILE = Path.of("config", AsyncParticlesClient.MOD_ID, AsyncParticlesClient.MOD_ID + "-mixin.properties");
	public static final int VERSION = 5;
	static final boolean REQUIRE_SAFE_ENTITY_ACCESS = IRONS_SPELLBOOKS_LOADED
		|| MAKE_BUBBLES_POP_LOADED || COSYCRITTERS_LOADED || SUBTLE_EFFECTS_LOADED
		|| IMMERSIVE_PORTALS_LOADED || ANCIENT_REMNANTS_LOADED || POLYTONE_LOADED || SPAWN_LOADED
		|| FALLING_LEAVES_LOADED;
	static String COMMENTS = """
		polytone$MixinMode: DEFAULT (automatic), OFF, SAFE, FULL.
		safeLegacyRandom: Boolean. Isolate LegacyRandomSource state on particle workers.
		safeBlockEntityMap: Boolean. Make 'LevelChunk#blockEntities' thread-safe.
		safeEntityAccess: Boolean. Make client entity storage safe for particle threads.
		particle$splitTick: Boolean. Enable recursive particle tick.
		particle$noCulling: A comma-separated list of classes extending 'Particle' that should not be culled.
		particle$noLightCache: A comma-separated list of classes extending 'Particle' that should not use the light cache.
		particle$lockRequired: A comma-separated list of classes extending 'Particle' that require a spin lock.
		particle$lockProvider: A comma-separated list of classes extending 'Particle' that provide a spin lock.
		replaceRandom: A comma-separated list of classes that require multithreaded random sources.
		create$contraptionNoParticleCollision: A comma-separated list of classes extending 'AbstractContraptionEntity' that should not collide with particles.
		""";
	static final MixinConfigObj CONFIG;
	private static MixinConfigObj toSaveConfig;

	static {
		try {
			load();
		} catch (Throwable e) {
			throw new MixinError(e);
		}
		CONFIG = toSaveConfig;
	}

	static void load() throws IOException {
		if (!Files.exists(MIXIN_CONFIG_FILE)) {
			Files.createDirectories(MIXIN_CONFIG_FILE.getParent());
			Files.createFile(MIXIN_CONFIG_FILE);
			reset();
			return;
		}

		Properties properties = new Properties();
		try (InputStream is = Files.newInputStream(MIXIN_CONFIG_FILE)) {
			properties.load(is);
		}

		MixinConfigObj configObj = new MixinConfigObj();
		configObj.read(properties);
		configObj = upgrade(configObj.version, configObj, properties);

		configObj.flat();
		save(configObj);
	}

	@Contract
	private static MixinConfigObj upgrade(int ver, MixinConfigObj configObj, Properties properties) {
		if (VERSION != 5) {
			throw new RuntimeException("I forgot to update the upgrade method.");
		}
		switch (ver) {
			case 1, 2, 3:
				if (!properties.containsKey("safeEntityAccess")) {
					configObj.safeEntityAccess |= MixinConfigObj.getBoolean(properties, "safeClassInstanceMultiMap", false);
				}
			case 4:
				if (MixinConfigObj.getBoolean(properties, "polytone$MixinEnabled", false)) {
					configObj.polytone$MixinMode = MixinMode.FULL;
				}
			case 5:
				return configObj;
			default:
				return new MixinConfigObj();
		}
	}

	static void save() throws IOException {
		MixinConfigObj configObj = new MixinConfigObj();
		configObj.fold();
		save(configObj);
	}

	static void reset() throws IOException {
		MixinConfigObj configObj = new MixinConfigObj();
		configObj.flat();
		save(configObj);
	}

	static void save(MixinConfigObj configObj) throws IOException {
		configObj.version = VERSION;
		Properties properties = new Properties();
		configObj.write(properties);
		try (OutputStream os = Files.newOutputStream(MIXIN_CONFIG_FILE)) {
			properties.store(os, COMMENTS);
		}
	}

	static MixinConfigObj getCurrentConfig() {
		MixinConfigObj configObj = new MixinConfigObj();
		configObj.fold();
		return configObj;
	}

	static MixinConfigObj getDefaultConfig() {
		return new MixinConfigObj();
	}

	static MixinConfigObj getDefaultConfigExceptCollections() {
		MixinConfigObj mixinConfigObj = new MixinConfigObj();
		MixinConfigObj currentConfig = getCurrentConfig();
		mixinConfigObj.particle$noCulling = currentConfig.particle$noCulling;
		mixinConfigObj.particle$lockProvider = currentConfig.particle$lockProvider;
		mixinConfigObj.particle$lockRequired = currentConfig.particle$lockRequired;
		mixinConfigObj.particle$noLightCache = currentConfig.particle$noLightCache;
		mixinConfigObj.replaceRandom = currentConfig.replaceRandom;
		mixinConfigObj.create$contraptionNoParticleCollision = currentConfig.create$contraptionNoParticleCollision;
		return mixinConfigObj;
	}

	static class MixinConfigObj {
		private MixinConfigObj() {
		}

		int version = 0;
		boolean safeEntityAccess = REQUIRE_SAFE_ENTITY_ACCESS;
		boolean safeBlockEntityMap = false;
		boolean safeLegacyRandom = false;
		boolean immersivePortals$MixinEnabled = true;
		MixinMode polytone$MixinMode = MixinMode.DEFAULT;
		boolean particlestorm$MixinEnabled = false;
		boolean opallight$MixinEnabled = false;
		Set<String> particle$noCulling = new LinkedHashSet<>();

		{
			particle$noCulling.add("com.lowdragmc.photon.client.gameobject.FXObject");
			particle$noCulling.add("net.bettercombat.client.particle.SlashParticle");
			particle$noCulling.add("com.xm666.realisticcruelty.particle.BloodSplatParticle");
		}

		private Set<String> particle$noLightCache = new LinkedHashSet<>();

		{
			particle$noLightCache.add("dev.shadowsoffire.gateways.client.GatewayParticle");
			particle$noLightCache.add("einstein.subtle_effects.particle.FireflyParticle");
			particle$noLightCache.add("com.chailotl.particular.particles.FireflyParticle");
			particle$noLightCache.add("com.leclowndu93150.particular.particles.FireflyParticle");
			particle$noLightCache.add("com.lowdragmc.photon.client.gameobject.FXObject");
			particle$noLightCache.add("net.diebuddies.minecraft.weather.WeatherParticle");
		}

		private Set<String> particle$lockProvider = new LinkedHashSet<>();

		{
			particle$lockProvider.add("yesman.epicfight.client.particle.TrailParticle");
			particle$lockProvider.add("yesman.epicfight.client.particle.AbstractTrailParticle");
			particle$lockProvider.add("com.lowdragmc.photon.client.gameobject.FXObject");
		}

		private Set<String> particle$lockRequired = new LinkedHashSet<>();

		{
			particle$lockRequired.add("yesman.epicfight.client.particle.TrailParticle");
			particle$lockRequired.add("yesman.epicfight.client.particle.AbstractTrailParticle");
			particle$lockRequired.add("com.lowdragmc.photon.client.gameobject.FXObject");
		}

		private Set<String> replaceRandom = new LinkedHashSet<>();

		{
			replaceRandom.add("appeng.client.render.effects.LightningArcFX");
			replaceRandom.add("appeng.client.render.effects.LightningFX");
			replaceRandom.add("de.cheaterpaul.fallingleaves.util.LeafUtil");
		}

		private Set<String> create$contraptionNoParticleCollision = new LinkedHashSet<>();

		{
			create$contraptionNoParticleCollision.add("rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity");
			create$contraptionNoParticleCollision.add("rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption");
		}

		private void fold() {
			assertNotGlobal();
			safeEntityAccess = toSaveConfig.safeEntityAccess;
			safeBlockEntityMap = toSaveConfig.safeBlockEntityMap;
			safeLegacyRandom = toSaveConfig.safeLegacyRandom;
			particle$noCulling = toSaveConfig.particle$noCulling;
			particle$noLightCache = toSaveConfig.particle$noLightCache;
			particle$lockProvider = toSaveConfig.particle$lockProvider;
			particle$lockRequired = toSaveConfig.particle$lockRequired;
			replaceRandom = toSaveConfig.replaceRandom;
			create$contraptionNoParticleCollision = toSaveConfig.create$contraptionNoParticleCollision;
			immersivePortals$MixinEnabled = toSaveConfig.immersivePortals$MixinEnabled;
			polytone$MixinMode = toSaveConfig.polytone$MixinMode;
			particlestorm$MixinEnabled = toSaveConfig.particlestorm$MixinEnabled;
			opallight$MixinEnabled = toSaveConfig.opallight$MixinEnabled;
		}

		private void read(Properties properties) {
			assertNotGlobal();
			try {
				version = Integer.parseInt(properties.getProperty("version"));
			} catch (NumberFormatException ignored) {
			}
			MixinConfigObj defaultConfig = new MixinConfigObj();
			safeEntityAccess = REQUIRE_SAFE_ENTITY_ACCESS ||
				getBoolean(properties, "safeEntityAccess", defaultConfig.safeEntityAccess);
			safeBlockEntityMap = getBoolean(properties, "safeBlockEntityMap", defaultConfig.safeBlockEntityMap);
			safeLegacyRandom = getBoolean(properties, "safeLegacyRandom", defaultConfig.safeLegacyRandom);
			particle$noCulling = getSet(properties, "particle$noCulling", defaultConfig.particle$noCulling);
			particle$noLightCache = getSet(properties, "particle$noLightCache", defaultConfig.particle$noLightCache);
			particle$lockProvider = getSet(properties, "particle$lockProvider", defaultConfig.particle$lockProvider);
			particle$lockRequired = getSet(properties, "particle$lockRequired", defaultConfig.particle$lockRequired);
			replaceRandom = getSet(properties, "replaceRandom", defaultConfig.replaceRandom);
			create$contraptionNoParticleCollision = getSet(properties, "create$contraptionNoParticleCollision", defaultConfig.create$contraptionNoParticleCollision);
			immersivePortals$MixinEnabled = getBoolean(properties, "immersivePortals$MixinEnabled", defaultConfig.immersivePortals$MixinEnabled);
			polytone$MixinMode = getMixinMode(properties, "polytone$MixinMode", defaultConfig.polytone$MixinMode);
			particlestorm$MixinEnabled = getBoolean(properties, "particlestorm$MixinEnabled", defaultConfig.particlestorm$MixinEnabled);
			opallight$MixinEnabled = getBoolean(properties, "opallight$MixinEnabled", defaultConfig.opallight$MixinEnabled);
		}

		void flat() {
			toSaveConfig = this;
		}

		private void write(Properties properties) {
			properties.setProperty("version", Integer.toString(version));
			properties.setProperty("safeEntityAccess", Boolean.toString(safeEntityAccess));
			properties.setProperty("safeBlockEntityMap", Boolean.toString(safeBlockEntityMap));
			properties.setProperty("safeLegacyRandom", Boolean.toString(safeLegacyRandom));
			properties.setProperty("particle$noCulling", String.join(",", particle$noCulling));
			properties.setProperty("particle$noLightCache", String.join(",", particle$noLightCache));
			properties.setProperty("particle$lockProvider", String.join(",", particle$lockProvider));
			properties.setProperty("particle$lockRequired", String.join(",", particle$lockRequired));
			properties.setProperty("replaceRandom", String.join(",", replaceRandom));
			properties.setProperty("create$contraptionNoParticleCollision", String.join(",", create$contraptionNoParticleCollision));
			properties.setProperty("immersivePortals$MixinEnabled", Boolean.toString(immersivePortals$MixinEnabled));
			properties.setProperty("polytone$MixinMode", polytone$MixinMode.name());
			properties.setProperty("particlestorm$MixinEnabled", Boolean.toString(particlestorm$MixinEnabled));
			properties.setProperty("opallight$MixinEnabled", Boolean.toString(opallight$MixinEnabled));
		}

		private static Set<String> getSet(Properties properties, String key, Set<String> defaultValue) {
			String value = properties.getProperty(key);
			if (value == null) {
				return defaultValue;
			}
			value = value.replaceAll("[\\s\\u0085\\u2028\\u2029]", "");
			if (value.endsWith(",")) {
				value = value.substring(0, value.length() - 1);
			}
			String[] split = value.split(",");
			Set<String> set = new LinkedHashSet<>(defaultValue);
			for (String s : split) {
				if (s.isEmpty()) {
					continue;
				}
				set.add(s);
			}
			return Collections.unmodifiableSet(set);
		}

		private static MixinMode getMixinMode(Properties properties, String key, MixinMode defaultValue) {
			try {
				return MixinMode.valueOf(properties.getProperty(key, defaultValue.name()).trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException ignored) {
				return defaultValue;
			}
		}

		private static boolean getBoolean(Properties properties, String key, boolean defaultValue) {
			String bool = properties.getProperty(key);
			if (bool == null) {
				return defaultValue;
			}
			return Boolean.parseBoolean(bool);
		}

		private void assertNotGlobal() {
			if (this == toSaveConfig || this == CONFIG) {
				throw new IllegalStateException("Cannot modify global config object");
			}
		}

		@Unmodifiable
		Set<String> getNoCulling() {
			return Collections.unmodifiableSet(particle$noCulling);
		}

		void setNoCulling(Set<String> noCulling) {
			assertNotGlobal();
			this.particle$noCulling = noCulling;
		}

		@Unmodifiable
		Set<String> getNoLightCache() {
			return Collections.unmodifiableSet(particle$noLightCache);
		}

		void setNoLightCache(Set<String> noLightCache) {
			assertNotGlobal();
			this.particle$noLightCache = noLightCache;
		}

		@Unmodifiable
		Set<String> getLockProvider() {
			return Collections.unmodifiableSet(particle$lockProvider);
		}

		void setLockProvider(Set<String> lockProvider) {
			assertNotGlobal();
			this.particle$lockProvider = lockProvider;
		}

		@Unmodifiable
		Set<String> getLockRequired() {
			return Collections.unmodifiableSet(particle$lockRequired);
		}

		void setLockRequired(Set<String> lockRequired) {
			assertNotGlobal();
			this.particle$lockRequired = lockRequired;
		}

		@Unmodifiable
		Set<String> getReplaceRandom() {
			return Collections.unmodifiableSet(replaceRandom);
		}

		void setReplaceRandom(Set<String> replaceRandom) {
			assertNotGlobal();
			this.replaceRandom = replaceRandom;
		}

		boolean isSafeEntityAccess() {
			return safeEntityAccess;
		}

		void setSafeEntityAccess(boolean safeEntityAccess) {
			assertNotGlobal();
			this.safeEntityAccess = safeEntityAccess;
		}

		boolean isSafeLegacyRandom() {
			return safeLegacyRandom;
		}

		void setSafeLegacyRandom(boolean safeLegacyRandom) {
			assertNotGlobal();
			this.safeLegacyRandom = safeLegacyRandom;
		}

		boolean isSafeBlockEntityMap() {
			return safeBlockEntityMap;
		}

		void setSafeBlockEntityMap(boolean safeBlockEntityMap) {
			assertNotGlobal();
			this.safeBlockEntityMap = safeBlockEntityMap;
		}

		@Unmodifiable
		Set<String> getContraptionNoParticleCollision() {
			return Collections.unmodifiableSet(create$contraptionNoParticleCollision);
		}

		void setContraptionNoParticleCollision(Set<String> contraptionNoParticleCollision) {
			assertNotGlobal();
			this.create$contraptionNoParticleCollision = contraptionNoParticleCollision;
		}

		boolean isImmersivePortalsMixinEnabled() {
			return immersivePortals$MixinEnabled;
		}

		void setImmersivePortalsMixinEnabled(boolean immersivePortals$MixinEnabled) {
			assertNotGlobal();
			this.immersivePortals$MixinEnabled = immersivePortals$MixinEnabled;
		}

		MixinMode getPolytoneMixinMode() {
			return polytone$MixinMode;
		}

		void setPolytoneMixinMode(MixinMode polytone$MixinMode) {
			assertNotGlobal();
			this.polytone$MixinMode = polytone$MixinMode;
		}

		boolean isParticleStormMixinEnabled() {
			return particlestorm$MixinEnabled;
		}

		void setParticleStormMixinEnabled(boolean particlestorm$MixinEnabled) {
			assertNotGlobal();
			this.particlestorm$MixinEnabled = particlestorm$MixinEnabled;
		}

		boolean isOpalLightMixinEnabled() {
			return opallight$MixinEnabled;
		}

		void setOpalLightMixinEnabled(boolean opallight$MixinEnabled) {
			assertNotGlobal();
			this.opallight$MixinEnabled = opallight$MixinEnabled;
		}
	}
}
