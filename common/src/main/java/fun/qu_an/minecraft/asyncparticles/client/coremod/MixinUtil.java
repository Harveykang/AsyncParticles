package fun.qu_an.minecraft.asyncparticles.client.coremod;

import fun.qu_an.minecraft.asyncparticles.client.compat.ModListHelper;

public class MixinUtil {
	public static String getRefMapperName(String className, String refMapper) {
		if (ModListHelper.isDevelopmentEnvironment()) {
			return null;
		}
		if (className.startsWith("forge")) {
			return "forge-" + refMapper;
		}
		if (className.startsWith("fabric")) {
			return "fabric-" + refMapper;
		}
		return refMapper;
	}
}
