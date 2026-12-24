package fun.qu_an.minecraft.asyncparticles.client.compat.fabric;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

import java.util.Optional;

@SuppressWarnings("unused")
public class ModListHelperImpl {
	public static boolean isForge() {
		return false;
	}

	public static boolean isClient() {
		return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
	}

	public static boolean isModLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	public static boolean versionCheck(String modId, String minInclusive, String maxExclusive) {
		return versionCheck(modId, minInclusive, true, maxExclusive, false);
	}

	/**
	 * Basically from <a href="https://github.com/Moulberry/MixinConstraints">MixinConstraints</a>
	 */
	public static boolean versionCheck(String modId, String minVersion, boolean minInclusive, String maxVersion, boolean maxInclusive) {
		if (modId == null || modId.isBlank()) {
			return false;
		}
		Optional<Version> optional = FabricLoader.getInstance().getModContainer(modId)
			.map(container -> container.getMetadata()
				.getVersion());
		if (optional.isEmpty()) {
			return false;
		}
		Version currentVersion = optional.get();
		String version = currentVersion.getFriendlyString();
		if (version == null || version.isBlank()) {
			return false;
		}
		Version min, max;
		try {
			min = minVersion == null || minVersion.isBlank() ? null : Version.parse(minVersion);
		} catch (VersionParsingException e) {
			throw new IllegalArgumentException("Invalid minimum version", e);
		}
		try {
			max = maxVersion == null || maxVersion.isBlank() ? null : Version.parse(maxVersion);
		} catch (VersionParsingException e) {
			throw new IllegalArgumentException("Invalid maximum version", e);
		}
		if (min != null && max != null) {
			int cmp = min.compareTo(max);
			if (cmp > 0 || (cmp == 0 && !(minInclusive && maxInclusive))) {
				throw new IllegalArgumentException("Invalid version range: " + minVersion + " - " + maxVersion);
			}
		}
		return (min == null || (minInclusive ? currentVersion.compareTo(min) >= 0 : currentVersion.compareTo(min) > 0))
			&& (max == null || (maxInclusive ? currentVersion.compareTo(max) <= 0 : currentVersion.compareTo(max) < 0));
	}

	public static String versionToString(String modId) {
		return FabricLoader.getInstance().getModContainer(modId)
			.map(container -> container.getMetadata()
				.getVersion().getFriendlyString())
			.orElseThrow(() -> new IllegalArgumentException("Mod " + modId + " is not loaded."));
	}

	public static boolean isDevelopmentEnvironment() {
		return FabricLoader.getInstance().isDevelopmentEnvironment();
	}
}
