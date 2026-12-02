package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import java.lang.ref.Reference;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Values stored in non-main-thread slots must not directly or indirectly strongly reference this instance.
 * Otherwise, the slots cannot be automatically reclaimed.
 */
public final class RecyclableParticleThreadLocal<T> {
	private static final Object NULL_VALUE = new Object();
	private final Supplier<? extends T> supplier;
	private final BooleanSupplier isMainThread;
	private final int index;
	private final Cleanup cleanup;
	private volatile ThreadLocal<FallbackCell<T>> fallback;
	private Object mainValue;

	public RecyclableParticleThreadLocal() {
		this(() -> null);
	}

	private RecyclableParticleThreadLocal(Supplier<? extends T> supplier) {
		this(ThreadUtil.currentThreadPredicate(), supplier);
	}

	private RecyclableParticleThreadLocal(BooleanSupplier isMainThread, Supplier<? extends T> supplier) {
		this.supplier = Objects.requireNonNull(supplier);
		this.isMainThread = isMainThread;
		this.index = AsyncParticleWorkerThread.SlotIndices.allocateObject();
		this.cleanup = new Cleanup(index);
		AsyncParticleWorkerThread.registerThreadLocalCleanup(this, cleanup);
	}

	public static <S> RecyclableParticleThreadLocal<S> withInitial(Supplier<? extends S> supplier) {
		return new RecyclableParticleThreadLocal<>(supplier);
	}

	/**
	 * The predicate must identify the same main thread for the lifetime of this variable.
	 */
	public static <S> RecyclableParticleThreadLocal<S> withInitial(BooleanSupplier isMainThread, Supplier<? extends S> supplier) {
		return new RecyclableParticleThreadLocal<>(Objects.requireNonNull(isMainThread), supplier);
	}

	public T get() {
		if (usesMainValue()) {
			return getMainValue();
		}
		try {
			Thread thread = Thread.currentThread();
			if (thread instanceof AsyncParticleWorkerThread worker) {
				Object value = worker.getThreadLocalValue(index);
				if (value != null) {
					return unpack(value);
				}
			}
			return getSlow(thread);
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	private T getMainValue() {
		Object value = mainValue;
		if (value != null) {
			return unpack(value);
		}
		T value1 = supplier.get();
		mainValue = pack(value1);
		return value1;
	}

	private T getSlow(Thread thread) {
		if (thread instanceof AsyncParticleWorkerThread worker) {
			T value1 = supplier.get();
			Object value = pack(value1);
			worker.setThreadLocalValue(index, value);
			return value1;
		}
		ThreadLocal<FallbackCell<T>> local = getFallback();
		FallbackCell<T> cell = local.get();
		if (cell == null) {
			cell = newFallbackCell(supplier.get());
			local.set(cell);
		}
		return cell.value;
	}

	public void set(T value) {
		if (usesMainValue()) {
			mainValue = pack(value);
			return;
		}
		try {
			if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
				worker.setThreadLocalValue(index, pack(value));
			} else {
				ThreadLocal<FallbackCell<T>> local = getFallback();
				FallbackCell<T> cell = local.get();
				if (cell == null) {
					local.set(newFallbackCell(value));
				} else {
					cell.value = value;
				}
			}
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	public void remove() {
		if (usesMainValue()) {
			mainValue = null;
			return;
		}
		try {
			if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
				worker.removeThreadLocalValue(index);
			} else {
				ThreadLocal<FallbackCell<T>> local = fallback;
				if (local != null) {
					local.remove();
				}
			}
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	private boolean usesMainValue() {
		return isMainThread.getAsBoolean();
	}

	private static Object pack(Object value) {
		return value == null ? NULL_VALUE : value;
	}

	@SuppressWarnings("unchecked")
	private T unpack(Object value) {
		return value == NULL_VALUE ? null : (T) value;
	}

	private ThreadLocal<FallbackCell<T>> getFallback() {
		ThreadLocal<FallbackCell<T>> local = fallback;
		if (local == null) {
			synchronized (this) {
				local = fallback;
				if (local == null) {
					fallback = local = new ThreadLocal<>();
				}
			}
		}
		return local;
	}

	private FallbackCell<T> newFallbackCell(T value) {
		FallbackCell<T> cell = new FallbackCell<>(value);
		cleanup.registerFallback(cell);
		return cell;
	}

	private static final class FallbackCell<V> {
		private volatile V value;

		private FallbackCell(V value) {
			this.value = value;
		}
	}

	private static final class Cleanup implements Runnable {
		private final int index;
		private Set<FallbackCell<?>> fallbackCells;

		private Cleanup(int index) {
			this.index = index;
		}

		private synchronized void registerFallback(FallbackCell<?> cell) {
			if (fallbackCells == null) {
				fallbackCells = Collections.newSetFromMap(new WeakHashMap<>());
			}
			fallbackCells.add(cell);
		}

		@Override
		public synchronized void run() {
			if (fallbackCells != null) {
				for (FallbackCell<?> cell : fallbackCells) {
					cell.value = null;
				}
				fallbackCells.clear();
			}
			AsyncParticleWorkerThread.SlotIndices.releaseObject(index);
		}
	}
}
