package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.AbstractLong2ObjectMap;
import it.unimi.dsi.fastutil.longs.AbstractLongSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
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
import java.util.ArrayList;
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
 *  Supports single-writer, multiple-reader scenarios. Modifications to the map via views must also be performed by the write thread.
 *  When transferring write permissions, there must be a happens-before relationship between the two threads.
 * Concurrent reads have weak consistency. After a write is complete,
 * newly initiated reads and traversals will see the complete contents of the current map.
 * Views traverse the hash table in unspecified order.
 * By default, only the thread that created the map can delete entries via an iterator.
 * Entries do not support {@code setValue}; write threads can update values using {@code put}, {@code replace}, or {@code replaceAll}.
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
		public Object[] toArray() {
			return collect(iterator()).toArray();
		}

		@Override
		public <T> T[] toArray(T[] array) {
			return collect(iterator()).toArray(array);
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
			// 显式转换为数组时允许复制元素。此处的流按实际遍历数量确定长度。
			return longStream().toArray();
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
		@Deprecated
		public long[] toLongArray(long[] array) {
			return toArray(array);
		}

		@Override
		public Object[] toArray() {
			return collect(iterator()).toArray();
		}

		@Override
		public <T> T[] toArray(T[] array) {
			return collect(iterator()).toArray(array);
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
	};
	private final ObjectCollection<V> values = new AbstractObjectCollection<>() {
		@Override
		public Object[] toArray() {
			return collect(iterator()).toArray();
		}

		@Override
		public <T> T[] toArray(T[] array) {
			return collect(iterator()).toArray(array);
		}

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
		Node<V>[] slots = table.slots;
		int mask = slots.length - 1;
		int index = (int) HashCommon.mix(key) & mask;
		// 限制探测次数，即使其他线程持续插入，读线程也能结束查找。
		for (int left = slots.length; left > 0; left--, index = (index + 1) & mask) {
			Node<V> node = acquire(slots, index);
			if (node == null) {
				return null;
			}
			if (node != DELETED && node.key == key) {
				return node;
			}
		}
		return null;
	}

	@Override
	public V put(long key, V value) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = (int) HashCommon.mix(key) & mask;
		int deleted = -1;
		// 只有写线程以普通读访问槽位，读线程不会修改槽位。
		for (;;) {
			Node<V> node = slots[index];
			if (node == null) {
				if (deleted < 0 && current.used == current.limit) {
					rebuild(current);
					return put(key, value);
				}
				if (deleted >= 0) {
					index = deleted;
				} else {
					current.used++;
				}
				SLOT.setRelease(slots, index, new Node<>(key, value));
				SIZE.setRelease(this, size + 1);
				return defaultReturnValue();
			}
			if (node == DELETED) {
				if (deleted < 0) {
					deleted = index;
				}
			} else if (node.key == key) {
				V previous = node.value;
				VALUE.setRelease(node, value);
				return previous;
			}
			index = (index + 1) & mask;
		}
	}

	private void rebuild(Table<V> old) {
		int capacity = old.slots.length;
		if (size >= old.limit / 2) {
			if (capacity == 1 << 30) {
				throw new IllegalStateException("Map capacity exhausted");
			}
			capacity *= 2;
		}
		rebuild(old, capacity);
	}

	private void rebuild(Table<V> old, int capacity) {
		Table<V> replacement = new Table<>(capacity);
		for (Node<V> node : old.slots) {
			if (node != null && node != DELETED) {
				int index = (int) HashCommon.mix(node.key) & (capacity - 1);
				while (replacement.slots[index] != null) {
					index = (index + 1) & (capacity - 1);
				}
				replacement.slots[index] = node;
				replacement.used++;
			}
		}
		// 已经在读取旧数组的读者可以继续使用它。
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
		int index = (int) HashCommon.mix(key) & mask;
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
		// 回调可能递归插入当前键、清空表或触发扩容，因此要在回调返回后重新探测。
		// 这次探测同时完成查找和写入。
		return putIfMissing(key, value);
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
			return putIfMissing(key, function.get(key));
		}
		V value = defaultReturnValue();
		node = find(key);
		return node == null ? value : node.value;
	}

	/** 回调结束后只有写线程可以提交；如果键已存在，即使映射值为 null 也保留原值。 */
	private V putIfMissing(long key, V value) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = (int) HashCommon.mix(key) & mask;
		int deleted = -1;
		for (;;) {
			Node<V> node = slots[index];
			if (node == null) {
				if (deleted < 0 && current.used == current.limit) {
					rebuild(current);
					return putIfMissing(key, value);
				}
				if (deleted >= 0) {
					index = deleted;
				} else {
					current.used++;
				}
				SLOT.setRelease(slots, index, new Node<>(key, value));
				SIZE.setRelease(this, size + 1);
				return value;
			}
			if (node == DELETED) {
				if (deleted < 0) {
					deleted = index;
				}
			} else if (node.key == key) {
				return node.value;
			}
			index = (index + 1) & mask;
		}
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

	private static <E> ArrayList<E> collect(Iterator<E> iterator) {
		ArrayList<E> result = new ArrayList<>();
		iterator.forEachRemaining(result::add);
		return result;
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
		private final Node<V>[] slots;
		private final int limit;
		private int used;

		@SuppressWarnings("unchecked")
		private Table(int capacity) {
			slots = (Node<V>[]) new Node<?>[capacity];
			limit = capacity - capacity / 4;
		}
	}

	private static final class Node<V> implements Entry<V> {
		private final long key;
		private volatile V value;

		private Node(long key, V value) {
			this.key = key;
			// 此时只有写线程能看到该节点，稍后对槽位或链表指针的 release 写入会发布这里的修改。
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
