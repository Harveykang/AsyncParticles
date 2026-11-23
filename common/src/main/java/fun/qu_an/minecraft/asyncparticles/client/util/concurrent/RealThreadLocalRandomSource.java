package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * The predicate identifies one fixed owner thread for the lifetime of this source.
 * Each other thread has an independent random stream. Forks retain the predicate.
 */
public final class RealThreadLocalRandomSource extends SingleThreadedRandomSource {
	private static final long LEGACY_SEED_MASK = (1L << 48) - 1;
	private static final long UNIQUE_SEED_PER_THREAD = -1L;
	private final BooleanSupplier isOwnerThread;
	private final long initialSeed;
	private volatile RecyclableParticleThreadLocal<SingleThreadedRandomSource> otherThreads;

	public RealThreadLocalRandomSource() {
		this(ThreadUtil.currentThreadPredicate());
	}

	public RealThreadLocalRandomSource(long seed) {
		this(seed, ThreadUtil.currentThreadPredicate());
	}

	public RealThreadLocalRandomSource(BooleanSupplier isOwnerThread) {
		this(RandomSupport.generateUniqueSeed(), UNIQUE_SEED_PER_THREAD, isOwnerThread);
	}

	public RealThreadLocalRandomSource(long seed, BooleanSupplier isOwnerThread) {
		this(seed, seed & LEGACY_SEED_MASK, isOwnerThread);
	}

	private RealThreadLocalRandomSource(long ownerSeed, long initialSeed, BooleanSupplier isOwnerThread) {
		super(ownerSeed);
		this.isOwnerThread = Objects.requireNonNull(isOwnerThread);
		this.initialSeed = initialSeed;
	}

	private SingleThreadedRandomSource otherRandom() {
		RecyclableParticleThreadLocal<SingleThreadedRandomSource> local = otherThreads;
		if (local == null) {
			synchronized (this) {
				local = otherThreads;
				if (local == null) {
					long seed = initialSeed;
					otherThreads = local = RecyclableParticleThreadLocal.withInitial(isOwnerThread,
						() -> new SingleThreadedRandomSource(seed == UNIQUE_SEED_PER_THREAD ? RandomSupport.generateUniqueSeed() : seed));
				}
			}
		}
		return local.get();
	}

	@Override
	public RandomSource fork() {
		return new RealThreadLocalRandomSource(nextLong(), isOwnerThread);
	}

	@Override
	public PositionalRandomFactory forkPositional() {
		return new ThreadLocalPositionalRandomFactory(nextLong(), isOwnerThread);
	}

	@Override
	public void setSeed(long seed) {
		// The superclass calls this override before the predicate is initialized.
		if (isOwnerThread == null || isOwnerThread.getAsBoolean()) {
			super.setSeed(seed);
		} else {
			otherRandom().setSeed(seed);
		}
	}

	@Override
	public int next(int bits) {
		return isOwnerThread.getAsBoolean() ? super.next(bits) : otherRandom().next(bits);
	}

	@Override
	public int nextInt(int bound) {
		return isOwnerThread.getAsBoolean() ? super.nextInt(bound) : otherRandom().nextInt(bound);
	}

	@Override
	public long nextLong() {
		return isOwnerThread.getAsBoolean() ? super.nextLong() : otherRandom().nextLong();
	}

	@Override
	public double nextDouble() {
		return isOwnerThread.getAsBoolean() ? super.nextDouble() : otherRandom().nextDouble();
	}

	@Override
	public double nextGaussian() {
		return isOwnerThread.getAsBoolean() ? super.nextGaussian() : otherRandom().nextGaussian();
	}

	@Override
	public double triangle(double mode, double deviation) {
		return isOwnerThread.getAsBoolean() ? super.triangle(mode, deviation) : otherRandom().triangle(mode, deviation);
	}

	@Override
	public void consumeCount(int count) {
		if (isOwnerThread.getAsBoolean()) {
			super.consumeCount(count);
		} else {
			otherRandom().consumeCount(count);
		}
	}

	private record ThreadLocalPositionalRandomFactory(long seed, BooleanSupplier isOwnerThread) implements PositionalRandomFactory {
		@Override
		public RandomSource fromHashOf(String name) {
			return new RealThreadLocalRandomSource((long) name.hashCode() ^ seed, isOwnerThread);
		}

		@Override
		public RandomSource fromSeed(long seed) {
			return new RealThreadLocalRandomSource(seed, isOwnerThread);
		}

		@Override
		public RandomSource at(int x, int y, int z) {
			return new RealThreadLocalRandomSource(Mth.getSeed(x, y, z) ^ seed, isOwnerThread);
		}

		@Override
		public void parityConfigString(StringBuilder builder) {
			builder.append("ThreadLocalPositionalRandomFactory{").append(seed).append('}');
		}
	}
}
