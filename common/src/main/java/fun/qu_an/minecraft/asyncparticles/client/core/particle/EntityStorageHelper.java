package fun.qu_an.minecraft.asyncparticles.client.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;

public class EntityStorageHelper {
	public static boolean isReadBlocked() {
		if (!ThreadUtil.isOnParticleThread()) {
			return false;
		}
		Diagnostic.illegalEntityStorageAccess();
		return true;
	}

	public static boolean isBeWriteApproved() {
		if (!ThreadUtil.isOnParticleThread()) {
			return true;
		}
		Diagnostic.illegalBlockEntityStorageAccess();
		return false;
	}
}
