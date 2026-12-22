package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.objects.ObjectArrays;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Supports single-writer, multiple-reader operations.
 * Modifications to the mapping via entries or views must also be performed by the write thread.
 * When transferring write permissions, the writer predicate must follow the handoff and the two threads must establish a happens-before relationship.
 * Concurrent reads and views exhibit weak consistency. Once writes have stopped,
 * newly initiated reads will see the complete contents of the current map.
 * A traversal may visit a key again if it is removed and reinserted during that traversal.
 * On non-x86 platforms the read predicate selects plain reads on the owner thread. The write predicate runs before mutations,
 * including removal through collection views. If checkWriterThread is true, a denied write throws.
 * Turning off the exception still requires a single actual writer. Entries do not support {@code setValue}.
 */
public class CheckedSingleWriterMap<K, V> extends AbstractMap<K, V> {
	private static final int INT_PHI = 0x9E3779B9;
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Object[].class);
	private static final VarHandle TABLE, NEXT, VALUE, SIZE;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			TABLE = lookup.findVarHandle(CheckedSingleWriterMap.class, "table", Object[].class);
			NEXT = lookup.findVarHandle(LinkNode.class, "next", Node.class);
			VALUE = lookup.findVarHandle(Node.class, "value", Object.class);
			SIZE = lookup.findVarHandle(CheckedSingleWriterMap.class, "size", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final int initialBucketCount;
	private final BooleanSupplier usePlainReads;
	private final BooleanSupplier mayWrite;
	private final boolean checkWriterThread;
	private volatile Object[] table = ObjectArrays.EMPTY_ARRAY;
	private volatile int size;
	private Set<Entry<K, V>> entries;
	private Set<K> keys;
	private Collection<V> values;

	private final class EntrySet extends AbstractSet<Entry<K, V>> {
		@Override
		public Spliterator<Entry<K, V>> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public Iterator<Entry<K, V>> iterator() {
			return new TableIterator<>() {
				@Override
				public Entry<K, V> next() {
					return nextNode();
				}
			};
		}

		@Override
		public int size() {
			return CheckedSingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterMap.this.clear();
		}

		@Override
		public boolean contains(Object object) {
			if (!(object instanceof Entry<?, ?> entry)) {
				return false;
			}
			Node<K, V> node = find(entry.getKey());
			return node != null && Objects.equals(node.getValue(), entry.getValue());
		}

		@Override
		public boolean remove(Object object) {
			return object instanceof Entry<?, ?> entry
				&& CheckedSingleWriterMap.this.remove(entry.getKey(), entry.getValue());
		}
	}

	private final class KeySet extends AbstractSet<K> {
		@Override
		public Iterator<K> iterator() {
			return new TableIterator<>() {
				@Override
				public K next() {
					return (K) nextNode().key;
				}
			};
		}

		@Override
		public Spliterator<K> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public boolean contains(Object key) {
			return containsKey(key);
		}

		@Override
		public boolean remove(Object key) {
			beforeWrite();
			return removeNode(key, null) != null;
		}

		@Override
		public int size() {
			return CheckedSingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterMap.this.clear();
		}
	}

	private final class Values extends AbstractCollection<V> {
		@Override
		public Iterator<V> iterator() {
			return new TableIterator<>() {
				@Override
				public V next() {
					return (V) nextNode().getValue();
				}
			};
		}

		@Override
		public Spliterator<V> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public boolean contains(Object value) {
			return containsValue(value);
		}

		@Override
		public int size() {
			return CheckedSingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterMap.this.clear();
		}
	}

	/** Creates a map sized for the expected number of distinct mappings. */
	public CheckedSingleWriterMap(BooleanSupplier usePlainReads, BooleanSupplier mayWrite, boolean checkWriterThread,
								  int expectCapacity) {
		this.usePlainReads = Objects.requireNonNull(usePlainReads);
		this.mayWrite = Objects.requireNonNull(mayWrite);
		this.checkWriterThread = checkWriterThread;
		this.initialBucketCount = HashTableCapacity.forExpectedSize(expectCapacity);
	}

	public CheckedSingleWriterMap(BooleanSupplier usePlainReads, BooleanSupplier mayWrite, boolean checkWriterThread,
								  Map<? extends K, ? extends V> source) {
		this(usePlainReads, mayWrite, checkWriterThread, 0);
		putAll0(source);
	}

	private void beforeWrite() {
		if (!mayWrite.getAsBoolean() && checkWriterThread) {
			throw new IllegalStateException("Single-writer map write from " + Thread.currentThread().getName());
		}
	}

	@Override
	public int size() {
		return size;
	}

	@Override
	public V get(Object key) {
		return getOrDefault(key, null);
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		if (!ThreadUtil.X86 && usePlainReads.getAsBoolean()) {
			Node<K, V> node = find(key, true);
			return node == null ? fallback : node.getPlainValue();
		}
		Node<K, V> node = find(key);
		return node == null ? fallback : node.getValue();
	}

	@Override
	public boolean containsKey(Object key) {
		return find(key, !ThreadUtil.X86 && usePlainReads.getAsBoolean()) != null;
	}

	@Override
	public boolean containsValue(Object value) {
		Object[] buckets = table;
		for (int i = 0; i < buckets.length; i++) {
			for (Node<K, V> b = bucketAt(buckets, i, false); b != null; b = b.next(false)) {
				if (Objects.equals(value, b.getValue())) {
					return true;
				}
			}
		}
		return false;
	}

	private static int hash(Object key) {
		return Objects.hashCode(key) * INT_PHI;
	}

	private static int bucketShift(int capacity) {
		return Integer.numberOfLeadingZeros(capacity - 1);
	}

	private Node<K, V> find(Object key) {
		return find(key, false);
	}

	private Node<K, V> find(Object key, boolean plain) {
		Object[] buckets = plain ? (Object[]) TABLE.get(this) : table;
		if (buckets.length == 0) {
			return null;
		}
		int hash = hash(key);
		return findInBucket(bucketAt(buckets, hash >>> bucketShift(buckets.length), plain), key, hash, plain);
	}

	private static <K, V> Node<K, V> findInBucket(Node<K, V> head, Object key, int hash, boolean plain) {
		for (Node<K, V> b = head; b != null; b = b.next(plain)) {
			if (b.hash == hash && Objects.equals(key, b.key)) {
				return b;
			}
		}
		return null;
	}

	private Node<K, V> writerBucket(int hash) {
		Object[] buckets = (Object[]) TABLE.get(this);
		return buckets.length == 0 ? null : bucketAt(buckets, hash >>> bucketShift(buckets.length), true);
	}

	@Override
	public V put(K key, V value) {
		beforeWrite();
		return putUnchecked(key, value);
	}

	private V putUnchecked(K key, V value) {
		int hash = hash(key);
		Node<K, V> head = writerBucket(hash);
		Node<K, V> existing = findInBucket(head, key, hash, true);
		if (existing != null) {
			return existing.replaceValue(value);
		}
		insertAbsent(key, value, hash, head);
		return null;
	}

	private void insertAbsent(K key, V value, int hash, Node<K, V> head) {
		Object[] buckets = (Object[]) TABLE.get(this);
		int count = size;
		if (count == Integer.MAX_VALUE) {
			throw new IllegalStateException("Map capacity exhausted");
		}
		if (buckets.length == 0) {
			buckets = new Object[initialBucketCount];
			table = buckets;
		} else if (count == buckets.length - (buckets.length >>> 2) && buckets.length < HashTableCapacity.MAX_BUCKET_COUNT) {
			buckets = resize(buckets, buckets.length * 2);
			head = bucketAt(buckets, hash >>> bucketShift(buckets.length), true);
		}
		SLOT.setRelease(buckets, hash >>> bucketShift(buckets.length), newNode(key, hash, value, head));
		SIZE.setRelease(this, count + 1);
	}

	private Object[] resize(Object[] old, int capacity) {
		Object[] replacement = new Object[capacity];
		int shift = bucketShift(capacity);
		for (int i = 0; i < old.length; i++) {
			Node<K, V> head = bucketAt(old, i, true);
			if (head == null) {
				continue;
			}
			// Reuse the trailing run in its new bucket without changing links visible to old readers.
			Node<K, V> tail = head;
			int index = head.hash >>> shift;
			if (capacity > old.length) {
				for (Node<K, V> n = head.next(true); n != null; n = n.next(true)) {
					int destination = n.hash >>> shift;
					if (destination != index) {
						index = destination;
						tail = n;
					}
				}
			}
			if (replacement[index] == null) {
				replacement[index] = tail;
			} else {
				tail = null;
			}
			for (Node<K, V> n = head; n != tail; n = n.next(true)) {
				index = n.hash >>> shift;
				replacement[index] = newNode(n.key, n.hash, n.sharedValue(), bucketAt(replacement, index, true));
			}
		}
		table = replacement;
		return replacement;
	}

	@Override
	public V remove(Object key) {
		beforeWrite();
		Node<K, V> node = removeNode(key, null);
		return node == null ? null : node.getPlainValue();
	}

	private Node<K, V> removeNode(Object key, Node<K, V> expected) {
		Object[] buckets = table;
		if (buckets.length == 0) {
			return null;
		}
		int hash = hash(key);
		int index = hash >>> bucketShift(buckets.length);
		Node<K, V> previous = null;
		for (Node<K, V> b = bucketAt(buckets, index, true); b != null; b = b.next(true)) {
			if (b.hash == hash && Objects.equals(key, b.key)) {
				if (expected != null && !b.sameEntry(expected)) {
					return null;
				}
				if (previous == null) {
					SLOT.setRelease(buckets, index, b.next(true));
				} else {
					NEXT.setRelease((LinkNode<K, V>) previous, b.next(true));
				}
				int remaining = size - 1;
				SIZE.setRelease(this, remaining);
				if (buckets.length > initialBucketCount && remaining <= buckets.length / 8) {
					resize(buckets, buckets.length / 2);
				}
				return b;
			}
			previous = b;
		}
		return null;
	}

	@Override
	public boolean remove(Object key, Object value) {
		beforeWrite();
		Node<K, V> node = find(key);
		return node != null && Objects.equals(node.getPlainValue(), value) && removeNode(key, node) != null;
	}

	@Override
	public void clear() {
		beforeWrite();
		table = ObjectArrays.EMPTY_ARRAY;
		SIZE.setRelease(this, 0);
	}

	@Override
	public V computeIfAbsent(K key, Function<? super K, ? extends V> function) {
		beforeWrite();
		Objects.requireNonNull(function);
		int hash = hash(key);
		Node<K, V> before = findInBucket(writerBucket(hash), key, hash, true);
		V value = before == null ? null : before.getPlainValue();
		if (value != null) {
			return value;
		}
		value = function.apply(key);
		// Recheck the current bucket to preserve any mapping installed by the callback.
		Node<K, V> head = writerBucket(hash);
		Node<K, V> node = findInBucket(head, key, hash, true);
		if (node != null) {
			V current = node.getPlainValue();
			if (current != null || !node.sameEntry(before)) {
				return current;
			}
			if (value != null) {
				node.replaceValue(value);
			}
		} else if (value != null) {
			insertAbsent(key, value, hash, head);
		}
		return value;
	}

	// Map's default compound operations may return early or run user code before put/remove.
	@Override
	public V putIfAbsent(K key, V value) {
		beforeWrite();
		return super.putIfAbsent(key, value);
	}

	@Override
	public V replace(K key, V value) {
		beforeWrite();
		return super.replace(key, value);
	}

	@Override
	public boolean replace(K key, V oldValue, V newValue) {
		beforeWrite();
		return super.replace(key, oldValue, newValue);
	}

	@Override
	public V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> function) {
		beforeWrite();
		return super.computeIfPresent(key, function);
	}

	@Override
	public V compute(K key, BiFunction<? super K, ? super V, ? extends V> function) {
		beforeWrite();
		return super.compute(key, function);
	}

	@Override
	public V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
		beforeWrite();
		return super.merge(key, value, function);
	}

	@Override
	public void replaceAll(BiFunction<? super K, ? super V, ? extends V> function) {
		beforeWrite();
		Objects.requireNonNull(function);
		Object[] buckets = table;
		for (int i = 0; i < buckets.length; i++) {
			for (Node<K, V> b = bucketAt(buckets, i, true); b != null; b = b.next(true)) {
				b.replaceValue(function.apply(b.key, b.getPlainValue()));
			}
		}
	}

	@Override
	public Set<Entry<K, V>> entrySet() {
		Set<Entry<K, V>> view = entries;
		if (view != null) {
			return view;
		}
		synchronized (this) {
			if (entries == null) {
				entries = new EntrySet();
			}
			return entries;
		}
	}

	@Override
	public Set<K> keySet() {
		Set<K> view = keys;
		if (view != null) {
			return view;
		}
		synchronized (this) {
			if (keys == null) {
				keys = new KeySet();
			}
			return keys;
		}
	}

	@Override
	public Collection<V> values() {
		Collection<V> view = values;
		if (view != null) {
			return view;
		}
		synchronized (this) {
			if (values == null) {
				values = new Values();
			}
			return values;
		}
	}

	/*
	 * Preserve AbstractMap's method delegation.
	 */
	@Override
	public boolean isEmpty() {
		return size() == 0;
	}

	@Override
	public void putAll(Map<? extends K, ? extends V> source) {
		beforeWrite();
		putAll0(source);
	}

	private void putAll0(Map<? extends K, ? extends V> source) {
		int mappings = source.size();
		if (mappings == 0) {
			return;
		}
		if (table.length == 0) {
			table = new Object[Math.max(initialBucketCount, HashTableCapacity.forExpectedSize(mappings))];
		}
		for (Entry<? extends K, ? extends V> entry : source.entrySet()) {
			putUnchecked(entry.getKey(), entry.getValue());
		}
	}

	private abstract class TableIterator<E> implements Iterator<E> {
		private final Object[] buckets = table;
		private int index;
		private Node<K, V> next;
		private Node<K, V> last;

		@Override
		public final boolean hasNext() {
			while (next == null && index < buckets.length) {
				next = bucketAt(buckets, index++, false);
			}
			return next != null;
		}

		final Node<K, V> nextNode() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			last = next;
			next = next.next(false);
			return last;
		}

		@Override
		public final void remove() {
			beforeWrite();
			if (last == null) {
				throw new IllegalStateException();
			}
			removeNode(last.key, last);
			last = null;
		}
	}

	@SuppressWarnings("unchecked")
	private static <K, V> Node<K, V> bucketAt(Object[] buckets, int index, boolean plain) {
		return (Node<K, V>) (plain ? buckets[index] : SLOT.getAcquire(buckets, index));
	}

	private static <K, V> Node<K, V> newNode(K key, int hash, Object value, Node<K, V> next) {
		return next == null ? new Node<>(key, hash, value) : new LinkNode<>(key, hash, value, next);
	}

	private static final class LinkNode<K, V> extends Node<K, V> {
		private Node<K, V> next;

		private LinkNode(K key, int hash, Object value, Node<K, V> next) {
			super(key, hash, value);
			this.next = next;
		}
	}

	// Only nodes copied during a resize need a shared value, so retained entries keep their identity and updates.
	private static final class SharedValue<V> extends AtomicReference<V> {
		private SharedValue(V value) {
			super(value);
		}
	}

	private static class Node<K, V> implements Entry<K, V> {
		private final K key;
		private final int hash;
		private volatile Object value;

		private Node(K key, int hash, Object value) {
			this.key = key;
			this.hash = hash;
			VALUE.set(this, value);
		}

		@SuppressWarnings("unchecked")
		private Node<K, V> next(boolean plain) {
			if (this instanceof LinkNode<K, V> link) {
				return plain ? link.next : (Node<K, V>) NEXT.getAcquire(link);
			}
			return null;
		}

		@SuppressWarnings("unchecked")
		private V getPlainValue() {
			Object state = VALUE.get(this);
			return (V) (state instanceof SharedValue<?> shared ? shared.getPlain() : state);
		}

		@SuppressWarnings("unchecked")
		private V replaceValue(V replacement) {
			Object state = VALUE.get(this);
			if (state instanceof SharedValue<?> cell) {
				SharedValue<V> shared = (SharedValue<V>) cell;
				V previous = shared.getPlain();
				shared.setRelease(replacement);
				return previous;
			}
			VALUE.setRelease(this, replacement);
			return (V) state;
		}

		private Object sharedValue() {
			Object state = VALUE.get(this);
			if (!(state instanceof SharedValue<?>)) {
				state = new SharedValue<>(state);
				VALUE.setRelease(this, state);
			}
			return state;
		}

		private boolean sameEntry(Node<K, V> other) {
			if (this == other) {
				return true;
			}
			Object state = VALUE.get(this);
			return other != null && state instanceof SharedValue<?> && state == VALUE.get(other);
		}

		@Override
		public K getKey() {
			return key;
		}

		@Override
		@SuppressWarnings("unchecked")
		public V getValue() {
			Object state = value;
			return (V) (state instanceof SharedValue<?> shared ? shared.get() : state);
		}

		@Override
		public V setValue(V replacement) {
			throw new UnsupportedOperationException("Use map.put/replace/replaceAll to change values");
		}

		@Override
		public boolean equals(Object object) {
			return object instanceof Entry<?, ?> entry
				&& Objects.equals(key, entry.getKey()) && Objects.equals(getValue(), entry.getValue());
		}

		@Override
		public int hashCode() {
			return Objects.hashCode(key) ^ Objects.hashCode(getValue());
		}

		@Override
		public String toString() {
			return key + "=" + getValue();
		}
	}
}
