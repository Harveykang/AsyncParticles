package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.polytone.AccessorPolytoneAsyncParticles;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.content.particle.custom.CustomParticleInstance;
import net.mehvahdjukaar.polytone.content.particle.custom.PolytoneAsyncParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class PolytoneCompat {
	@SuppressWarnings("Convert2MethodRef")
	public static final ParticleThreadLocal<BlockState> SPAWN_STATE = ParticleThreadLocal.withInitial(
		ThreadUtil::isOnMainThread, () -> Blocks.AIR.defaultBlockState());
	private static Frustum particleFrustum;

	public static void updateFrustum(Minecraft mc) {
		Camera camera = mc.gameRenderer.getMainCamera();
		if (!ConfigHelper.isPolytoneGpuRendering() || !camera.isInitialized() || mc.player == null || camera.entity() != mc.player) {
			particleFrustum = null;
			return;
		}
		if (particleFrustum == null) {
			particleFrustum = new Frustum(camera.getCullFrustum());
		} else {
			particleFrustum.set(camera.getCullFrustum());
		}
		particleFrustum.offset(-3f);
	}

	public static void notifyInFrustum(Particle particle) {
		if (particleFrustum != null && particle instanceof CustomParticleInstance custom) {
			custom.notifyInFrustum(particleFrustum.isVisible(custom.getBoundingBox()));
		}
	}

	public static void awaitTicks() {
		PolytoneAsyncParticles.awaitTicks();
	}

	public static void deferToMain(Runnable action) {
		ClientLevel level = Minecraft.getInstance().level;
		ThreadUtil.enqueueClientTask(() -> {
			if (LevelBundle.isLevelAvailable(level)) {
				action.run();
			}
		});
	}

	public static void onParticleEngineClear() {
		if (PolytoneEarlyCompat.AVAILABLE) {
			PolytoneAsyncParticles.awaitTicks();
			AccessorPolytoneAsyncParticles.getPENDING().clear();
		}
		SPAWN_STATE.set(Blocks.AIR.defaultBlockState());
		particleFrustum = null;
	}

	public static boolean shouldSync(Particle particle) {
		return particle instanceof PolytoneParticleAddon polytone
			&& (!ConfigHelper.isPolytoneAsyncTick()
			|| (ConfigHelper.isPolytoneGpuOnlyAsyncTick() && !polytone.asyncparticles$canRenderFast()));
	}

	public static boolean shouldLock(PolytoneParticleAddon particle) {
		return ConfigHelper.isPolytoneAsyncTick()
			&& (!ConfigHelper.isPolytoneGpuRendering()
			|| (!ConfigHelper.isPolytoneGpuOnlyAsyncTick() && !particle.asyncparticles$canRenderFast()));
	}
}
