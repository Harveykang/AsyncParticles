package fun.qu_an.minecraft.asyncparticles.client;

import fun.qu_an.minecraft.asyncparticles.client.compat.Mappings;
import net.minecraft.world.phys.AABB;

public interface Platform {
	Platform PLATFORM = createPlatform();

	private static Platform createPlatform() {
		try {
			String platform = Platform.class.getClassLoader().getResource("net/neoforged/neoforge/common/NeoForge.class") != null
				? "fun.qu_an.minecraft.asyncparticles.client.neoforge.NeoForgePlatform"
				: "fun.qu_an.minecraft.asyncparticles.client.fabric.FabricPlatform";
			return (Platform) Class.forName(platform).getDeclaredConstructor().newInstance();
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	boolean isForge();

	boolean isClient();

	boolean isModLoaded(String modId);

	boolean isForgeModLoaded(String modId);

	boolean isFabricModLoaded(String modId);

	default boolean versionCheck(String modId, String minInclusive, String maxExclusive) {
		return versionCheck(modId, minInclusive, true, maxExclusive, false);
	}

	boolean versionCheck(String modId, String minVersion, boolean minInclusive, String maxVersion, boolean maxInclusive);

	String versionToString(String modId);

	boolean isDevelopmentEnvironment();

	AABB infinityAABB();

	Mappings.IMappings getMappings();
}
