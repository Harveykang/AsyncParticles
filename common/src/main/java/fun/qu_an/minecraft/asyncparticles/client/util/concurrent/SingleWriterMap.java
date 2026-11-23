package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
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
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Supports single-writer, multiple-reader operations.
 * Modifications to the mapping via entries or views must also be performed by the write thread.
 * When transferring write permissions, there must be a happens-before relationship between the two threads.
 * Concurrent reads and views exhibit weak consistency. Once writes have stopped,
 * newly initiated reads will see the complete contents of the current map.
 * Both keys and values may be {@code null}. The {@code hashCode} and {@code equals} results for keys must remain consistent.
 * By default, only the thread that created this map can delete entries via an iterator. Entries do not support {@code setValue}.
 * The writing thread can update values using {@code put}, {@code replace}, or {@code replaceAll}.
 */
public final class SingleWriterMap<K, V> extends AbstractMap<K, V> {
	private static final Table EMPTY_TABLE = new Table(ObjectArrays.EMPTY_ARRAY);
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Object[].class);
	private static final VarHandle VALUE, SIZE;
	private static final Node<?, ?> DELETED;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			VALUE = lookup.findVarHandle(Node.class, "value", Object.class);
			SIZE = lookup.findVarHandle(SingleWriterMap.class, "size", int.class);
			DELETED = new Node<>(null, 0, null);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final BooleanSupplier isIteratorOwner;
	private final int initialCapacity;
	private volatile Table table = EMPTY_TABLE;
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
			return entryIterator();
		}

		@Override
		public int size() {
			return SingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterMap.this.clear();
		}

		@Override
		public boolean contains(Object object) {
			if (!(object instanceof Entry<?, ?> entry)) {
				return false;
			}
			Node<K, V> node = find(entry.getKey());
			return node != null && Objects.equals(node.value, entry.getValue());
		}

		@Override
		public boolean remove(Object object) {
			return object instanceof Entry<?, ?> entry
				&& SingleWriterMap.this.remove(entry.getKey(), entry.getValue());
		}
	}

	private final class KeySet extends AbstractSet<K> {
		@Override
		public Iterator<K> iterator() {
			Iterator<Entry<K, V>> iterator = entryIterator();
			return new Iterator<>() {
				@Override
				public boolean hasNext() {
					return iterator.hasNext();
				}

				@Override
				public K next() {
					return iterator.next().getKey();
				}

				@Override
				public void remove() {
					iterator.remove();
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
			return removeNode(key, null) != null;
		}

		@Override
		public int size() {
			return SingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterMap.this.clear();
		}
	}

	private final class Values extends AbstractCollection<V> {
		@Override
		public Iterator<V> iterator() {
			Iterator<Entry<K, V>> iterator = entryIterator();
			return new Iterator<>() {
				@Override
				public boolean hasNext() {
					return iterator.hasNext();
				}

				@Override
				public V next() {
					return iterator.next().getValue();
				}

				@Override
				public void remove() {
					iterator.remove();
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
			return SingleWriterMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterMap.this.clear();
		}
	}

	public SingleWriterMap() {
		this(ThreadUtil.currentThreadPredicate());
	}

	public SingleWriterMap(BooleanSupplier isIteratorOwner) {
		this(isIteratorOwner, 16);
	}

	public SingleWriterMap(int initialCapacity) {
		this(ThreadUtil.currentThreadPredicate(), initialCapacity);
	}

	public SingleWriterMap(BooleanSupplier isIteratorOwner, int initialCapacity) {
		this.isIteratorOwner = Objects.requireNonNull(isIteratorOwner);
		if (initialCapacity < 4 || Integer.bitCount(initialCapacity) != 1) {
			throw new IllegalArgumentException("Initial capacity must be a power of two and at least 4: " + initialCapacity);
		}
		this.initialCapacity = initialCapacity;
	}

	public SingleWriterMap(Map<? extends K, ? extends V> source) {
		this(ThreadUtil.currentThreadPredicate(), source);
	}

	public SingleWriterMap(BooleanSupplier isIteratorOwner, Map<? extends K, ? extends V> source) {
		this(isIteratorOwner, 16);
		if (!source.isEmpty()) {
			putAll(source);
		}
	}

	@Override
	public int size() {
		return size;
	}

	@Override
	public V get(Object key) {
		Node<K, V> node = find(key);
		return node == null ? null : node.value;
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		Node<K, V> node = find(key);
		return node == null ? fallback : node.value;
	}

	@Override
	public boolean containsKey(Object key) {
		return find(key) != null;
	}

	@Override
	public boolean containsValue(Object value) {
		Object[] slots = table.slots;
		for (int i = 0; i < slots.length; i++) {
			Node<K, V> node = acquire(slots, i);
			if (node != null && node != DELETED && Objects.equals(value, node.value)) {
				return true;
			}
		}
		return false;
	}

	private Node<K, V> find(Object key) {
		Object[] slots = table.slots;
		int hash = Objects.hashCode(key);
		int mask = slots.length - 1;
		int index = HashCommon.mix(hash) & mask;
		for (int left = slots.length; left > 0; left--, index = (index + 1) & mask) {
			Node<K, V> node = acquire(slots, index);
			if (node == null) {
				return null;
			}
			if (node != DELETED && node.hash == hash && Objects.equals(key, node.key)) {
				return node;
			}
		}
		return null;
	}

	@Override
	public V put(K key, V value) {
		Table current = table;
		if (current == EMPTY_TABLE) {
			current = new Table(new Object[initialCapacity]);
			table = current;
		}
		Object[] slots = current.slots;
		int hash = Objects.hashCode(key);
		int mask = slots.length - 1;
		int index = HashCommon.mix(hash) & mask;
		int deleted = -1;
		// 只有写线程使用普通读，读线程不会改动槽位或表的元数据。
		for (; ; ) {
			Node<K, V> node = nodeAt(slots, index);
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
				SLOT.setRelease(slots, index, new Node<>(key, hash, value));
				SIZE.setRelease(this, size + 1);
				return null;
			}
			if (node == DELETED) {
				if (deleted < 0) {
					deleted = index;
				}
			} else if (node.hash == hash && Objects.equals(key, node.key)) {
				return node.replaceValue(value);
			}
			index = (index + 1) & mask;
		}
	}

	private void rebuild(Table old) {
		int capacity = old.slots.length;
		if (size >= old.limit / 2) {
			if (capacity == 1 << 30) {
				throw new IllegalStateException("Map capacity exhausted");
			}
			capacity *= 2;
		}
		rebuild(old, capacity);
	}

	private void rebuild(Table old, int capacity) {
		Table replacement = new Table(new Object[capacity]);
		for (Object slot : old.slots) {
			Node<?, ?> node = (Node<?, ?>) slot;
			if (node != null && node != DELETED) {
				int index = HashCommon.mix(node.hash) & (capacity - 1);
				while (replacement.slots[index] != null) {
					index = (index + 1) & (capacity - 1);
				}
				replacement.slots[index] = node;
				replacement.used++;
			}
		}
		// 所有目标槽位初始化完成后再发布新表。
		table = replacement;
	}

	@Override
	public V remove(Object key) {
		Node<K, V> node = removeNode(key, null);
		return node == null ? null : node.value;
	}

	private Node<K, V> removeNode(Object key, Node<K, V> expected) {
		Table current = table;
		if (current == EMPTY_TABLE) {
			return null;
		}
		Object[] slots = current.slots;
		int hash = Objects.hashCode(key);
		int mask = slots.length - 1;
		int index = HashCommon.mix(hash) & mask;
		for (; ; ) {
			Node<K, V> node = nodeAt(slots, index);
			if (node == null) {
				return null;
			}
			if (node != DELETED && node.hash == hash && Objects.equals(key, node.key)) {
				if (expected != null && node != expected) {
					return null;
				}
				SLOT.setRelease(slots, index, DELETED);
				int remaining = size - 1;
				SIZE.setRelease(this, remaining);
				if (slots.length > initialCapacity && remaining <= slots.length / 8) {
					rebuild(current, slots.length / 2);
				}
				return node;
			}
			index = (index + 1) & mask;
		}
	}

	@Override
	public boolean remove(Object key, Object value) {
		Node<K, V> node = find(key);
		return node != null && Objects.equals(node.value, value) && removeNode(key, node) != null;
	}

	@Override
	public void clear() {
		table = EMPTY_TABLE;
		SIZE.setRelease(this, 0);
	}

	@Override
	public V computeIfAbsent(K key, Function<? super K, ? extends V> function) {
		Objects.requireNonNull(function);
		Node<K, V> node = find(key);
		V value = node == null ? null : node.value;
		if (value != null) {
			return value;
		}
		Node<K, V> before = node;
		value = function.apply(key);
		// 回调可能已更换表或槽位。重新查找以保留回调中递归写入的映射。
		node = find(key);
		if (node != null && (node != before || node.value != null)) {
			return node.value;
		}
		if (value != null) {
			put(key, value);
		}
		return value;
	}

	@Override
	public void replaceAll(BiFunction<? super K, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Object[] slots = table.slots;
		for (int i = 0; i < slots.length; i++) {
			Node<K, V> node = nodeAt(slots, i);
			if (node != null && node != DELETED) {
				VALUE.setRelease(node, function.apply(node.key, node.value));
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

	private Iterator<Entry<K, V>> entryIterator() {
		Object[] slots = table.slots;
		return new Iterator<>() {
			private int index;
			private Node<K, V> next;
			private Node<K, V> last;

			@Override
			public boolean hasNext() {
				while (next == null && index < slots.length) {
					Node<K, V> node = acquire(slots, index++);
					if (node != null && node != DELETED) {
						next = node;
					}
				}
				return next != null;
			}

			@Override
			public Entry<K, V> next() {
				if (!hasNext()) {
					throw new NoSuchElementException();
				}
				last = next;
				next = null;
				return last;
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

	@SuppressWarnings("unchecked")
	private static <K, V> Node<K, V> nodeAt(Object[] slots, int index) {
		return (Node<K, V>) slots[index];
	}

	@SuppressWarnings("unchecked")
	private static <K, V> Node<K, V> acquire(Object[] slots, int index) {
		return (Node<K, V>) SLOT.getAcquire(slots, index);
	}

	private static final class Table {
		private final Object[] slots;
		private final int limit;
		private int used;

		private Table(Object[] slots) {
			this.slots = slots;
			limit = slots.length - slots.length / 4;
		}
	}

	private static final class Node<K, V> implements Entry<K, V> {
		private final K key;
		private final int hash;
		private volatile V value;

		private Node(K key, int hash, V value) {
			this.key = key;
			this.hash = hash;
			// 此时只有写线程能看到该节点，稍后对槽位或链表指针的 release 写入会发布这里的修改。
			VALUE.set(this, value);
		}

		private V replaceValue(V replacement) {
			V previous = value;
			VALUE.setRelease(this, replacement);
			return previous;
		}

		@Override
		public K getKey() {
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
			return object instanceof Entry<?, ?> entry
				&& Objects.equals(key, entry.getKey()) && Objects.equals(value, entry.getValue());
		}

		@Override
		public int hashCode() {
			return hash ^ Objects.hashCode(value);
		}

		@Override
		public String toString() {
			return key + "=" + value;
		}
	}
}
