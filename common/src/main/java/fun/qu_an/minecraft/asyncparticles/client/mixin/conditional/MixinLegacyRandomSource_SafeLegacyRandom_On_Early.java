package fun.qu_an.minecraft.asyncparticles.client.mixin.conditional;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fun.qu_an.minecraft.asyncparticles.client.addon.LegacyRandomSourceAddon;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ParticleThreadLocal;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.WeakHashMap;

@Mixin(value = LegacyRandomSource.class, priority = 500)
public class MixinLegacyRandomSource_SafeLegacyRandom_On_Early implements LegacyRandomSourceAddon {
	@Unique
	private static final ParticleThreadLocal<Map<LegacyRandomSource, SingleThreadedRandomSource>> asyncparticles$workerRandoms =
		ParticleThreadLocal.withInitial(ThreadUtil::isOnMainThread, WeakHashMap::new);

	@Unique
	private long asyncparticles$workerSeed;

	@Override
	public void asyncparticles$initWorkerSeed(long seed) {
		asyncparticles$workerSeed = seed | Long.MIN_VALUE;
	}

	@Unique
	@Nullable
	private SingleThreadedRandomSource asyncparticles$getWorkerRandom() {
		if (asyncparticles$workerSeed == 0) {
			return null;
		}
		LegacyRandomSource source = (LegacyRandomSource) (Object) this;
		Map<LegacyRandomSource, SingleThreadedRandomSource> randoms = asyncparticles$workerRandoms.getUnsafe();
		SingleThreadedRandomSource random = randoms.get(source);
		if (random == null) {
			random = new SingleThreadedRandomSource(asyncparticles$workerSeed);
			randoms.put(source, random);
		}
		return random;
	}

	@Inject(method = "setSeed", at = @At("HEAD"), cancellable = true)
	private void setWorkerSeed(long seed, CallbackInfo ci) {
		if (ThreadUtil.isOnParticleThread()) {
			SingleThreadedRandomSource random = asyncparticles$getWorkerRandom();
			if (random != null) {
				random.setSeed(seed);
				ci.cancel();
			}
		}
	}

	@WrapMethod(method = "next")
	private int nextOnWorker(int bits, Operation<Integer> original) {
		if (ThreadUtil.isOnParticleThread()) {
			SingleThreadedRandomSource random = asyncparticles$getWorkerRandom();
			if (random != null) {
				return random.next(bits);
			}
		}
		return original.call(bits);
	}

	@WrapMethod(method = "nextGaussian")
	private double nextGaussianOnWorker(Operation<Double> original) {
		if (ThreadUtil.isOnParticleThread()) {
			SingleThreadedRandomSource random = asyncparticles$getWorkerRandom();
			if (random != null) {
				return random.nextGaussian();
			}
		}
		return original.call();
	}
}
