package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;
import it.unimi.dsi.fastutil.objects.ObjectArrays;

import java.lang.ref.Cleaner;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;

public class AsyncParticleWorkerThread extends ForkJoinWorkerThread {
	private static final Set<AsyncParticleWorkerThread> WORKERS = Collections.newSetFromMap(new WeakHashMap<>());
	private final Object dataLock = new Object();
	private Object[] data = new Object[4];
	private int[] intSlots = IntArrays.EMPTY_ARRAY;

	protected AsyncParticleWorkerThread(ForkJoinPool pool) {
		super(pool);
		synchronized (WORKERS) {
			WORKERS.add(this);
		}
	}

	static void registerThreadLocalCleanup(Object owner, Runnable cleanup) {
		ThreadLocalCleaner.INSTANCE.register(owner, cleanup);
	}

	int getIntSlot(int index) {
		return index < intSlots.length ? intSlots[index] : 0;
	}

	void setIntSlot(int index, int value) {
		if (index >= intSlots.length) {
			if (value == 0) {
				return;
			}
			intSlots = Arrays.copyOf(intSlots, HashCommon.nextPowerOfTwo(index + 1));
		}
		intSlots[index] = value;
	}

	Object getThreadLocalValue(int index) {
		return index < data.length ? data[index] : null;
	}

	void setThreadLocalValue(int index, Object value) {
		ensureIndex(index);
		data[index] = value;
	}

	private void ensureIndex(int index) {
		if (index >= data.length) {
			synchronized (dataLock) {
				if (index >= data.length) {
					data = Arrays.copyOf(data, HashCommon.nextPowerOfTwo(index + 1));
				}
			}
		}
	}

	void removeThreadLocalValue(int index) {
		if (index < data.length) {
			data[index] = null;
		}
	}

	private void clearThreadLocalValue(int index) {
		synchronized (dataLock) {
			removeThreadLocalValue(index);
		}
	}

	@Override
	protected void onTermination(Throwable exception) {
		try {
			synchronized (WORKERS) {
				WORKERS.remove(this);
				data = ObjectArrays.EMPTY_ARRAY;
				intSlots = IntArrays.EMPTY_ARRAY;
			}
		} finally {
			super.onTermination(exception);
		}
	}

	static final class SlotIndices {
		private static final IntHeapPriorityQueue FREE_OBJECT_INDICES = new IntHeapPriorityQueue();
		private static final AtomicInteger NEXT_INT_INDEX = new AtomicInteger();
		private static int nextObjectIndex;

		private SlotIndices() {}

		static int allocateObject() {
			synchronized (WORKERS) {
				return FREE_OBJECT_INDICES.isEmpty() ? nextObjectIndex++ : FREE_OBJECT_INDICES.dequeueInt();
			}
		}

		static void releaseObject(int index) {
			synchronized (WORKERS) {
				for (AsyncParticleWorkerThread worker : WORKERS) {
					worker.clearThreadLocalValue(index);
				}
				FREE_OBJECT_INDICES.enqueue(index);
			}
		}

		static int allocateInt() {
			return NEXT_INT_INDEX.getAndIncrement();
		}
	}

	private static final class ThreadLocalCleaner {
		private static final Cleaner INSTANCE = Cleaner.create();
	}
}
