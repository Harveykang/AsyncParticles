package fun.qu_an.minecraft.asyncparticles.client.mixin.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.addon.GpuParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.LightCachedParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.addon.ParticleAddon;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.*;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

@Mixin(Particle.class)
public abstract class MixinParticle implements ParticleAddon, GpuParticleAddon, LightCachedParticleAddon {
	@Unique
	private static final VarHandle asyncparticles$TICKED = asyncparticles$findTicked();

	@Unique
	private static VarHandle asyncparticles$findTicked() {
		try {
			return MethodHandles.lookup().findVarHandle(Particle.class, "asyncparticles$ticked", boolean.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@Shadow
	public abstract void remove();

	@Shadow
	public double x;
	@Shadow
	public double y;
	@Shadow
	public double z;
	@Shadow
	@Final
	public ClientLevel level;
	@Unique
	private volatile boolean asyncparticles$ticked = true; // always true at first tick
	@Unique
	private boolean asyncparticles$enableLightCache = false;

	@Shadow
	protected double xd;

	@Shadow
	protected double yd;

	@Shadow
	protected double zd;

	@Shadow
	public abstract AABB getBoundingBox();

	@Shadow
	public float bbWidth;

	@Shadow
	public float bbHeight;

	@Shadow
	public abstract int getLightColor(float partialTick);

	@Override
	public void asyncparticles$setTicked() {
		asyncparticles$writeTicked(true);
	}

	@Override
	public void asyncparticles$resetTicked() {
		asyncparticles$writeTicked(false);
	}

	@Unique
	private void asyncparticles$writeTicked(boolean ticked) {
		// Avoid C2's DMB ISH on AArch64. https://bugs.openjdk.org/browse/JDK-8384941
		if (ThreadUtil.AARCH64) {
			this.asyncparticles$ticked = ticked;
		} else {
			asyncparticles$TICKED.setRelease((Particle) (Object) this, ticked);
		}
	}

	@Override
	public boolean asyncparticles$isTicked() {
		// AArch64 C2 can schedule direct loads earlier.
		return ThreadUtil.AARCH64
			? asyncparticles$ticked
			: (boolean) asyncparticles$TICKED.getAcquire((Particle) (Object) this);
	}

	@Override
	public void asyncparticles$enableLightCache(boolean b) {
		asyncparticles$enableLightCache = b;
	}

	public boolean asyncparticles$isEnabledLightCache() {
		return asyncparticles$enableLightCache;
	}

}
