package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class BusyWaitEvictingQueue<E> extends IterationSafeEvictingQueue<E> {
	private final SpinLock lock = new ReentrantSpinLock();

	public BusyWaitEvictingQueue(int initialCapacity, int maxCapacity) {
		super(initialCapacity, maxCapacity);
	}

	public BusyWaitEvictingQueue(int initialCapacity, int maxCapacity, Consumer<E> onEvict) {
		super(initialCapacity, maxCapacity, onEvict);
	}

	public static <E> BusyWaitEvictingQueue<E> newInstance(int initialCapacity, int maxCapacity) {
		return new BusyWaitEvictingQueue<>(Math.min(initialCapacity, maxCapacity), maxCapacity);
	}

	public static <E> BusyWaitEvictingQueue<E> newInstance(int initialCapacity, int maxCapacity, Consumer<E> onEvict) {
		return new BusyWaitEvictingQueue<>(Math.min(initialCapacity, maxCapacity), maxCapacity, onEvict);
	}

	@Override
	public <T> T @NotNull [] toArray(T[] target) {
		return lock.wrap(() -> super.toArray(target));
	}

	@Override
	public @NotNull Iterator<E> iterator() {
		return new QueueIterator() {
			@Override
			public void remove() {
				lock.wrap(super::remove);
			}
		};
	}

	@Override
	public boolean remove(Object o) {
		return lock.wrap(() -> super.remove(o));
	}

	@Override
	public boolean addAll(@NotNull Collection<? extends E> c) {
		if (c.isEmpty()) {
			return false;
		}
		lock.lock();
		try {
			c.forEach(super::offer);
			return true;
		} finally {
			lock.unlock();
		}
	}

	@Override
	public boolean removeIf(@NotNull Predicate<? super E> filter) {
		return lock.wrap(() -> super.removeIf(filter));
	}

	@Override
	public void parallelRemoveIf(@NotNull Predicate<? super E> filter, boolean parallelEvicting, int threads, ExecutorService executor) {
		removeIf(filter);
	}

	@Override
	public void clear() {
		lock.wrap(super::clear);
	}

	@Override
	public boolean offer(E e) {
		return lock.wrap(() -> super.offer(e));
	}

	public SpinLock.Guard lock() {
		return lock.sugar();
	}

	@Override
	public E poll() {
		return lock.wrap(super::poll);
	}

	public E pollNoLock() {
		return super.poll();
	}
}
