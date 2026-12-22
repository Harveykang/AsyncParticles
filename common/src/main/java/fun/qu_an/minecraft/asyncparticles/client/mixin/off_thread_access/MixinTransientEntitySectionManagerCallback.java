package fun.qu_an.minecraft.asyncparticles.client.mixin.off_thread_access;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.entity.TransientEntitySectionManager$Callback")
public abstract class MixinTransientEntitySectionManagerCallback implements EntityInLevelCallback {
	@Unique
	private boolean asyncparticles$detached;

	@Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
	private void deferSectionChange(CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			// Replay the entire transfer using the entity's current position.
			asyncparticles$defer(this::onMove);
			ci.cancel();
		}
	}

	@Inject(method = "onRemove", at = @At("HEAD"), cancellable = true)
	private void deferRemoval(Entity.RemovalReason reason, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			asyncparticles$defer(() -> onRemove(reason));
			ci.cancel();
		}
	}

	@Inject(method = "onRemove", at = @At("RETURN"))
	private void markDetached(Entity.RemovalReason reason, CallbackInfo ci) {
		asyncparticles$detached = true;
	}

	@Unique
	private void asyncparticles$defer(Runnable update) {
		ThreadUtil.enqueueClientTask(() -> {
			// The client may have removed or re-registered the entity before draining the queue.
			if (!asyncparticles$detached) {
				update.run();
			}
		});
		Diagnostic.onWorkerEntityLifecycle();
	}
}
