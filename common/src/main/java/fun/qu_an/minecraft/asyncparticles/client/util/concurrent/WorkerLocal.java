package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import org.jetbrains.annotations.Nullable;

import java.lang.ref.Reference;

/**
 * Stores a separate value on each particle worker. Access from other threads throws
 * {@link IllegalStateException}. Stored values must not retain this local.
 */
public final class WorkerLocal<T> {
	private final Cleanup cleanup = new Cleanup();

	public WorkerLocal() {
		AsyncParticleWorkerThread.registerThreadLocalCleanup(this, cleanup);
	}

	@Nullable
	@SuppressWarnings("unchecked")
	public T get() {
		AsyncParticleWorkerThread worker = currentWorker();
		try {
			int index = cleanup.index;
			return index < 0 ? null : (T) worker.getThreadLocalValue(index);
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	public void set(@Nullable T value) {
		AsyncParticleWorkerThread worker = currentWorker();
		try {
			int index = cleanup.index;
			if (index < 0) {
				index = cleanup.allocateIndex();
			}
			worker.setThreadLocalValue(index, value);
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	public void remove() {
		AsyncParticleWorkerThread worker = currentWorker();
		try {
			int index = cleanup.index;
			if (index >= 0) {
				worker.removeThreadLocalValue(index);
			}
		} finally {
			Reference.reachabilityFence(this);
		}
	}

	private static AsyncParticleWorkerThread currentWorker() {
		if (Thread.currentThread() instanceof AsyncParticleWorkerThread worker) {
			return worker;
		}
		throw new IllegalStateException("WorkerLocal requires a particle worker thread");
	}

	private static final class Cleanup implements Runnable {
		private volatile int index = -1;

		private synchronized int allocateIndex() {
			int currentIndex = index;
			if (currentIndex < 0) {
				index = currentIndex = AsyncParticleWorkerThread.SlotIndices.allocateObject();
			}
			return currentIndex;
		}

		@Override
		public void run() {
			int currentIndex = index;
			if (currentIndex >= 0) {
				AsyncParticleWorkerThread.SlotIndices.releaseObject(currentIndex);
			}
		}
	}
}
