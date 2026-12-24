package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;

import java.util.concurrent.atomic.AtomicInteger;

@Mixin(ClientLevel.class)
public class MixinClientLevel implements ImmPtlCompat.ParticleView {
	@Unique
	private static final AtomicInteger asyncparticles$NEXT_LEVEL_ID = new AtomicInteger();
	@Unique
	private final int asyncparticles$levelId = asyncparticles$NEXT_LEVEL_ID.incrementAndGet();
	@Unique
	private Vec3 asyncparticles$particleCameraPos;

	@Override
	public int asyncparticles$getLevelId() {
		return asyncparticles$levelId;
	}

	@Override
	public void asyncparticles$setParticleCameraPos(Vec3 pos) {
		asyncparticles$particleCameraPos = pos;
	}

	@Override
	public Vec3 asyncparticles$getParticleCameraPos(Vec3 original) {
		Vec3 pos = asyncparticles$particleCameraPos;
		if (pos == null) {
			return original;
		}
		if (ThreadUtil.isOnParticleThread()) {
			return pos;
		}
		return (Object) this == Minecraft.getInstance().level ? original : pos;
	}

	@Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
	private void skipFrozenRemoteTick(CallbackInfo ci) {
		// Skip remote animation ticks while frozen.
		if (ClientWorldLoader.isClientRemoteTicking && !((ClientLevel) (Object) this).tickRateManager().runsNormally()) {
			ci.cancel();
		}
	}
}
