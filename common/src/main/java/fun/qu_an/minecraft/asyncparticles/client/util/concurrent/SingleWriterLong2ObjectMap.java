package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.longs.AbstractLong2ObjectMap;
import it.unimi.dsi.fastutil.longs.AbstractLongSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongIterators;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSpliterator;
import it.unimi.dsi.fastutil.longs.LongSpliterators;
import it.unimi.dsi.fastutil.objects.AbstractObjectCollection;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectSpliterator;
import it.unimi.dsi.fastutil.objects.ObjectSpliterators;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongFunction;

/**
 * Supports single-writer, multiple-reader scenarios. Modifications to the map via views must also be performed by the write thread.
 * When transferring write permissions, there must be a happens-before relationship between the two threads.
 * Concurrent reads have weak consistency. After a write is complete,
 * newly initiated reads and traversals will see the complete contents of the current map.
 * Views traverse the hash table in unspecified order.
 * A traversal may visit a key again if it is removed and reinserted during that traversal.
 * By default, only the thread that created the map can delete entries via an iterator.
 * Entries do not support {@code setValue}.
 */
public final class SingleWriterLong2ObjectMap<V> extends AbstractLong2ObjectMap<V> {
	private static final int MIN_CAPACITY = 16;
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Node[].class);
	private static final VarHandle VALUE, SIZE, DEFAULT;
	private static final Node<?> DELETED;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			VALUE = lookup.findVarHandle(Node.class, "value", Object.class);
			SIZE = lookup.findVarHandle(SingleWriterLong2ObjectMap.class, "size", int.class);
			DEFAULT = lookup.findVarHandle(SingleWriterLong2ObjectMap.class, "defRetValue", Object.class);
			DELETED = new Node<>(0, null);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final BooleanSupplier isIteratorOwner;
	private volatile Table<V> table = new Table<>(MIN_CAPACITY);
	private volatile int size;
	private final ObjectSet<Entry<V>> entries = new AbstractObjectSet<>() {
		@Override
		public int hashCode() {
			return SingleWriterLong2ObjectMap.this.hashCode();
		}

		@Override
		public String toString() {
			return viewString(iterator(), this);
		}

		@Override
		public ObjectSpliterator<Entry<V>> spliterator() {
			return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public ObjectIterator<Entry<V>> iterator() {
			return entryIterator();
		}

		@Override
		public int size() {
			return SingleWriterLong2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterLong2ObjectMap.this.clear();
		}

		@Override
		public boolean contains(Object object) {
			if (!(object instanceof Map.Entry<?, ?> entry) || !(entry.getKey() instanceof Long key)) {
				return false;
			}
			Node<V> node = find(key);
			return node != null && Objects.equals(node.value, entry.getValue());
		}

		@Override
		public boolean remove(Object object) {
			return object instanceof Map.Entry<?, ?> entry && entry.getKey() instanceof Long key
				&& SingleWriterLong2ObjectMap.this.remove(key.longValue(), entry.getValue());
		}
	};
	private final LongSet keys = new AbstractLongSet() {
		@Override
		public int hashCode() {
			int hash = 0;
			LongIterator iterator = iterator();
			while (iterator.hasNext()) {
				hash += Long.hashCode(iterator.nextLong());
			}
			return hash;
		}

		@Override
		public long[] toLongArray() {
			return LongIterators.unwrap(iterator());
		}

		@Override
		public long[] toArray(long[] array) {
			long[] actual = toLongArray();
			if (array == null || array.length < actual.length) {
				return actual;
			}
			System.arraycopy(actual, 0, array, 0, actual.length);
			return array;
		}

		@Override
		public String toString() {
			return viewString(iterator(), this);
		}

		@Override
		public LongSpliterator spliterator() {
			return LongSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public LongIterator iterator() {
			ObjectIterator<Entry<V>> nodes = entryIterator();
			return new LongIterator() {
				@Override
				public boolean hasNext() {
					return nodes.hasNext();
				}

				@Override
				public long nextLong() {
					return nodes.next().getLongKey();
				}

				@Override
				public void remove() {
					nodes.remove();
				}
			};
		}

		@Override
		public boolean contains(long key) {
			return containsKey(key);
		}

		@Override
		public boolean remove(long key) {
			return removeNode(key, null) != null;
		}

		@Override
		public int size() {
			return SingleWriterLong2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterLong2ObjectMap.this.clear();
		}

		/*
		 * Preserve fastutil's method delegation.
		 */
		@Deprecated
		@Override
		public long[] toLongArray(long[] array) {
			return toArray(array);
		}

		@Deprecated
		@Override
		public boolean rem(long key) {
			return remove(key);
		}

		@Deprecated
		@Override
		public boolean contains(Object key) {
			return key != null && contains(((Long) key).longValue());
		}

		@Deprecated
		@Override
		public boolean remove(Object key) {
			return key != null && rem(((Long) key).longValue());
		}
	};
	private final ObjectCollection<V> values = new AbstractObjectCollection<>() {
		@Override
		public String toString() {
			return viewString(iterator(), this);
		}

		@Override
		public ObjectSpliterator<V> spliterator() {
			return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public ObjectIterator<V> iterator() {
			ObjectIterator<Entry<V>> nodes = entryIterator();
			return new ObjectIterator<>() {
				@Override
				public boolean hasNext() {
					return nodes.hasNext();
				}

				@Override
				public V next() {
					return nodes.next().getValue();
				}

				@Override
				public void remove() {
					nodes.remove();
				}
			};
		}

		@Override
		public boolean contains(Object value) {
			return containsValue(value);
		}

		@Override
		public int size() {
			return SingleWriterLong2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterLong2ObjectMap.this.clear();
		}
	};

	public SingleWriterLong2ObjectMap() {
		this(ThreadUtil.currentThreadPredicate());
	}

	public SingleWriterLong2ObjectMap(BooleanSupplier isIteratorOwner) {
		this.isIteratorOwner = Objects.requireNonNull(isIteratorOwner);
	}

	public SingleWriterLong2ObjectMap(Map<? extends Long, ? extends V> source) {
		this(ThreadUtil.currentThreadPredicate(), source);
	}

	@SuppressWarnings("unchecked")
	public SingleWriterLong2ObjectMap(BooleanSupplier isIteratorOwner, Map<? extends Long, ? extends V> source) {
		this(isIteratorOwner);
		if (source instanceof Long2ObjectMap<?> primitive) {
			defaultReturnValue((V) primitive.defaultReturnValue());
		}
		putAll(source);
	}

	@Override
	public void defaultReturnValue(V value) {
		DEFAULT.setRelease(this, value);
	}

	@Override
	@SuppressWarnings("unchecked")
	public V defaultReturnValue() {
		return (V) DEFAULT.getAcquire(this);
	}

	@Override
	public int size() {
		return size;
	}

	@Override
	public V get(long key) {
		Node<V> node = find(key);
		return node == null ? defaultReturnValue() : node.value;
	}

	@Override
	public V get(Object key) {
		if (key == null) {
			return null;
		}
		Node<V> node = find(((Long) key).longValue());
		return node == null ? null : node.value;
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		if (key == null) {
			return fallback;
		}
		Node<V> node = find(((Long) key).longValue());
		return node == null ? fallback : node.value;
	}

	@Override
	public V getOrDefault(long key, V fallback) {
		Node<V> node = find(key);
		return node == null ? fallback : node.value;
	}

	@Override
	public boolean containsKey(long key) {
		return find(key) != null;
	}

	@Override
	public boolean containsValue(Object value) {
		Node<V>[] slots = table.slots;
		for (int i = 0; i < slots.length; i++) {
			Node<V> node = acquire(slots, i);
			if (node != null && node != DELETED && Objects.equals(value, node.value)) {
				return true;
			}
		}
		return false;
	}

	private Node<V> find(long key) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = current.firstSlot(key);
		for (;;) {
			Node<V> node = acquire(slots, index);
			if (node == null) {
				return null;
			}
			if (node != DELETED && node.key == key) {
				return node;
			}
			index = (index + 1) & mask;
		}
	}

	@Override
	public V put(long key, V value) {
		return put(key, value, false);
	}

	private V put(long key, V value, boolean onlyIfMissing) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = current.firstSlot(key);
		int deleted = -1;
		// The sole writer can read slots with plain loads.
		for (;;) {
			Node<V> node = slots[index];
			if (node == null) {
				if (deleted < 0 && current.used == current.limit) {
					rebuild(current);
					return put(key, value, onlyIfMissing);
				}
				if (deleted >= 0) {
					index = deleted;
				} else {
					current.used++;
				}
				SLOT.setRelease(slots, index, new Node<>(key, value));
				SIZE.setRelease(this, size + 1);
				return onlyIfMissing ? value : defaultReturnValue();
			}
			if (node == DELETED) {
				if (deleted < 0) {
					deleted = index;
				}
			} else if (node.key == key) {
				V previous = node.value;
				if (!onlyIfMissing) {
					VALUE.setRelease(node, value);
				}
				return previous;
			}
			index = (index + 1) & mask;
		}
	}

	private void rebuild(Table<V> old) {
		int capacity = old.slots.length;
		if (capacity == 1 << 30) {
			if (size == old.limit) {
				throw new IllegalStateException("Map capacity exhausted");
			}
		} else if (size >= old.limit / 2) {
			capacity *= 2;
		}
		rebuild(old, capacity);
	}

	private void rebuild(Table<V> old, int capacity) {
		Table<V> replacement = new Table<>(capacity);
		for (Node<V> node : old.slots) {
			if (node != null && node != DELETED) {
				int index = replacement.firstSlot(node.key);
				while (replacement.slots[index] != null) {
					index = (index + 1) & (capacity - 1);
				}
				replacement.slots[index] = node;
				replacement.used++;
			}
		}
		// Readers can finish traversing the old array.
		table = replacement;
	}

	@Override
	public V remove(long key) {
		Node<V> node = removeNode(key, null);
		return node == null ? defaultReturnValue() : node.value;
	}

	private Node<V> removeNode(long key, Node<V> expected) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = current.firstSlot(key);
		for (;;) {
			Node<V> node = slots[index];
			if (node == null) {
				return null;
			}
			if (node != DELETED && node.key == key) {
				if (expected != null && node != expected) {
					return null;
				}
				SLOT.setRelease(slots, index, DELETED);
				int remaining = size - 1;
				SIZE.setRelease(this, remaining);
				if (slots.length > MIN_CAPACITY && remaining <= slots.length / 8) {
					rebuild(current, slots.length / 2);
				}
				return node;
			}
			index = (index + 1) & mask;
		}
	}

	@Override
	public boolean remove(long key, Object value) {
		Node<V> node = find(key);
		return node != null && Objects.equals(node.value, value) && removeNode(key, node) != null;
	}

	@Override
	public void clear() {
		table = new Table<>(MIN_CAPACITY);
		SIZE.setRelease(this, 0);
	}

	@Override
	public V computeIfAbsent(long key, LongFunction<? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		if (node != null) {
			return node.value;
		}
		V value = function.apply(key);
		// The callback may insert this key, clear the table, or trigger a resize.
		// Probe again and insert in the same pass if the key is still absent.
		return put(key, value, true);
	}

	@Override
	public V computeIfAbsent(long key, Long2ObjectFunction<? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		if (node != null) {
			return node.value;
		}
		boolean present = function.containsKey(key);
		if (present) {
			return put(key, function.get(key), true);
		}
		V value = defaultReturnValue();
		node = find(key);
		return node == null ? value : node.value;
	}

	@Override
	public V computeIfAbsent(Long key, Function<? super Long, ? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		V value = node == null ? null : node.value;
		if (value != null) {
			return value;
		}
		Node<V> before = node;
		value = function.apply(key);
		node = find(key);
		if (node != null && (node != before || node.value != null)) {
			return node.value;
		}
		if (value != null) {
			put(key.longValue(), value);
		}
		return value;
	}

	@Override
	public V computeIfPresent(long key, BiFunction<? super Long, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		V previous = node == null ? null : node.value;
		if (previous == null) {
			return defaultReturnValue();
		}
		return putOrRemove(key, function.apply(key, previous));
	}

	@Override
	public V merge(long key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Objects.requireNonNull(value);
		Node<V> node = find(key);
		V previous = node == null ? null : node.value;
		return putOrRemove(key, previous == null ? value : function.apply(previous, value));
	}

	private V putOrRemove(long key, V value) {
		if (value == null) {
			remove(key);
			return defaultReturnValue();
		}
		put(key, value);
		return value;
	}

	@Override
	public void replaceAll(BiFunction<? super Long, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Node<V>[] slots = table.slots;
		for (int i = 0; i < slots.length; i++) {
			Node<V> node = slots[i];
			if (node != null && node != DELETED) {
				VALUE.setRelease(node, function.apply(node.key, node.value));
			}
		}
	}

	@Override
	public ObjectSet<Entry<V>> long2ObjectEntrySet() {
		return entries;
	}

	@Override
	public LongSet keySet() {
		return keys;
	}

	@Override
	public ObjectCollection<V> values() {
		return values;
	}

	/*
	 * Preserve fastutil's method delegation.
	 */
	@Deprecated
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Override
	public ObjectSet<Map.Entry<Long, V>> entrySet() {
		return (ObjectSet) long2ObjectEntrySet();
	}

	@Deprecated
	@Override
	public V computeIfAbsentPartial(long key, Long2ObjectFunction<? extends V> function) {
		return computeIfAbsent(key, function);
	}

	@Deprecated
	@Override
	public boolean containsKey(Object key) {
		return key != null && containsKey(((Long) key).longValue());
	}

	@Deprecated
	@Override
	public V put(Long key, V value) {
		long k = key.longValue();
		boolean present = containsKey(k);
		V previous = put(k, value);
		return present ? previous : null;
	}

	@Deprecated
	@Override
	public V remove(Object key) {
		if (key == null) {
			return null;
		}
		long k = ((Long) key).longValue();
		return containsKey(k) ? remove(k) : null;
	}

	@Override
	public V apply(long key) {
		return get(key);
	}

	@Override
	public V apply(Long key) {
		return get(key);
	}

	@Override
	public int hashCode() {
		int hash = 0;
		ObjectIterator<Entry<V>> nodes = entryIterator();
		while (nodes.hasNext()) {
			hash += nodes.next().hashCode();
		}
		return hash;
	}

	@Override
	public String toString() {
		StringBuilder result = new StringBuilder("{");
		ObjectIterator<Entry<V>> nodes = entryIterator();
		boolean first = true;
		while (nodes.hasNext()) {
			Entry<V> node = nodes.next();
			if (!first) {
				result.append(", ");
			}
			first = false;
			V value = node.getValue();
			result.append(node.getLongKey()).append("=>").append(value == this ? "(this map)" : value);
		}
		return result.append('}').toString();
	}

	private ObjectIterator<Entry<V>> entryIterator() {
		Node<V>[] slots = table.slots;
		return new ObjectIterator<>() {
			private int index;
			private Node<V> next;
			private Node<V> last;

			@Override
			public boolean hasNext() {
				while (next == null && index < slots.length) {
					Node<V> node = acquire(slots, index++);
					if (node != null && node != DELETED) {
						next = node;
					}
				}
				return next != null;
			}

			@Override
			public Node<V> next() {
				if (!hasNext()) {
					throw new NoSuchElementException();
				}
				Node<V> node = last = next;
				next = null;
				return node;
			}

			@Override
			public void remove() {
				if (!isIteratorOwner.getAsBoolean()) {
					throw new IllegalStateException("Current thread may not remove through this iterator");
				}
				if (last == null) {
					throw new IllegalStateException();
				}
				removeNode(last.key, last);
				last = null;
			}
		};
	}

	private static String viewString(Iterator<?> iterator, Object view) {
		StringBuilder result = new StringBuilder("[");
		boolean first = true;
		while (iterator.hasNext()) {
			if (!first) {
				result.append(", ");
			}
			first = false;
			Object value = iterator.next();
			result.append(value == view ? "(this collection)" : value);
		}
		return result.append(']').toString();
	}

	@SuppressWarnings("unchecked")
	private static <V> Node<V> acquire(Node<V>[] slots, int index) {
		return (Node<V>) SLOT.getAcquire(slots, index);
	}

	private static final class Table<V> {
		private static final long LONG_PHI = 0x9E3779B97F4A7C15L;
		private final Node<V>[] slots;
		private final int shift;
		private final int limit;
		private int used;

		@SuppressWarnings("unchecked")
		private Table(int capacity) {
			slots = (Node<V>[]) new Node<?>[capacity];
			shift = Long.SIZE - Integer.numberOfTrailingZeros(capacity);
			limit = capacity - capacity / 4;
		}

		private int firstSlot(long key) {
			return (int) ((key * LONG_PHI) >>> shift);
		}
	}

	private static final class Node<V> implements Entry<V> {
		private final long key;
		private volatile V value;

		private Node(long key, V value) {
			this.key = key;
			// The release store that publishes this node also publishes its initial value.
			VALUE.set(this, value);
		}

		@Override
		public long getLongKey() {
			return key;
		}

		@Override
		public V getValue() {
			return value;
		}

		@Override
		public V setValue(V replacement) {
			throw new UnsupportedOperationException("Use map.put/replace/replaceAll to change values");
		}

		@Override
		public boolean equals(Object object) {
			return object instanceof Map.Entry<?, ?> entry && entry.getKey() instanceof Long other
				&& key == other.longValue() && Objects.equals(value, entry.getValue());
		}

		@Override
		public int hashCode() {
			return Long.hashCode(key) ^ Objects.hashCode(value);
		}

		@Override
		public String toString() {
			return key + "=" + value;
		}
	}
}
