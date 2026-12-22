package fun.qu_an.minecraft.asyncparticles.client.neoforge;

import fun.qu_an.minecraft.asyncparticles.client.Platform;
import fun.qu_an.minecraft.asyncparticles.client.compat.Mappings;
import fun.qu_an.minecraft.asyncparticles.client.compat.neoforge.MappingsImpl;
import fun.qu_an.minecraft.asyncparticles.client.compat.neoforge.ModListHelperImpl;
import fun.qu_an.minecraft.asyncparticles.client.core.neoforge.GameUtilImpl;
import net.minecraft.world.phys.AABB;

@SuppressWarnings("unused")
public class NeoForgePlatform implements Platform {
	private static final Mappings.IMappings mappings = new MappingsImpl();

	@Override
	public boolean isForge() {
		return true;
	}

	@Override
	public boolean isClient() {
		return ModListHelperImpl.isClient();
	}

	@Override
	public boolean isModLoaded(String modId) {
		return ModListHelperImpl.isModLoaded(modId);
	}

	@Override
	public boolean isForgeModLoaded(String modId) {
		return isModLoaded(modId);
	}

	@Override
	public boolean isFabricModLoaded(String modId) {
		return false;
	}

	@Override
	public boolean versionCheck(String modId, String minVersion, boolean minInclusive, String maxVersion, boolean maxInclusive) {
		return ModListHelperImpl.versionCheck(modId, minVersion, minInclusive, maxVersion, maxInclusive);
	}

	@Override
	public String versionToString(String modId) {
		return ModListHelperImpl.versionToString(modId);
	}

	@Override
	public boolean isDevelopmentEnvironment() {
		return ModListHelperImpl.isDevelopmentEnvironment();
	}

	@Override
	public AABB infinityAABB() {
		return GameUtilImpl.infinityAABB();
	}

	@Override
	public Mappings.IMappings getMappings() {
		return mappings;
	}
}
