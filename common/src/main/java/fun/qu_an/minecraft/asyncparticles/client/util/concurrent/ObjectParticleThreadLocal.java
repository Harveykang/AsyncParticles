package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class ObjectParticleThreadLocal<T> extends ParticleThreadLocal<T> {
	private static final Object NULL_VALUE = new Object();
	private volatile ThreadLocal<T> fallback;
	@Nullable
	private final Supplier<? extends T> supplier;
	private T mainValue;

	ObjectParticleThreadLocal(BooleanSupplier isMainThread, @Nullable Supplier<? extends T> supplier) {
		super(isMainThread);
		this.supplier = supplier;
	}

	@Override
	public void setUnsafe(T value) {
		setWorkerValue((AsyncParticleWorkerThread) Thread.currentThread(), value);
	}

	private void setWorkerValue(AsyncParticleWorkerThread worker, T value) {
		worker.setThreadLocalValue(index, value == null && supplier != null ? NULL_VALUE : value);
	}

	@Override
	@SuppressWarnings("unchecked")
	public T getUnsafe() {
		AsyncParticleWorkerThread wt = (AsyncParticleWorkerThread) Thread.currentThread();
		T value = (T) wt.getThreadLocalValue(index);
		if (value == null && supplier != null) {
			T initial = supplier.get();
			wt.setThreadLocalValue(index, initial == null ? NULL_VALUE : initial);
			return initial;
		}
		return value == NULL_VALUE ? null : value;
	}

	@Override
	protected T getMain() {
		if (mainValue == null && supplier != null) {
			T initial = supplier.get();
			setMain(initial);
			return initial;
		}
		return mainValue == NULL_VALUE ? null : mainValue;
	}

	@SuppressWarnings("unchecked")
	private void setMain(T value) {
		mainValue = value == null && supplier != null ? (T) NULL_VALUE : value;
	}

	@Override
	public T get() {
		if (isMainThread.getAsBoolean()) {
			return getMain();
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread) {
			return getUnsafe();
		} else {
			return getFallback().get();
		}
	}

	private ThreadLocal<T> getFallback() {
		ThreadLocal<T> fallback = this.fallback;
		if (fallback == null) {
			synchronized (this) {
				fallback = this.fallback;
				if (fallback == null) {
					fallback = this.fallback = newFallbackThreadLocal();
				}
			}
		}
		return fallback;
	}

	private ThreadLocal<T> newFallbackThreadLocal() {
		return supplier == null ? new ThreadLocal<>() : ThreadLocal.withInitial(supplier);
	}

	@Override
	public void set(T value) {
		if (isMainThread.getAsBoolean()) {
			setMain(value);
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			setWorkerValue(worker, value);
		} else {
			getFallback().set(value);
		}
	}

	@Override
	public void remove() {
		if (isMainThread.getAsBoolean()) {
			mainValue = null;
		} else if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			worker.removeThreadLocalValue(index);
		} else {
			ThreadLocal<T> fallback = this.fallback;
			if (fallback != null) {
				fallback.remove();
			}
		}
	}
}
