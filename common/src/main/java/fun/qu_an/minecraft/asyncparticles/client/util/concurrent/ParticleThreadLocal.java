package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.AsyncParticleWorkerThread.SlotIndices;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A thread local with a permanent worker slot, intended for long-lived values.
 * A custom main-thread predicate may identify only one thread during this local's lifetime.
 */
public abstract class ParticleThreadLocal<T> {
	protected final BooleanSupplier isMainThread;
	protected final int index;

	protected ParticleThreadLocal(BooleanSupplier isMainThread) {
		this(isMainThread, false);
	}

	ParticleThreadLocal(BooleanSupplier isMainThread, boolean intSlot) {
		this.isMainThread = Objects.requireNonNull(isMainThread);
		this.index = intSlot ? SlotIndices.allocateInt() : SlotIndices.allocateObject();
	}

	public static <S> ParticleThreadLocal<S> create() {
		return create(ThreadUtil.currentThreadPredicate());
	}

	public static <S> ParticleThreadLocal<S> create(BooleanSupplier isMainThread) {
		return new ObjectParticleThreadLocal<>(isMainThread, null);
	}

	public static <S> ParticleThreadLocal<S> withInitial(Supplier<? extends S> supplier) {
		return withInitial(ThreadUtil.currentThreadPredicate(), supplier);
	}

	public static <S> ParticleThreadLocal<S> withInitial(BooleanSupplier isMainThread, Supplier<? extends S> supplier) {
		return new ObjectParticleThreadLocal<>(isMainThread, Objects.requireNonNull(supplier));
	}

	protected abstract T getMain();

	public abstract T getUnsafe();

	public abstract void setUnsafe(T value);

	public abstract T get();

	public abstract void set(T value);

	public abstract void remove();

	public final T getSafe(T orElse) {
		if (isMainThread.getAsBoolean()) {
			return getMain();
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread) {
			return getUnsafe();
		}
		return orElse;
	}

	public final T getSafe(Supplier<T> orElse) {
		if (isMainThread.getAsBoolean()) {
			return getMain();
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread) {
			return getUnsafe();
		}
		return orElse.get();
	}
}
