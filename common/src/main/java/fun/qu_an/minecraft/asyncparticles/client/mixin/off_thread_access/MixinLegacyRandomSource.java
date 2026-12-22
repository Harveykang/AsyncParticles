package fun.qu_an.minecraft.asyncparticles.client.mixin.off_thread_access;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicLong;

@Mixin(LegacyRandomSource.class)
public class MixinLegacyRandomSource {
	@Shadow
	@Final
	private AtomicLong seed;

	@Shadow
	@Final
	private MarsagliaPolarGaussian gaussianSource;

	@Inject(method = "setSeed", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ThreadingDetector;makeThreadingException(Ljava/lang/String;Ljava/lang/Thread;)Lnet/minecraft/ReportedException;"),
		cancellable = true)
	public void safeify(long seed, CallbackInfo ci) {
		if (ThreadUtil.isOnMainThread()) {
			this.seed.set((seed ^ 25214903917L) & 281474976710655L);
			this.gaussianSource.reset();
		} else if (!ThreadUtil.isOnParticleThread()) {
			return;
		} else {
			Diagnostic.onWorkerLegacyRandomAccess();
		}
		ci.cancel();
	}

	@Inject(method = "next", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ThreadingDetector;makeThreadingException(Ljava/lang/String;Ljava/lang/Thread;)Lnet/minecraft/ReportedException;"),
		cancellable = true)
	public void safeify(int size, CallbackInfoReturnable<Integer> cir) {
		if (!ThreadUtil.isOnMainThread()) {
			if (!ThreadUtil.isOnParticleThread()) {
				return;
			}
			Diagnostic.onWorkerLegacyRandomAccess();
		}
		long nextSeed = this.seed.updateAndGet(prev -> (prev * 25214903917L + 11L) & 281474976710655L);
		cir.setReturnValue((int) (nextSeed >>> (48 - size)));
	}
}
