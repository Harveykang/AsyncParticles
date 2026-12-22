package fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleEngineAddon;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormEarlyCompat;
import fun.qu_an.minecraft.asyncparticles.client.compat.particlestorm.ParticleStormParticle;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.util.ExceptionUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.mixin.client.particle.IEParticle;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class ImmPtlCompat {
	public static final ParticleThreadLocal<ClientLevel> SPAWN_LEVEL = ParticleThreadLocal.create(ThreadUtil::isOnMainThread);
	private static final MethodHandle INTERPOLATED_FILTER = findInterpolatedFilter();

	private static MethodHandle findInterpolatedFilter() {
		try {
			return MethodHandles.publicLookup().findStatic(RenderStates.class, "shouldRenderParticle",
				MethodType.methodType(boolean.class, Particle.class, float.class));
		} catch (ReflectiveOperationException ignored) {
			return null;
		}
	}

	static double particleClipThreshold() {
		if (INTERPOLATED_FILTER == null) {
			return 0.5;
		}
		return IPGlobal.enableClippingMechanism ? -0.5 : 0.0;
	}

	public static boolean shouldExtractParticle(Particle particle, float partialTick) {
		boolean portal = PortalRendering.isRendering();
		Vector3f pos = portal && ParticleStormEarlyCompat.SUPPORTED && particle instanceof ParticleStormParticle storm
			? storm.asyncparticles$getLocalSpaceRenderPosition() : null;

		if (INTERPOLATED_FILTER != null && pos == null) {
			try {
				return (boolean) INTERPOLATED_FILTER.invokeExact(particle, partialTick);
			} catch (Throwable t) {
				throw ExceptionUtil.toThrowDirectly(t);
			}
		}

		if (((IEParticle) particle).portal_getWorld() != Minecraft.getInstance().level) {
			return false;
		}

		return !portal || PortalRendering.getRenderingPortal().isOnDestinationSide(
			pos == null ? particle.getBoundingBox().getCenter() : new Vec3(pos), particleClipThreshold());
	}

	public static void clearParticles(ClientLevel level) {
		ThreadUtil.runOnClient(() -> {
			AsyncTickBehavior.getInstance().awaitParticleTasks();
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
	}
}
