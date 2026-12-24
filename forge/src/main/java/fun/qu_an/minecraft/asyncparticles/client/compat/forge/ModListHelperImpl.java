package fun.qu_an.minecraft.asyncparticles.client.compat.forge;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.Restriction;

@SuppressWarnings("unused")
public class ModListHelperImpl {
	public static boolean isForge() {
		return true;
	}

	public static boolean isModLoaded(String modId) {
		return FMLLoader.getLoadingModList().getModFileById(modId) != null;
	}

	public static boolean isDevelopmentEnvironment() {
		return !FMLLoader.isProduction();
	}

	public static boolean isClient() {
		return FMLLoader.getDist().isClient();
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
		IModFileInfo info = LoadingModList.get().getModFileById(modId);
		String version = info == null || info.getMods().isEmpty() ? null : info.versionString();
		if (version == null || version.isBlank()) {
			return false;
		}
		ArtifactVersion currentVersion = new DefaultArtifactVersion(version);
		ArtifactVersion min, max;
		try {
			min = minVersion == null || minVersion.isBlank() ? null : new DefaultArtifactVersion(minVersion);
		} catch (Exception e) {
			throw new IllegalArgumentException("Invalid minimum version", e);
		}
		try {
			max = maxVersion == null || maxVersion.isBlank() ? null : new DefaultArtifactVersion(maxVersion);
		} catch (Exception e) {
			throw new IllegalArgumentException("Invalid maximum version", e);
		}
		if (min != null && max != null) {
			int cmp = min.compareTo(max);
			if (cmp > 0 || (cmp == 0 && !(minInclusive && maxInclusive))) {
				throw new IllegalArgumentException("Invalid version range: " + minVersion + " - " + maxVersion);
			}
		}
		return new Restriction(min, minInclusive, max, maxInclusive).containsVersion(currentVersion);
	}

	public static String versionToString(String modId) {
		IModFileInfo info = LoadingModList.get().getModFileById(modId);
		if (info == null || info.getMods().isEmpty()) {
			throw new IllegalArgumentException("Mod " + modId + " is not loaded.");
		}
		return info.versionString();
	}
}
