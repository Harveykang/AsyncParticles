package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Array;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * This queue is designed to be iteration-safe.
 * It does not allow the same object to be adjacent elements, which can cause issues with iteration.
 * The iteration-safe guarantees are only valid in our use cases.
 */
public class IterationSafeEvictingQueue<E> implements Queue<E> {
	public static final int MAX_CAPACITY = Integer.MIN_VALUE >>> 1;
	protected Object[] queue;
	protected final int maxCapacity;
	protected final int maxCapacityPowerOfTwo;
	protected final Consumer<E> onEvict;
	protected int head;
	protected int size;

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
		if (initialCapacity < 0 || maxCapacity <= 0 || initialCapacity > maxCapacity) {
			throw new IllegalArgumentException("Invalid capacities, initialCapacity: " + initialCapacity + ", maxCapacity: " + maxCapacity);
		}
		this.queue = new Object[roundUpToPowerOfTwo(Math.max(8, initialCapacity))];
		this.maxCapacity = maxCapacity;
		this.maxCapacityPowerOfTwo = roundUpToPowerOfTwo(maxCapacity);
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
		while (size >= maxCapacity) {
			onEvict.accept(removeHead());
		}
		Object[] q = queue;
		if (size == q.length) {
			q = resize(q.length << 1);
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
	@SuppressWarnings({"unchecked"})
	public E peek() {
		if (size == 0) {
			return null;
		}
		Object o;
		// thread safety
		while (true) {
			Object[] queue = this.queue;
			int head = this.head;
			if (head >= queue.length) {
				Thread.yield();
				continue;
			}
			if ((o = queue[head]) != null) {
				return (E) o;
			}
			if (size == 0) {
				return null;
			}
		}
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

	private Object[] resize(int newCapacity) {
		if (newCapacity > this.maxCapacityPowerOfTwo) {
			throw new IllegalStateException("Cannot increase capacity beyond max capacity " + maxCapacityPowerOfTwo + " : " + newCapacity);
		}
		Object[] q = this.queue;
		int head = this.head;
		int tail = head + this.size;
		int capacity = q.length;
		Object[] a = new Object[newCapacity];
		if (tail <= capacity) {
			System.arraycopy(q, head, a, head, this.size);
		} else {
			int l = capacity - head;
			System.arraycopy(q, head, a, 0, l);
			System.arraycopy(q, 0, a, l, tail - capacity);
		}
		this.queue = a;
		this.head = 0;
		return a;
	}

	public int arraySize() {
		return queue.length;
	}

	@Override
	public @NotNull Iterator<E> iterator() {
		return new anIterator();
	}

	private class anIterator implements Iterator<E> {
		protected final Object[] a = queue;
		protected final int mask = a.length - 1;
		protected final int head = Math.min(mask, IterationSafeEvictingQueue.this.head);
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
				Object candidate = a[cursor++ & mask];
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
			int i = cursor - 1;
			while (i >= head && a[i & mask] != curr) {
				--i;
			}
			if (i < 0) {
				throw new IllegalStateException();
			}
			IterationSafeEvictingQueue.this.removeIndex(a, i, tail);
			tail--;
			cursor--;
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
		try {
			markMatches(filter, parallelEvicting, threads, executor, matches, count);
		} finally {
			if (parallelEvicting) {
				// Workers already notified these evictions, including any callback that threw.
				removeMarked(matches, false);
			}
		}
		if (!parallelEvicting) {
			removeMarked(matches, true);
		}
	}

	private void markMatches(Predicate<? super E> filter, boolean parallelEvicting, int threads,
							 ExecutorService executor, long[] matches, int count) {
		int wordsPerTask = Math.ceilDiv(matches.length, threads);
		List<CompletableFuture<Void>> workers = new ArrayList<>(Math.ceilDiv(matches.length, wordsPerTask));
		Object[] ring = queue;
		int mask = ring.length - 1;
		int start = head;
		try {
			// Each worker owns whole words, so marking a match needs no synchronization.
			for (int word = 0; word < matches.length; word += wordsPerTask) {
				int from = word * Long.SIZE;
				int to = (int) Math.min(count, ((long) word + wordsPerTask) * Long.SIZE);
				workers.add(CompletableFuture.runAsync(() -> {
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
				}, executor));
			}
		} finally {
			// Submitted workers must finish even if another submission or a callback fails.
			CompletableFuture.allOf(workers.toArray(CompletableFuture<?>[]::new)).join();
		}
	}

	@Override
	@SuppressWarnings("unchecked")
	public boolean removeIf(@NotNull Predicate<? super E> filter) {
		Objects.requireNonNull(filter);
		Object[] ring = queue;
		int mask = ring.length - 1;
		int end = head + size;
		int first = head;
		while (first < end && !filter.test((E) ring[first & mask])) {
			++first;
		}
		if (first == end) {
			return false;
		}

		int read = first + 1;
		int write = first;
		try {
			onEvict.accept((E) ring[first & mask]);
			while (read < end) {
				E value = (E) ring[read & mask];
				boolean remove = filter.test(value);
				++read;
				if (remove) {
					onEvict.accept(value);
				} else {
					ring[write++ & mask] = value;
				}
			}
		} finally {
			finishRemoval(ring, write, read, end);
		}
		return true;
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

	private void removeIndex(Object[] q, int toRemove, int tail) {
		int l = tail - toRemove;
		int mask = q.length - 1;
		if (l > 0) {
			if (tail <= q.length) {
				System.arraycopy(q, toRemove + 1, q, toRemove, l - 1);
			} else if (toRemove <= mask) {
				if (toRemove < mask) {
					System.arraycopy(q, toRemove + 1, q, toRemove, q.length - toRemove - 1);
				}
				q[mask] = q[0];
				System.arraycopy(q, 1, q, 0, tail - q.length - 1);
			} else {
				System.arraycopy(q, (toRemove + 1) & mask, q, toRemove & mask, l - 1);
			}
		}
		q[tail - 1 & mask] = null;
		size--;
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
		return this.toArray(new Object[size]);
	}

	@Override
	@SuppressWarnings({"unchecked", "SuspiciousSystemArraycopy"})
	public <T> T @NotNull [] toArray(T[] a) {
		int size = this.size;
		if (size > a.length) {
			a = (T[]) Array.newInstance(a.getClass().getComponentType(), size);
		}
		Object[] q = queue;
		int head = this.head;
		int tail = head + size;
		int capacity = q.length;
		if (tail <= capacity) {
			System.arraycopy(q, head, a, 0, size);
		} else {
			int l = capacity - head;
			System.arraycopy(q, head, a, 0, l);
			System.arraycopy(q, 0, a, l, tail - capacity);
		}
		if (size < a.length) {
			a[size] = null;
		}
		return a;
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
			// shift to left
			removeIndex(q, i, to);
			return true;
		}
		return false;
	}

	private static int roundUpToPowerOfTwo(int n) {
		if (n <= 0) {
			throw new IllegalArgumentException("n must be positive: " + n);
		}
		if (n > MAX_CAPACITY) {
			throw new IllegalArgumentException("n cannot larger than " + MAX_CAPACITY + " : " + n);
		}
		n--;
		n |= n >> 1;
		n |= n >> 2;
		n |= n >> 4;
		n |= n >> 8;
		n |= n >> 16;
		return n + 1;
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
