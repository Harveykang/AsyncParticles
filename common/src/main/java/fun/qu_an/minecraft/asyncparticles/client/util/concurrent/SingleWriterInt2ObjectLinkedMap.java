package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.AbstractObjectCollection;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectSpliterator;
import it.unimi.dsi.fastutil.objects.ObjectSpliterators;
import net.minecraft.world.level.entity.EntityAccess;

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
import java.util.function.IntFunction;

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
public final class SingleWriterInt2ObjectLinkedMap<V> extends AbstractInt2ObjectMap<V> {
	private static final int MIN_CAPACITY = 16;
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Node[].class);
	private static final VarHandle VALUE, SIZE, DEFAULT, HEAD, NEXT;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			VALUE = lookup.findVarHandle(Node.class, "value", Object.class);
			SIZE = lookup.findVarHandle(SingleWriterInt2ObjectLinkedMap.class, "size", int.class);
			HEAD = lookup.findVarHandle(SingleWriterInt2ObjectLinkedMap.class, "head", Node.class);
			NEXT = lookup.findVarHandle(Node.class, "next", Node.class);
			DEFAULT = lookup.findVarHandle(SingleWriterInt2ObjectLinkedMap.class, "defRetValue", Object.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final BooleanSupplier isIteratorOwner;
	private volatile Table<V> table = new Table<>(MIN_CAPACITY);
	@SuppressWarnings("unused")
	private volatile int size;
	private volatile Node<V> head;
	private Node<V> tail;
	private EntrySet entries;
	private KeySet keys;
	private ValueCollection values;

	public SingleWriterInt2ObjectLinkedMap(BooleanSupplier isIteratorOwner, Int2ObjectMap<? extends V> source) {
		this.isIteratorOwner = isIteratorOwner;
		defaultReturnValue(source.defaultReturnValue());
		putAll(source);
	}

	public SingleWriterInt2ObjectLinkedMap(Int2ObjectMap<? extends V> source) {
		this(ThreadUtil.currentThreadPredicate(), source);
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
	public V get(int key) {
		Node<V> node = find(key);
		return node == null ? defaultReturnValue() : node.value;
	}

	@Override
	public V get(Object key) {
		if (key == null) {
			return null;
		}
		Node<V> node = find(((Integer) key).intValue());
		return node == null ? null : node.value;
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		if (key == null) {
			return fallback;
		}
		Node<V> node = find(((Integer) key).intValue());
		return node == null ? fallback : node.value;
	}

	@Override
	public V getOrDefault(int key, V fallback) {
		Node<V> node = find(key);
		return node == null ? fallback : node.value;
	}

	@Override
	public boolean containsKey(int key) {
		return find(key) != null;
	}

	@Override
	public boolean containsValue(Object value) {
		OrderedCursor nodes = new OrderedCursor();
		while (nodes.hasNext()) {
			if (Objects.equals(value, nodes.nextNode().value)) {
				return true;
			}
		}
		return false;
	}

	private Node<V> find(int key) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		long moveVersion = current.moveVersion;
		int mask = slots.length - 1;
		int index = HashCommon.mix(key) & mask;
		// Bound the probe count so readers finish even if the writer keeps inserting.
		for (int left = slots.length; left > 0; left--, index = (index + 1) & mask) {
			Node<V> node = acquire(slots, index);
			if (node == null) {
				break;
			}
			if (node.key == key) {
				return node;
			}
		}
		VarHandle.acquireFence();
		if ((moveVersion & 1) != 0 || moveVersion != current.moveVersion) {
			// A concurrent removal may have shifted the key into a slot we already checked.
			OrderedCursor nodes = new OrderedCursor();
			while (nodes.hasNext()) {
				Node<V> node = nodes.nextNode();
				if (node.key == key) {
					return node;
				}
			}
		}
		return null;
	}

	@Override
	public V put(int key, V value) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = HashCommon.mix(key) & mask;
		// The sole writer can read slots with plain loads.
		for (; ; ) {
			Node<V> node = slots[index];
			if (node == null) {
				int size = this.size;
				if (size == current.limit) {
					if (slots.length == 1 << 30) {
						throw new IllegalStateException("Map capacity exhausted");
					}
					rehash(slots.length * 2);
					return put(key, value);
				}
				Node<V> inserted = new Node<>(key, value);
				inserted.previous = tail;
				if (tail == null) {
					HEAD.setRelease(this, inserted);
				} else {
					NEXT.setRelease(tail, inserted);
				}
				tail = inserted;
				SLOT.setRelease(slots, index, inserted);
				SIZE.setRelease(this, size + 1);
				return defaultReturnValue();
			}
			if (node.key == key) {
				V previous = node.value;
				VALUE.setRelease(node, value);
				return previous;
			}
			index = (index + 1) & mask;
		}
	}

	private void rehash(int capacity) {
		Table<V> replacement = new Table<>(capacity);
		int mask = capacity - 1;
		for (Node<V> node = head; node != null; node = node.next) {
			int index = HashCommon.mix(node.key) & mask;
			while (replacement.slots[index] != null) {
				index = (index + 1) & mask;
			}
			replacement.slots[index] = node;
		}
		table = replacement;
	}

	@Override
	public V remove(int key) {
		Node<V> node = removeNode(key, null);
		return node == null ? defaultReturnValue() : node.value;
	}

	private Node<V> removeNode(int key, Node<V> expected) {
		Table<V> current = table;
		Node<V>[] slots = current.slots;
		int mask = slots.length - 1;
		int index = HashCommon.mix(key) & mask;
		for (; ; ) {
			Node<V> node = slots[index];
			if (node == null) {
				return null;
			}
			if (node.key == key) {
				if (expected != null && node != expected) {
					return null;
				}
				if (current.moveVersion == Long.MAX_VALUE - 1) {
					rehash(slots.length);
					return removeNode(key, expected);
				}
				closeHole(current, index);
				unlink(node);
				int newSize = size - 1;
				SIZE.setRelease(this, newSize);
				if (slots.length > MIN_CAPACITY && newSize <= (slots.length >>> 4)) {
					rehash(slots.length / 2);
				}
				return node;
			}
			index = (index + 1) & mask;
		}
	}

	private static <V> void closeHole(Table<V> table, int hole) {
		Node<V>[] slots = table.slots;
		int mask = slots.length - 1;
		long moveVersion = table.moveVersion;
		boolean moving = false;
		for (int i = (hole + 1) & mask; ; i = (i + 1) & mask) {
			Node<V> node = slots[i];
			if (node == null) {
				break;
			}
			int home = HashCommon.mix(node.key) & mask;
			// Move only entries whose probe sequence crosses the empty slot.
			if (((hole - home) & mask) < ((i - home) & mask)) {
				if (!moving) {
					moving = true;
					table.moveVersion = moveVersion + 1;
				}
				SLOT.setRelease(slots, hole, node);
				hole = i;
			}
		}
		SLOT.setRelease(slots, hole, null);
		if (moving) {
			table.moveVersion = moveVersion + 2;
		}
	}

	@Override
	public boolean remove(int key, Object value) {
		Node<V> node = find(key);
		return node != null && Objects.equals(node.value, value) && removeNode(key, node) != null;
	}

	@Override
	public void clear() {
		table = new Table<>(MIN_CAPACITY);
		HEAD.setRelease(this, null);
		tail = null;
		SIZE.setRelease(this, 0);
	}

	@Override
	public V computeIfAbsent(int key, IntFunction<? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		if (node != null) {
			return node.value;
		}
		V value = function.apply(key);
		// The callback may insert this or another key, clear the table, or trigger a resize.
		node = find(key);
		if (node != null) {
			return node.value;
		}
		put(key, value);
		return value;
	}

	@Override
	public V computeIfAbsent(int key, Int2ObjectFunction<? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		if (node != null) {
			return node.value;
		}
		boolean present = function.containsKey(key);
		V value = present ? function.get(key) : defaultReturnValue();
		node = find(key);
		if (node != null) {
			return node.value;
		}
		if (present) {
			put(key, value);
		}
		return value;
	}

	@Override
	public V computeIfAbsent(Integer key, Function<? super Integer, ? extends V> function) {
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
			put(key.intValue(), value);
		}
		return value;
	}

	@Override
	public V computeIfPresent(int key, BiFunction<? super Integer, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Node<V> node = find(key);
		V previous = node == null ? null : node.value;
		if (previous == null) {
			return defaultReturnValue();
		}
		return putOrRemove(key, function.apply(key, previous));
	}

	@Override
	public V merge(int key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		Objects.requireNonNull(value);
		Node<V> node = find(key);
		V previous = node == null ? null : node.value;
		return putOrRemove(key, previous == null ? value : function.apply(previous, value));
	}

	private V putOrRemove(int key, V value) {
		if (value == null) {
			remove(key);
			return defaultReturnValue();
		}
		put(key, value);
		return value;
	}

	@Override
	public void replaceAll(BiFunction<? super Integer, ? super V, ? extends V> function) {
		Objects.requireNonNull(function);
		OrderedCursor cursor = new OrderedCursor();
		while (cursor.hasNext()) {
			Node<V> node = cursor.nextNode();
			VALUE.setRelease(node, function.apply(node.key, node.value));
		}
	}

	@Override
	public ObjectSet<Entry<V>> int2ObjectEntrySet() {
		EntrySet view = entries;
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
	public IntSet keySet() {
		KeySet view = keys;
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
	public ValueCollection values() {
		ValueCollection view = values;
		if (view != null) {
			return view;
		}
		synchronized (this) {
			if (values == null) {
				values = new ValueCollection();
			}
			return values;
		}
	}

	/*
	 * Preserve fastutil's method delegation.
	 */
	@Deprecated
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Override
	public ObjectSet<Map.Entry<Integer, V>> entrySet() {
		return (ObjectSet) int2ObjectEntrySet();
	}

	@Deprecated
	@Override
	public V computeIfAbsentPartial(int key, Int2ObjectFunction<? extends V> function) {
		return computeIfAbsent(key, function);
	}

	@Deprecated
	@Override
	public boolean containsKey(Object key) {
		return key != null && containsKey(((Integer) key).intValue());
	}

	@Deprecated
	@Override
	public V put(Integer key, V value) {
		int k = key.intValue();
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
		int k = ((Integer) key).intValue();
		return containsKey(k) ? remove(k) : null;
	}

	@Override
	public V apply(int key) {
		return get(key);
	}

	@Override
	public V apply(Integer key) {
		return get((Object) key);
	}

	private void unlink(Node<V> node) {
		Node<V> previous = node.previous;
		Node<V> next = node.next;
		if (previous == null) {
			HEAD.setRelease(this, next);
		} else {
			NEXT.setRelease(previous, next);
		}
		if (next == null) {
			tail = previous;
		} else {
			next.previous = previous;
		}
		node.previous = null;
		// Readers can still follow this node's original successor.
	}

	@Override
	public int hashCode() {
		int hash = 0;
		OrderedCursor nodes = new OrderedCursor();
		while (nodes.hasNext()) {
			hash += nodes.nextNode().hashCode();
		}
		return hash;
	}

	@Override
	public String toString() {
		StringBuilder result = new StringBuilder("{");
		OrderedCursor nodes = new OrderedCursor();
		boolean first = true;
		while (nodes.hasNext()) {
			Node<V> node = nodes.nextNode();
			if (!first) {
				result.append(", ");
			}
			first = false;
			V value = node.value;
			result.append(node.key).append("=>").append(value == this ? "(this map)" : value);
		}
		return result.append('}').toString();
	}

	private class OrderedCursor {
		private final BooleanSupplier isIteratorOwner;
		// Bound the traversal so concurrent appends cannot keep the cursor alive indefinitely.
		private int remaining = size;
		private Node<V> cursor = head;
		private Node<V> last;

		private OrderedCursor() {
			this.isIteratorOwner = SingleWriterInt2ObjectLinkedMap.this.isIteratorOwner;
		}

		private OrderedCursor(BooleanSupplier isIteratorOwner) {
			this.isIteratorOwner = isIteratorOwner;
		}

		public final boolean hasNext() {
			return remaining > 0 && cursor != null;
		}

		final Node<V> nextNode() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			remaining--;
			Node<V> node = last = cursor;
			// An existing cursor may still return this node. Keep its key, value, and successor intact.
			// New cursors start at the current head.
			cursor = node.next;
			return node;
		}

		public final void remove() {
			if (isIteratorOwner == null) {
				throw new UnsupportedOperationException();
			}
			if (!isIteratorOwner.getAsBoolean()) {
				throw new IllegalStateException("Current thread may not remove through this iterator");
			}
			if (last == null) {
				throw new IllegalStateException();
			}
			removeNode(last.key, last);
			last = null;
		}
	}

	private final class ValueIterator extends OrderedCursor implements ObjectIterator<V> {
		private ValueIterator() {
			super();
		}

		private ValueIterator(BooleanSupplier isIteratorOwner) {
			super(isIteratorOwner);
		}

		@Override
		public V next() {
			return nextNode().value;
		}
	}

	private final class EntryIterator extends OrderedCursor implements ObjectIterator<Entry<V>> {
		private EntryIterator() {
			super();
		}

		private EntryIterator(BooleanSupplier isIteratorOwner) {
			super(isIteratorOwner);
		}

		@Override
		public Entry<V> next() {
			return nextNode();
		}
	}

	private final class KeyIterator extends OrderedCursor implements IntIterator {
		private KeyIterator() {
			super();
		}

		private KeyIterator(BooleanSupplier isIteratorOwner) {
			super(isIteratorOwner);
		}

		@Override
		public int nextInt() {
			return nextNode().key;
		}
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
		private volatile long moveVersion;

		@SuppressWarnings("unchecked")
		private Table(int capacity) {
			slots = (Node<V>[]) new Node<?>[capacity];
			limit = capacity >>> 2;
		}
	}

	private static final class Node<V> implements Entry<V> {
		private final int key;
		private volatile V value;
		private Node<V> previous;
		private volatile Node<V> next;

		private Node(int key, V value) {
			this.key = key;
			// A release store to the slot or link publishes this node's initial value.
			VALUE.set(this, value);
		}

		@Override
		public int getIntKey() {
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
			return object instanceof Map.Entry<?, ?> entry && entry.getKey() instanceof Integer other
				&& key == other.intValue() && Objects.equals(value, entry.getValue());
		}

		@Override
		public int hashCode() {
			return Integer.hashCode(key) ^ Objects.hashCode(value);
		}

		@Override
		public String toString() {
			return key + "=" + value;
		}
	}

	public class EntrySet extends AbstractObjectSet<Entry<V>> {
		@Override
		public int hashCode() {
			return SingleWriterInt2ObjectLinkedMap.this.hashCode();
		}

		@Override
		public String toString() {
			return viewString(iterator(), this);
		}

		@Override
		public ObjectSpliterator<Entry<V>> spliterator() {
			return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT | Spliterator.ORDERED);
		}

		@Override
		public ObjectIterator<Entry<V>> iterator() {
			return new EntryIterator();
		}

		public ObjectIterator<Entry<V>> readOnlyIterator() {
			return new EntryIterator(null);
		}

		@Override
		public int size() {
			return SingleWriterInt2ObjectLinkedMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterInt2ObjectLinkedMap.this.clear();
		}

		@Override
		public boolean contains(Object object) {
			if (!(object instanceof Map.Entry<?, ?> entry) || !(entry.getKey() instanceof Integer key)) {
				return false;
			}
			Node<V> node = find(key);
			return node != null && Objects.equals(node.value, entry.getValue());
		}

		@Override
		public boolean remove(Object object) {
			return object instanceof Map.Entry<?, ?> entry && entry.getKey() instanceof Integer key
				&& SingleWriterInt2ObjectLinkedMap.this.remove(key.intValue(), entry.getValue());
		}
	}

	public class KeySet extends AbstractIntSet {
		@Override
		public int hashCode() {
			int hash = 0;
			IntIterator iterator = iterator();
			while (iterator.hasNext()) {
				hash += Integer.hashCode(iterator.nextInt());
			}
			return hash;
		}

		@Override
		public int[] toIntArray() {
			return IntIterators.unwrap(iterator());
		}

		@Override
		public int[] toArray(int[] array) {
			int[] actual = toIntArray();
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
		public IntSpliterator spliterator() {
			return IntSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT | Spliterator.ORDERED);
		}

		@Override
		public IntIterator iterator() {
			return new KeyIterator();
		}

		public IntIterator readOnlyIterator() {
			return new KeyIterator(null);
		}

		@Override
		public boolean contains(int key) {
			return containsKey(key);
		}

		@Override
		public boolean remove(int key) {
			return removeNode(key, null) != null;
		}

		@Override
		public int size() {
			return SingleWriterInt2ObjectLinkedMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterInt2ObjectLinkedMap.this.clear();
		}

		/*
		 * Preserve fastutil's method delegation.
		 */
		@Deprecated
		@Override
		public int[] toIntArray(int[] array) {
			return toArray(array);
		}

		@Deprecated
		@Override
		public boolean rem(int key) {
			return remove(key);
		}

		@Deprecated
		@Override
		public boolean contains(Object key) {
			return key != null && contains(((Integer) key).intValue());
		}

		@Deprecated
		@Override
		public boolean remove(Object key) {
			return key != null && rem(((Integer) key).intValue());
		}
	}

	public class ValueCollection extends AbstractObjectCollection<V> {
		@Override
		public String toString() {
			return viewString(iterator(), this);
		}

		@Override
		public ObjectSpliterator<V> spliterator() {
			return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT | Spliterator.ORDERED);
		}

		@Override
		public ObjectIterator<V> iterator() {
			return new ValueIterator();
		}

		public Iterator<V> readOnlyIterator() {
			return new ValueIterator(null);
		}

		@Override
		public boolean contains(Object value) {
			return containsValue(value);
		}

		@Override
		public int size() {
			return SingleWriterInt2ObjectLinkedMap.this.size();
		}

		@Override
		public void clear() {
			SingleWriterInt2ObjectLinkedMap.this.clear();
		}
	}
}
