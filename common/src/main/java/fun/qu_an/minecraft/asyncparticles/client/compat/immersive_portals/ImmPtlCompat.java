package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;

public final class ImmPtlCompat {
	public static final ParticleThreadLocal<ClientLevel> SPAWN_LEVEL = ParticleThreadLocal.create(ThreadUtil::isOnMainThread);

	public static void clearParticles(ClientLevel level) {
		ThreadUtil.runOnClient(() -> {
			ParticleEngine engine = Minecraft.getInstance().particleEngine;
			((ParticleEngineAddon) engine).asyncparticles$removeParticleIf(p -> ((IEParticle) p).portal_getWorld() == level);
		});
	}

	public static int getLevelId(ClientLevel level) {
		return level == null ? 0 : ((ParticleView) level).asyncparticles$getLevelId();
	}

	public static void onParticleEngineClear() {
		SPAWN_LEVEL.remove();
	}

	public interface ParticleView {
		int asyncparticles$getLevelId();

		void asyncparticles$setParticleCameraPos(Vec3 pos);

		Vec3 asyncparticles$getParticleCameraPos(Vec3 original);
	}
}
