package fun.qu_an.minecraft.asyncparticles.client.mixin.compat.immersive_portals;

import fun.qu_an.minecraft.asyncparticles.client.compat.immersive_portals.ImmPtlCompat;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.AsyncTickBehavior;
import fun.qu_an.minecraft.asyncparticles.client.core.particle.tick.LevelBundle;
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
public class MixinClientLevel implements ImmPtlCompat.RemoteView {
	@Unique
	private static final AtomicInteger asyncparticles$NEXT_LEVEL_ID = new AtomicInteger();
	@Unique
	private final int asyncparticles$levelId = asyncparticles$NEXT_LEVEL_ID.incrementAndGet();
	@Unique
	private volatile Vec3 asyncparticles$remoteCameraPos;

	@Override
	public int asyncparticles$getLevelId() {
		return asyncparticles$levelId;
	}

	@Override
	public void asyncparticles$setRemoteCameraPos(Vec3 pos) {
		asyncparticles$remoteCameraPos = pos;
	}

	@Override
	public Vec3 asyncparticles$getParticleCameraPos(Vec3 original) {
		Vec3 pos = asyncparticles$remoteCameraPos;
		if (pos == null) {
			return original;
		}
		LevelBundle batch = ThreadUtil.isOnParticleThread() ? AsyncTickBehavior.getInstance().getLevelBundle() : null;
		ClientLevel level = batch == null ? Minecraft.getInstance().level : batch.level();
		return (Object) this == level ? original : pos;
	}

	@Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
	private void skipFrozenRemoteTick(CallbackInfo ci) {
		// Skip remote animation ticks while frozen.
		if (ClientWorldLoader.isClientRemoteTicking && !((ClientLevel) (Object) this).tickRateManager().runsNormally()) {
			ci.cancel();
		}
	}
}
