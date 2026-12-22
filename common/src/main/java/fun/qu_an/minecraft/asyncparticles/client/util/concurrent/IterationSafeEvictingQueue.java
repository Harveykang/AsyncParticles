package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Array;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * This queue is designed to be iteration-safe.
 * It does not allow the same object to be adjacent elements, which can cause issues with iteration.
 * The iteration-safe guarantees are only valid in our use cases.
 * Eviction callbacks may offer into this queue. Bulk removal appends those entries after compaction.
 * Predicates are read-only, and parallel eviction callbacks still share the single-writer constraint.
 */
public class IterationSafeEvictingQueue<E> implements Queue<E> {
	public static final int MAX_CAPACITY = 1 << 30;
	protected Object[] queue;
	protected final int maxCapacity;
	protected final int maxCapacityPowerOfTwo;
	protected final Consumer<E> onEvict;
	protected int head;
	protected int size;
	// Null outside removal. The first reentrant offer replaces the empty marker with a mutable list.
	private List<E> pendingOffers;

	/**
	 * @apiNote This queue does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public IterationSafeEvictingQueue(int initialCapacity, int maxCapacity) {
		this(initialCapacity, maxCapacity, e -> {
		});
	}

	/**
	 * @apiNote This queue does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public IterationSafeEvictingQueue(int initialCapacity, int maxCapacity, Consumer<E> onEvict) {
		if (initialCapacity < 0 || maxCapacity <= 0 || maxCapacity > MAX_CAPACITY || initialCapacity > maxCapacity) {
			throw new IllegalArgumentException("Invalid capacities, initialCapacity: " + initialCapacity + ", maxCapacity: " + maxCapacity);
		}
		this.queue = new Object[HashCommon.nextPowerOfTwo(Math.max(8, initialCapacity))];
		this.maxCapacity = maxCapacity;
		this.maxCapacityPowerOfTwo = HashCommon.nextPowerOfTwo(maxCapacity);
		this.onEvict = onEvict;
		this.head = 0;
		this.size = 0;
	}

	/**
	 * @apiNote This queue does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public static <E> IterationSafeEvictingQueue<E> newInstance(int initialCapacity, int maxCapacity) {
		return new IterationSafeEvictingQueue<>(Math.min(initialCapacity, maxCapacity), maxCapacity);
	}

	/**
	 * @apiNote This queue does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public static <E> IterationSafeEvictingQueue<E> newInstance(int initialCapacity, int maxCapacity, Consumer<E> onEvict) {
		return new IterationSafeEvictingQueue<>(Math.min(initialCapacity, maxCapacity), maxCapacity, onEvict);
	}

	@Override
	public boolean offer(E item) {
		Objects.requireNonNull(item, "Item cannot be null");
		if (pendingOffers != null) {
			if (pendingOffers.isEmpty()) {
				pendingOffers = new ArrayList<>();
			}
			pendingOffers.add(item);
			return true;
		}
		while (size >= maxCapacity) {
			onEvict.accept(removeHead());
		}
		Object[] q = queue;
		if (size >= q.length) {
			q = grow(q);
		}
		q[(head + size) & (q.length - 1)] = item;
		size++;
		return true;
	}

	@Override
	public E poll() {
		if (size == 0) {
			return null;
		}
		return removeHead();
	}

	@SuppressWarnings("unchecked")
	private E removeHead() {
		Object[] q = queue;
		int head = this.head;
		E item = (E) q[head];
		this.head = (head + 1) & (q.length - 1);
		q[head] = null;
		size--;
		return item;
	}

	@Override
	@SuppressWarnings("unchecked")
	public E peek() {
		Object[] ring = queue;
		int head = this.head;
		return head < ring.length ? (E) ring[head] : null;
	}

	@Override
	public int size() {
		return size;
	}

	@Override
	public boolean isEmpty() {
		return size == 0;
	}

	@Override
	@SuppressWarnings("unchecked")
	public void forEach(Consumer<? super E> action) {
		Objects.requireNonNull(action);
		Object[] ring = queue;
		int mask = ring.length - 1;
		int start = Math.min(mask, head);
		int end = start + Math.min(size, ring.length);
		Object previous = null;
		for (int i = start; i < end; ++i) {
			Object value = ring[i & mask];
			if (value != null && value != previous) {
				previous = value;
				action.accept((E) value);
			}
		}
	}

	@Override
	public @NotNull Spliterator<E> spliterator() {
		Object[] array = queue;
		int start = Math.min(array.length - 1, head);
		return new QueueSpliterator(array, start, start + Math.min(array.length, size));
	}

	private final class QueueSpliterator implements Spliterator<E> {
		private final Object[] array;
		private final int max;
		private int pos;

		private QueueSpliterator(Object[] array, int pos, int max) {
			this.array = array;
			this.pos = pos;
			this.max = max;
		}

		@Override
		public int characteristics() {
			return Spliterator.ORDERED | Spliterator.NONNULL;
		}

		@Override
		public long estimateSize() {
			return max - pos;
		}

		@SuppressWarnings("unchecked")
		@Override
		public boolean tryAdvance(final Consumer<? super E> action) {
			Objects.requireNonNull(action);
			int mask = array.length - 1;
			while (pos < max) {
				E e = (E) array[pos++ & mask];
				if (e != null) {
					action.accept(e);
					return true;
				}
			}
			return false;
		}

		@SuppressWarnings("unchecked")
		@Override
		public void forEachRemaining(final Consumer<? super E> action) {
			Objects.requireNonNull(action);
			final int mask = array.length - 1;
			while (pos < max) {
				E e = (E) array[pos++ & mask];
				if (e != null) {
					action.accept(e);
				}
			}
		}

		@Override
		public Spliterator<E> trySplit() {
			final int max = this.max;
			final int pos = this.pos;
			int retLen = (max - pos) >> 1;
			if (retLen <= 1) {
				return null;
			}
			int newPos = pos + retLen;
			this.pos = newPos;
			return new QueueSpliterator(array, pos, newPos);
		}
	}

	private Object[] grow(Object[] fullRing) {
		if (fullRing.length >= maxCapacityPowerOfTwo) {
			throw new IllegalStateException("Cannot grow queue beyond " + maxCapacityPowerOfTwo);
		}
		int newCapacity = fullRing.length << 1;
		int head = this.head;
		int first = fullRing.length - head;
		Object[] a = new Object[newCapacity];
		System.arraycopy(fullRing, head, a, 0, first);
		System.arraycopy(fullRing, 0, a, first, head);
		this.queue = a;
		this.head = 0;
		return a;
	}

	public int arraySize() {
		return queue.length;
	}

	@Override
	public @NotNull Iterator<E> iterator() {
		return new QueueIterator();
	}

	public Iterator<E> conditionalIterator(Predicate<E> predicate) {
		return new QueueIterator() {
			@SuppressWarnings("unchecked")
			@Override
			public boolean hasNext() {
				if (next != null) {
					return true;
				}
				final Object e = curr;
				while (cursor < tail) {
					Object candidate = a[cursor++ & (a.length - 1)];
					if (candidate != null && candidate != e && predicate.test((E) candidate)) {
						next = candidate;
						return true;
					}
				}
				return false;
			}
		};
	}

	class QueueIterator implements Iterator<E> {
		protected final Object[] a = queue;
		protected int lastReturnedIndex;
		protected int head = Math.min(a.length - 1, IterationSafeEvictingQueue.this.head);
		protected int tail = Math.min(a.length, IterationSafeEvictingQueue.this.size) + head;
		protected int cursor = head;
		protected Object curr;
		protected Object next;

		@Override
		public boolean hasNext() {
			if (next != null) {
				return true;
			}
			final Object e = curr;
			while (cursor < tail) {
				Object candidate = a[cursor++ & (a.length - 1)];
				if (candidate != null && candidate != e) {
					next = candidate;
					return true;
				}
			}
			return false;
		}

		@Override
		@SuppressWarnings("unchecked")
		public E next() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			Object next = this.next;
			this.next = null;
			lastReturnedIndex = cursor - 1;
			return (E) (curr = next);
		}

		/**
		 * NOTE: This method is not thread-safe and should not be used outside the main thread.
		 */
		@Override
		public void remove() {
			if (curr == null) {
				throw new IllegalStateException();
			}
			int mask = a.length - 1;
			int index = lastReturnedIndex & mask;
			if (a != queue || (head & mask) != IterationSafeEvictingQueue.this.head || tail - head != size
				|| a[index] != curr) {
				throw new ConcurrentModificationException();
			}
			if (removeIndex(a, index)) {
				head++;
			} else {
				tail--;
				cursor--;
			}
			curr = null;
		}
	}

	@Override
	public boolean add(E e) {
		return offer(e);
	}

	@Override
	public E remove() {
		E item = poll();
		if (item == null) {
			throw new NoSuchElementException("Queue is empty");
		}
		return item;
	}

	@Override
	public E element() {
		E item = peek();
		if (item == null) {
			throw new NoSuchElementException("Queue is empty");
		}
		return item;
	}

	@Override
	public boolean containsAll(@NotNull Collection<?> c) {
		for (Object e : c) {
			if (!contains(e)) {
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean addAll(@NotNull Collection<? extends E> c) {
		// TODO: optimize this method
		if (c.isEmpty()) {
			return false;
		}
		c.forEach(this::add);
		return true;
	}

	@Override
	public boolean removeAll(@NotNull Collection<?> c) {
		return removeIf(c::contains);
	}

	@Override
	public boolean retainAll(@NotNull Collection<?> c) {
		return removeIf(e -> !c.contains(e));
	}

	public void parallelRemoveIf(@NotNull Predicate<? super E> filter, boolean parallelEvicting, int threads, ExecutorService executor) {
		Objects.requireNonNull(filter);
		if (threads <= 0) {
			throw new IllegalArgumentException("threads must be positive");
		}
		int count = size;
		if (count == 0) {
			return;
		}
		long[] matches = new long[Math.ceilDiv(count, Long.SIZE)];
		beginRemoval();
		try {
			try {
				markMatches(filter, parallelEvicting, threads, executor, matches, count);
			} finally {
				// Workers already notified these evictions, including any callback that threw.
				removeMarked(matches, !parallelEvicting);
			}
		} catch (Throwable failure) {
			endRemoval(failure);
			throw failure;
		}
		endRemoval(null);
	}

	private void markMatches(Predicate<? super E> filter, boolean parallelEvicting, int threads,
							 ExecutorService executor, long[] matches, int count) {
		Object[] ring = queue;
		int mask = ring.length - 1;
		int start = head;
		int wordsPerTask = Math.ceilDiv(matches.length, threads);
		List<ForkJoinTask<?>> workers = new ArrayList<>(Math.ceilDiv(matches.length, wordsPerTask));
		try {
			for (int word = 0; word < matches.length; word += wordsPerTask) {
				int from = word * Long.SIZE;
				int to = (int) Math.min(count, ((long) word + wordsPerTask) * Long.SIZE);
				ForkJoinTask<?> worker = ForkJoinTask.adapt(() -> {
					// Each worker owns whole words of the removal bitmap.
					for (int i = from; i < to; ++i) {
						@SuppressWarnings("unchecked")
						E value = (E) ring[(start + i) & mask];
						if (filter.test(value)) {
							matches[i / Long.SIZE] |= 1L << i;
							if (parallelEvicting) {
								onEvict.accept(value);
							}
						}
					}
				});
				if (executor instanceof ForkJoinPool pool) {
					pool.execute(worker);
				} else {
					executor.execute(worker::quietlyInvoke);
				}
				workers.add(worker);
			}
			// A cleanup worker in this pool can help run the specific task it joins.
			workers.forEach(ForkJoinTask::join);
		} catch (Throwable failure) {
			workers.forEach(ForkJoinTask::quietlyJoin);
			throw failure;
		}
	}

	@Override
	public boolean removeIf(@NotNull Predicate<? super E> filter) {
		Objects.requireNonNull(filter);
		Object[] ring = queue;
		int end = head + size;
		int limit = Math.min(end, ring.length);
		int first = firstMatch(filter, ring, head, limit);
		if (first == limit) {
			if (end == limit) {
				return false;
			}
			first = ring.length + firstMatch(filter, ring, 0, end - ring.length);
			if (first == end) {
				return false;
			}
		}
		beginRemoval();
		try {
			removeMatchingTail(filter, ring, first, end);
		} catch (Throwable failure) {
			endRemoval(failure);
			throw failure;
		}
		endRemoval(null);
		return true;
	}

	private void beginRemoval() {
		if (pendingOffers != null) {
			throw new ConcurrentModificationException();
		}
		pendingOffers = Collections.emptyList();
	}

	private void endRemoval(Throwable failure) {
		List<E> additions = pendingOffers;
		pendingOffers = null;
		if (!additions.isEmpty()) {
			try {
				additions.forEach(this::offer);
			} catch (Throwable other) {
				if (failure == null) {
					throw other;
				}
				if (other != failure) {
					failure.addSuppressed(other);
				}
			}
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> int firstMatch(Predicate<? super T> filter, Object[] ring, int from, int limit) {
		while (from < limit && !filter.test((T) ring[from])) {
			++from;
		}
		return from;
	}

	@SuppressWarnings("unchecked")
	private void removeMatchingTail(Predicate<? super E> filter, Object[] ring, int first, int end) {
		int mask = ring.length - 1;
		int read = first + 1;
		int write = first;
		try {
			onEvict.accept((E) ring[first & mask]);
			while (read < end) {
				int slot = read & mask;
				int limit = slot + Math.min(end - read, ring.length - slot);
				for (; slot < limit; ++slot) {
					E value = (E) ring[slot];
					boolean remove = filter.test(value);
					++read;
					if (remove) {
						onEvict.accept(value);
					} else {
						ring[write++ & mask] = value;
					}
				}
			}
		} finally {
			finishRemoval(ring, write, read, end);
		}
	}

	@SuppressWarnings("unchecked")
	private void removeMarked(long[] matches, boolean notifyEvictions) {
		Object[] ring = queue;
		int mask = ring.length - 1;
		int start = head;
		int end = start + size;
		int read = start;
		int write = start;
		try {
			for (int word = 0; word < matches.length; ++word) {
				for (long bits = matches[word]; bits != 0; bits &= bits - 1) {
					int hit = start + word * Long.SIZE + Long.numberOfTrailingZeros(bits);
					if (write == read) {
						write = hit;
					} else {
						while (read < hit) {
							ring[write++ & mask] = ring[read++ & mask];
						}
					}
					read = hit + 1;
					if (notifyEvictions) {
						onEvict.accept((E) ring[hit & mask]);
					}
				}
			}
		} finally {
			finishRemoval(ring, write, read, end);
		}
	}

	private void finishRemoval(Object[] ring, int write, int read, int end) {
		if (write == read) {
			return;
		}
		int mask = ring.length - 1;
		// Preserve the unprocessed suffix if a predicate or an eviction callback threw.
		while (read < end) {
			ring[write++ & mask] = ring[read++ & mask];
		}
		size = write - head;
		int from = write & mask;
		int removed = end - write;
		int contiguous = Math.min(removed, ring.length - from);
		Arrays.fill(ring, from, from + contiguous, null);
		if (contiguous < removed) {
			Arrays.fill(ring, 0, removed - contiguous, null);
		}
	}

	private boolean removeIndex(Object[] q, int index) {
		int mask = q.length - 1;
		int head = this.head;
		int front = (index - head) & mask;
		int back = size - front - 1;
		if (front < back) {
			if (index >= head) {
				System.arraycopy(q, head, q, head + 1, front);
			} else {
				System.arraycopy(q, 0, q, 1, index);
				q[0] = q[mask];
				System.arraycopy(q, head, q, head + 1, mask - head);
			}
			q[head] = null;
			this.head = (head + 1) & mask;
		} else {
			int last = (index + back) & mask;
			if (index <= last) {
				System.arraycopy(q, index + 1, q, index, back);
			} else {
				System.arraycopy(q, index + 1, q, index, mask - index);
				q[mask] = q[0];
				System.arraycopy(q, 1, q, 0, last);
			}
			q[last] = null;
		}
		size--;
		return front < back;
	}

	@Override
	public void clear() {
		Object[] q = queue;
		int head = this.head;
		int tail = head + this.size;
		int capacity = q.length;
		if (tail <= capacity) {
			Arrays.fill(q, head, tail, null);
		} else {
			Arrays.fill(q, head, capacity, null);
			Arrays.fill(q, 0, tail - capacity, null);
		}
		this.head = 0;
		this.size = 0;
	}

	@Override
	public boolean contains(Object o) {
		if (o == null) {
			return false;
		}
		Object[] q = queue;
		int mask = q.length - 1;
		for (int i = head, to = i + size; i < to; i++) {
			if (o.equals(q[i & mask])) {
				return true;
			}
		}
		return false;
	}

	@Override
	public Object @NotNull [] toArray() {
		return toArray(new Object[0]);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T> T @NotNull [] toArray(T[] target) {
		Object[] ring = queue;
		int mask = ring.length - 1;
		int start = head & mask;
		int bound = Math.min(size, ring.length);
		T[] result = target.length >= bound ? target : (T[]) Array.newInstance(target.getClass().getComponentType(), bound);
		int count = 0;
		for (int i = 0; i < bound; i++) {
			Object value = ring[(start + i) & mask];
			if (value != null) {
				result[count++] = (T) value;
			}
		}
		if (result != target) {
			if (count > target.length) {
				return count == bound ? result : Arrays.copyOf(result, count);
			}
			System.arraycopy(result, 0, target, 0, count);
		}
		if (count < target.length) {
			target[count] = null;
		}
		return target;
	}

	@Override
	public boolean remove(Object o) {
		if (o == null) {
			return false;
		}
		Object[] q = queue;
		int mask = q.length - 1;
		for (int i = this.head, to = this.size + i; i < to; i++) {
			int index = i & mask;
			if (!o.equals(q[index])) {
				continue;
			}
			removeIndex(q, index);
			return true;
		}
		return false;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append('[');
		Iterator<E> it = iterator();
		if (it.hasNext()) {
			sb.append(it.next());
			while (it.hasNext()) {
				sb.append(", ");
				sb.append(it.next());
			}
		}
		sb.append(']');
		return sb.toString();
	}
}
