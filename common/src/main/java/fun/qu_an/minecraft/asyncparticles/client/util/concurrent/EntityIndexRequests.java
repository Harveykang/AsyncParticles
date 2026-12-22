package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import net.minecraft.util.ClassInstanceMultiMap;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Collection;
import java.util.List;

/**
 * Batches particle workers' entity type index requests for the client thread.
 */
public final class EntityIndexRequests {
	static final PendingIndex[] NO_PENDING = new PendingIndex[0];
	private static final VarHandle PENDING_INDEXES;

	static {
		try {
			PENDING_INDEXES = MethodHandles.lookup().findVarHandle(SingleWriterClassCache.class, "pendingIndexes", PendingIndex[].class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private EntityIndexRequests() {
	}

	@SuppressWarnings("unchecked")
	public static <T> Collection<T> requestIndex(SingleWriterClassCache cache, Class<T> type, ClassInstanceMultiMap<?> entities) {
		List<T> view = null;
		PendingIndex request = null;
		PendingIndex[] updated = null;
		while (true) {
			PendingIndex[] current = cache.pendingIndexes;
			int length = current.length;
			int slot = length;
			for (int i = 0; i < length; i++) {
				PendingIndex pending = current[i];
				List<?> pendingView = pending.view;
				if (pendingView == null) {
					slot = i;
				} else if (pending.type == type) {
					return (List<T>) pendingView;
				}
			}
			if (request == null) {
				view = cache.getAllInstances().filteredView(type);
				request = new PendingIndex(type, view);
			}
			int requiredLength = Math.max(length, slot + 1);
			if (updated == null || updated.length != requiredLength) {
				updated = new PendingIndex[requiredLength];
			}
			if (length != 0) {
				System.arraycopy(current, 0, updated, 0, length);
			}
			updated[slot] = request;
			if (PENDING_INDEXES.compareAndSet(cache, current, updated)) {
				// NO_PENDING can recur after another worker's request has already been built.
				Collection<T> cached = cache.cachedReadView(type);
				if (cached != null) {
					request.view = null;
				}
				if (current == NO_PENDING) {
					if (cached != null && PENDING_INDEXES.compareAndSet(cache, updated, NO_PENDING)) {
						return cached;
					}
					enqueueIndexBuilds(cache, entities);
				}
				return cached != null ? cached : view;
			}
			Thread.yield();
		}
	}

	private static void enqueueIndexBuilds(SingleWriterClassCache cache, ClassInstanceMultiMap<?> entities) {
		ThreadUtil.enqueueClientTask(() -> buildPendingIndexes(cache, entities));
	}

	private static void buildPendingIndexes(SingleWriterClassCache cache, ClassInstanceMultiMap<?> entities) {
		PendingIndex[] batch = cache.pendingIndexes;
		int next = 0;
		try {
			while (next < batch.length) {
				PendingIndex request = batch[next++];
				if (request.view == null) {
					continue;
				}
				try {
					Class<?> type = request.type;
					if (cache.getOwnedEntry(type) == null) {
						entities.find(type);
					}
				} finally {
					request.view = null;
				}
			}
		} finally {
			// An unfinished batch or a newer array still needs a client task.
			if (next < batch.length || cache.pendingIndexes != batch || !PENDING_INDEXES.compareAndSet(cache, batch, NO_PENDING)) {
				enqueueIndexBuilds(cache, entities);
			}
		}
	}

	static final class PendingIndex {
		final Class<?> type;
		volatile List<?> view;

		PendingIndex(Class<?> type, List<?> view) {
			this.type = type;
			this.view = view;
		}
	}
}
