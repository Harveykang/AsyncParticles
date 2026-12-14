package fun.qu_an.minecraft.asyncparticles.client.compat.polytone;

import fun.qu_an.minecraft.asyncparticles.client.config.ConfigHelper;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.mehvahdjukaar.polytone.particle.CustomParticleType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class PolytoneCompat {
	public static final ParticleThreadLocal<BlockState> SPAWN_STATE = ParticleThreadLocal.withInitial(
		ThreadUtil::isOnMainThread, () -> Blocks.AIR.defaultBlockState());

	public static void deferToMain(Runnable action) {
		ClientLevel level = Minecraft.getInstance().level;
		ThreadUtil.enqueueClientTask(() -> {
			if (LevelBundle.isLevelAvailable(level)) {
				action.run();
			}
		});
	}

	public static void onParticleEngineClear() {
		SPAWN_STATE.set(Blocks.AIR.defaultBlockState());
	}

	public static boolean shouldSync(Particle particle) {
		if (!PolytoneEarlyCompat.AVAILABLE) {
			return particle instanceof CustomParticleType.Instance;
		}
		// FIXME: Spawn and async tick can overwrite variables in the same Polytone expression.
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
