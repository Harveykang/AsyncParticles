package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.AbstractObjectCollection;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectArrays;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectSpliterator;
import it.unimi.dsi.fastutil.objects.ObjectSpliterators;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Spliterator;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Supports single-writer, multiple-reader operations.
 * Modifications to the mapping via entries or views must also be performed by the write thread.
 * When transferring write permissions, the writer predicate must follow the handoff and the two threads must establish a happens-before relationship.
 * Concurrent reads and views exhibit weak consistency. Once writes have stopped,
 * newly initiated reads will see the complete contents of the current map.
 * A traversal may visit a key again if it is removed and reinserted during that traversal.
 * The primitive key is spread as in {@link SingleWriterMap}. Views traverse ascending buckets, then their chains.
 * Mutations invoke the configured write callback. Entries do not support {@code setValue}. Only the writer may remove through an iterator.
 */
public final class CheckedSingleWriterInt2ObjectMap<V> extends AbstractInt2ObjectMap<V> {
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Object[].class);
	private static final VarHandle TABLE, NEXT, VALUE, SIZE, DEFAULT;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			TABLE = lookup.findVarHandle(CheckedSingleWriterInt2ObjectMap.class, "table", Object[].class);
			NEXT = lookup.findVarHandle(LinkNode.class, "next", Node.class);
			VALUE = lookup.findVarHandle(Node.class, "value", Object.class);
			DEFAULT = lookup.findVarHandle(CheckedSingleWriterInt2ObjectMap.class, "defRetValue", Object.class);
			SIZE = lookup.findVarHandle(CheckedSingleWriterInt2ObjectMap.class, "size", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private final BooleanSupplier isWriterThread;
	private final Runnable beforeWrite;
	private final int initialBucketCount;
	private volatile Object[] table = ObjectArrays.EMPTY_ARRAY;
	private volatile int size;
	private EntrySet entries;
	private KeySet keys;
	private ValueCollection values;

	/** The callback may diagnose a write or throw before changing the table. */
	public CheckedSingleWriterInt2ObjectMap(BooleanSupplier isWriterThread, Runnable beforeWrite, int expectCapacity) {
		this.isWriterThread = Objects.requireNonNull(isWriterThread);
		this.beforeWrite = Objects.requireNonNull(beforeWrite);
		this.initialBucketCount = HashTableCapacity.forExpectedSize(expectCapacity);
	}

	public CheckedSingleWriterInt2ObjectMap(BooleanSupplier isWriterThread, Runnable beforeWrite, Int2ObjectMap<? extends V> source) {
		this(isWriterThread, beforeWrite, 0);
		DEFAULT.setRelease(this, source.defaultReturnValue());
		putAllUnchecked(source);
	}

	@Override
	public void defaultReturnValue(V value) {
		beforeWrite.run();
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
		if (!ThreadUtil.X86 && isWriterThread.getAsBoolean()) {
			Node<V> node = find(key, true);
			return node == null ? defaultReturnValue() : node.getPlainValue();
		}
		Node<V> node = find(key);
		return node == null ? defaultReturnValue() : node.getValue();
	}

	@Override
	public V getOrDefault(int key, V fallback) {
		if (!ThreadUtil.X86 && isWriterThread.getAsBoolean()) {
			Node<V> node = find(key, true);
			return node == null ? fallback : node.getPlainValue();
		}
		Node<V> node = find(key);
		return node == null ? fallback : node.getValue();
	}

	@Override
	public V get(Object key) {
		return getOrDefault(key, null);
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		return key == null ? fallback : getOrDefault(((Integer) key).intValue(), fallback);
	}

	@Override
	public boolean containsKey(int key) {
		return find(key, !ThreadUtil.X86 && isWriterThread.getAsBoolean()) != null;
	}

	@Override
	public boolean containsValue(Object value) {
		Object[] buckets = table;
		for (int i = 0; i < buckets.length; i++) {
			for (Node<V> b = bucketAt(buckets, i, false); b != null; b = b.next(false)) {
				if (Objects.equals(value, b.getValue())) {
					return true;
				}
			}
		}
		return false;
	}

	private static int hash(int key) {
		return key ^ (key >>> 16);
	}

	private Node<V> find(int key) {
		return find(key, false);
	}

	private Node<V> find(int key, boolean plain) {
		Object[] buckets = plain ? (Object[]) TABLE.get(this) : table;
		if (buckets.length == 0) {
			return null;
		}
		int hash = hash(key);
		return findInBucket(bucketAt(buckets, hash & (buckets.length - 1), plain), key, plain);
	}

	private static <V> Node<V> findInBucket(Node<V> head, int key, boolean plain) {
		for (Node<V> b = head; b != null; b = b.next(plain)) {
			if (key == b.key) {
				return b;
			}
		}
		return null;
	}

	private Node<V> writerBucket(int hash) {
		Object[] buckets = (Object[]) TABLE.get(this);
		return buckets.length == 0 ? null : bucketAt(buckets, hash & (buckets.length - 1), true);
	}

	@Override
	public V put(int key, V value) {
		beforeWrite.run();
		return putUnchecked(key, value);
	}

	private V putUnchecked(int key, V value) {
		int hash = hash(key);
		Node<V> head = writerBucket(hash);
		Node<V> existing = findInBucket(head, key, true);
		if (existing != null) {
			return existing.replaceValue(value);
		}
		insertAbsent(key, value, hash, head);
		return defaultReturnValue();
	}

	private void insertAbsent(int key, V value, int hash, Node<V> head) {
		Object[] buckets = (Object[]) TABLE.get(this);
		int count = size;
		if (buckets.length == 0) {
			buckets = new Object[initialBucketCount];
			table = buckets;
		} else if (count == buckets.length - (buckets.length >>> 2) && buckets.length < HashTableCapacity.MAX_BUCKET_COUNT) {
			buckets = resize(buckets, buckets.length * 2);
			head = bucketAt(buckets, hash & (buckets.length - 1), true);
		}
		SLOT.setRelease(buckets, hash & (buckets.length - 1), newNode(key, value, head));
		SIZE.setRelease(this, count + 1);
	}

	private Object[] resize(Object[] old, int capacity) {
		Object[] replacement = new Object[capacity];
		int mask = capacity - 1;
		for (int i = 0; i < old.length; i++) {
			Node<V> head = bucketAt(old, i, true);
			if (head == null) {
				continue;
			}
			// Reuse the trailing run in its new bucket without changing links visible to old readers.
			Node<V> tail = head;
			int index = hash(head.key) & mask;
			if (capacity > old.length) {
				for (Node<V> n = head.next(true); n != null; n = n.next(true)) {
					int destination = hash(n.key) & mask;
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
			for (Node<V> n = head; n != tail; n = n.next(true)) {
				index = hash(n.key) & mask;
				replacement[index] = newNode(n.key, n.sharedValue(), bucketAt(replacement, index, true));
			}
		}
		table = replacement;
		return replacement;
	}

	@Override
	public V remove(int key) {
		beforeWrite.run();
		Node<V> node = removeNode(key, null);
		return node == null ? defaultReturnValue() : node.getPlainValue();
	}

	private Node<V> removeNode(int key, Node<V> expected) {
		Object[] buckets = table;
		if (buckets.length == 0) {
			return null;
		}
		int hash = hash(key);
		int index = hash & (buckets.length - 1);
		Node<V> previous = null;
		for (Node<V> b = bucketAt(buckets, index, true); b != null; b = b.next(true)) {
			if (key == b.key) {
				if (expected != null && !b.sameEntry(expected)) {
					return null;
				}
				if (previous == null) {
					SLOT.setRelease(buckets, index, b.next(true));
				} else {
					NEXT.setRelease((LinkNode<V>) previous, b.next(true));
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
	public boolean remove(int key, Object value) {
		beforeWrite.run();
		return removeIfEqual(key, value);
	}

	private boolean removeIfEqual(int key, Object value) {
		Node<V> node = find(key);
		return node != null && Objects.equals(node.getPlainValue(), value) && removeNode(key, node) != null;
	}

	@Override
	public void clear() {
		beforeWrite.run();
		table = ObjectArrays.EMPTY_ARRAY;
		SIZE.setRelease(this, 0);
	}

	@Override
	public V computeIfAbsent(int key, IntFunction<? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Node<V> node = find(key, true);
		if (node != null) {
			return node.getPlainValue();
		}
		V value = function.apply(key);
		// The callback may insert this or another key, clear the table, or trigger a resize.
		node = find(key, true);
		if (node != null) {
			return node.getPlainValue();
		}
		putUnchecked(key, value);
		return value;
	}

	@Override
	public V computeIfAbsent(int key, Int2ObjectFunction<? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Node<V> node = find(key, true);
		if (node != null) {
			return node.getPlainValue();
		}
		boolean present = function.containsKey(key);
		V value = present ? function.get(key) : defaultReturnValue();
		node = find(key, true);
		if (node != null) {
			return node.getPlainValue();
		}
		if (present) {
			putUnchecked(key, value);
		}
		return value;
	}

	@Override
	public V computeIfAbsent(Integer key, Function<? super Integer, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		int hash = hash(key);
		Node<V> before = findInBucket(writerBucket(hash), key, true);
		V value = before == null ? null : before.getPlainValue();
		if (value != null) {
			return value;
		}
		value = function.apply(key);
		// Recheck the current bucket to preserve any mapping installed by the callback.
		Node<V> head = writerBucket(hash);
		Node<V> node = findInBucket(head, key, true);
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

	@Override
	public V computeIfPresent(int key, BiFunction<? super Integer, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Node<V> node = find(key, true);
		V previous = node == null ? null : node.getPlainValue();
		if (previous == null) {
			return defaultReturnValue();
		}
		return putOrRemove(key, function.apply(key, previous));
	}

	@Override
	public V merge(int key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Objects.requireNonNull(value);
		Node<V> node = find(key, true);
		V previous = node == null ? null : node.getPlainValue();
		return putOrRemove(key, previous == null ? value : function.apply(previous, value));
	}

	private V putOrRemove(int key, V value) {
		if (value == null) {
			removeNode(key, null);
			return defaultReturnValue();
		}
		putUnchecked(key, value);
		return value;
	}

	@Override
	public V putIfAbsent(int key, V value) {
		beforeWrite.run();
		int hash = hash(key);
		Node<V> head = writerBucket(hash);
		Node<V> node = findInBucket(head, key, true);
		if (node != null) {
			return node.getPlainValue();
		}
		insertAbsent(key, value, hash, head);
		return defaultReturnValue();
	}

	@Override
	public V putIfAbsent(Integer key, V value) {
		beforeWrite.run();
		V previous = get((Object) key);
		if (previous == null) {
			putUnchecked(key, value);
		}
		return previous;
	}

	@Override
	public boolean remove(Object key, Object value) {
		beforeWrite.run();
		return key != null && removeIfEqual(((Integer) key).intValue(), value);
	}

	@Override
	public V replace(int key, V value) {
		beforeWrite.run();
		Node<V> node = find(key, true);
		return node == null ? defaultReturnValue() : node.replaceValue(value);
	}

	@Override
	public V replace(Integer key, V value) {
		beforeWrite.run();
		Node<V> node = key == null ? null : find(key, true);
		return node == null ? null : node.replaceValue(value);
	}

	@Override
	public boolean replace(int key, V oldValue, V newValue) {
		beforeWrite.run();
		return replaceIfEqual(key, oldValue, newValue);
	}

	@Override
	public boolean replace(Integer key, V oldValue, V newValue) {
		beforeWrite.run();
		return key != null && replaceIfEqual(key, oldValue, newValue);
	}

	@Override
	public V compute(int key, BiFunction<? super Integer, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Node<V> node = find(key, true);
		V fallback = defaultReturnValue();
		V value = function.apply(key, node == null ? null : node.getPlainValue());
		if (value == null) {
			if (node != null) {
				removeNode(key, null);
			}
			return fallback;
		}
		putUnchecked(key, value);
		return value;
	}

	@Override
	public V compute(Integer key, BiFunction<? super Integer, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		V previous = get((Object) key);
		V value = function.apply(key, previous);
		if (value != null) {
			putUnchecked(key, value);
		} else if (previous != null || containsKey((Object) key)) {
			removeNode(key, null);
		}
		return value;
	}

	@Override
	public V computeIfPresent(Integer key, BiFunction<? super Integer, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		V previous = get((Object) key);
		if (previous == null) {
			return null;
		}
		V value = function.apply(key, previous);
		putOrRemove(key, value);
		return value;
	}

	@Override
	public V merge(Integer key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Objects.requireNonNull(value);
		V previous = get((Object) key);
		V result = previous == null ? value : function.apply(previous, value);
		putOrRemove(key, result);
		return result;
	}

	private boolean replaceIfEqual(int key, V oldValue, V newValue) {
		Node<V> node = find(key, true);
		if (node == null || !Objects.equals(node.getPlainValue(), oldValue)) {
			return false;
		}
		putUnchecked(key, newValue);
		return true;
	}

	@Override
	public void replaceAll(BiFunction<? super Integer, ? super V, ? extends V> function) {
		beforeWrite.run();
		Objects.requireNonNull(function);
		Object[] buckets = table;
		for (int i = 0; i < buckets.length; i++) {
			for (Node<V> b = bucketAt(buckets, i, true); b != null; b = b.next(true)) {
				b.replaceValue(function.apply(b.key, b.getPlainValue()));
			}
		}
	}

	@Override
	public void putAll(Map<? extends Integer, ? extends V> source) {
		beforeWrite.run();
		putAllUnchecked(source);
	}

	private void putAllUnchecked(Map<? extends Integer, ? extends V> source) {
		int mappings = source.size();
		if (mappings == 0) {
			return;
		}
		if (table.length == 0) {
			table = new Object[Math.max(initialBucketCount, HashTableCapacity.forExpectedSize(mappings))];
		}
		if (source instanceof Int2ObjectMap<?>) {
			@SuppressWarnings("unchecked")
			var primitive = (Int2ObjectMap<? extends V>) source;
			var iterator = Int2ObjectMaps.fastIterator(primitive);
			while (iterator.hasNext()) {
				var entry = iterator.next();
				putUnchecked(entry.getIntKey(), entry.getValue());
			}
		} else {
			for (var entry : source.entrySet()) {
				putUnchecked(entry.getKey(), entry.getValue());
			}
		}
	}

	@Override
	public EntrySet int2ObjectEntrySet() {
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
	public KeySet keySet() {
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
		beforeWrite.run();
		int k = key.intValue();
		boolean present = containsKey(k);
		V previous = putUnchecked(k, value);
		return present ? previous : null;
	}

	@Deprecated
	@Override
	public V remove(Object key) {
		beforeWrite.run();
		if (key == null) {
			return null;
		}
		Node<V> node = removeNode(((Integer) key).intValue(), null);
		return node == null ? null : node.getPlainValue();
	}

	@Override
	public V apply(int key) {
		return get(key);
	}

	@Override
	public V apply(Integer key) {
		return get((Object) key);
	}

	@Override
	public int hashCode() {
		int hash = 0;
		TableCursor nodes = new TableCursor();
		while (nodes.hasNext()) {
			hash += nodes.nextNode().hashCode();
		}
		return hash;
	}

	@Override
	public String toString() {
		StringBuilder result = new StringBuilder("{");
		TableCursor nodes = new TableCursor();
		boolean first = true;
		while (nodes.hasNext()) {
			Node<V> node = nodes.nextNode();
			if (!first) {
				result.append(", ");
			}
			first = false;
			V value = node.getValue();
			result.append(node.key).append("=>").append(value == this ? "(this map)" : value);
		}
		return result.append('}').toString();
	}

	private class TableCursor {
		private final Object[] buckets = table;
		private int index;
		private Node<V> next;
		private Node<V> last;
		private final BooleanSupplier iteratorOwner;

		private TableCursor() {
			this(isWriterThread);
		}

		private TableCursor(BooleanSupplier iteratorOwner) {
			this.iteratorOwner = iteratorOwner;
		}

		public final boolean hasNext() {
			while (next == null && index < buckets.length) {
				next = bucketAt(buckets, index++, false);
			}
			return next != null;
		}

		final Node<V> nextNode() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			last = next;
			next = next.next(false);
			return last;
		}

		public final void remove() {
			beforeWrite.run();
			removeLast();
		}

		final void removeLast() {
			if (iteratorOwner == null) {
				throw new UnsupportedOperationException();
			}
			if (!iteratorOwner.getAsBoolean()) {
				throw new IllegalStateException("Current thread may not remove through this iterator");
			}
			if (last == null) {
				throw new IllegalStateException();
			}
			removeNode(last.key, last);
			last = null;
		}
	}

	private final class ValueIterator extends TableCursor implements ObjectIterator<V> {
		private ValueIterator() {
			super();
		}

		private ValueIterator(BooleanSupplier isIteratorOwner) {
			super(isIteratorOwner);
		}

		@Override
		public V next() {
			return nextNode().getValue();
		}
	}

	private final class EntryIterator extends TableCursor implements ObjectIterator<Entry<V>> {
		private EntryIterator(BooleanSupplier isIteratorOwner) {
			super(isIteratorOwner);
		}

		@Override
		public Entry<V> next() {
			return nextNode();
		}
	}

	private final class KeyIterator extends TableCursor implements IntIterator {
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
	private static <V> Node<V> bucketAt(Object[] buckets, int index, boolean plain) {
		return (Node<V>) (plain ? buckets[index] : SLOT.getAcquire(buckets, index));
	}

	private static <V> Node<V> newNode(int key, Object value, Node<V> next) {
		return next == null ? new Node<>(key, value) : new LinkNode<>(key, value, next);
	}

	private static final class LinkNode<V> extends Node<V> {
		private Node<V> next;

		private LinkNode(int key, Object value, Node<V> next) {
			super(key, value);
			this.next = next;
		}
	}

	// Only nodes copied during a resize need a shared value, so retained entries keep their identity and updates.
	private static final class SharedValue<V> extends AtomicReference<V> {
		private SharedValue(V value) {
			super(value);
		}
	}

	private static class Node<V> implements Entry<V> {
		private final int key;
		private volatile Object value;

		private Node(int key, Object value) {
			this.key = key;
			VALUE.set(this, value);
		}

		@SuppressWarnings("unchecked")
		private Node<V> next(boolean plain) {
			if (this instanceof LinkNode<V> link) {
				return plain ? link.next : (Node<V>) NEXT.getAcquire(link);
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

		private boolean sameEntry(Node<V> other) {
			if (this == other) {
				return true;
			}
			Object state = VALUE.get(this);
			return other != null && state instanceof SharedValue<?> && state == VALUE.get(other);
		}

		@Override
		public int getIntKey() {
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
			return object instanceof Map.Entry<?, ?> entry
				&& entry.getKey() instanceof Integer other && key == other.intValue()
				&& Objects.equals(getValue(), entry.getValue());
		}

		@Override
		public int hashCode() {
			return Integer.hashCode(key) ^ Objects.hashCode(getValue());
		}

		@Override
		public String toString() {
			return key + "=" + getValue();
		}
	}

	public final class EntrySet extends AbstractObjectSet<Entry<V>> {
		@Override
		public int hashCode() {
			return CheckedSingleWriterInt2ObjectMap.this.hashCode();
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

		public ObjectIterator<Entry<V>> readOnlyIterator() {
			return new EntryIterator(null);
		}

		private EntryIterator entryIterator() {
			return new EntryIterator(isWriterThread.getAsBoolean() ? isWriterThread : null);
		}

		@Override
		public int size() {
			return CheckedSingleWriterInt2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterInt2ObjectMap.this.clear();
		}

		@Override
		public boolean removeIf(Predicate<? super Entry<V>> filter) {
			beforeWrite.run();
			Objects.requireNonNull(filter);
			var it = entryIterator();
			boolean changed = false;
			while (it.hasNext()) {
				if (filter.test(it.next())) {
					it.removeLast();
					changed = true;
				}
			}
			return changed;
		}

		@Override
		public boolean removeAll(Collection<?> elements) {
			return removeIf(Objects.requireNonNull(elements)::contains);
		}

		@Override
		public boolean retainAll(Collection<?> elements) {
			Objects.requireNonNull(elements);
			return removeIf(element -> !elements.contains(element));
		}

		@Override
		public boolean contains(Object object) {
			if (!(object instanceof Map.Entry<?, ?> entry) || !(entry.getKey() instanceof Integer key)) {
				return false;
			}
			Node<V> node = find(key);
			return node != null && Objects.equals(node.getValue(), entry.getValue());
		}

		@Override
		public boolean remove(Object object) {
			beforeWrite.run();
			return object instanceof Map.Entry<?, ?> entry && entry.getKey() instanceof Integer key
				&& removeIfEqual(key.intValue(), entry.getValue());
		}
	}

	public final class KeySet extends AbstractIntSet {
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
			return IntSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.CONCURRENT);
		}

		@Override
		public IntIterator iterator() {
			return new KeyIterator();
		}

		public IntIterator readOnlyIterator() {
			return new KeyIterator(null);
		}

		@Override
		public boolean removeIf(java.util.function.IntPredicate filter) {
			beforeWrite.run();
			Objects.requireNonNull(filter);
			var it = new KeyIterator();
			boolean changed = false;
			while (it.hasNext()) {
				if (filter.test(it.nextInt())) {
					it.removeLast();
					changed = true;
				}
			}
			return changed;
		}

		@Override
		public boolean removeAll(IntCollection elements) {
			beforeWrite.run();
			boolean changed = false;
			for (IntIterator it = elements.iterator(); it.hasNext();) {
				changed |= removeNode(it.nextInt(), null) != null;
			}
			return changed;
		}

		@Override
		public boolean removeAll(Collection<?> elements) {
			if (elements instanceof IntCollection ints) {
				return removeAll(ints);
			}
			Objects.requireNonNull(elements);
			return removeIf((int key) -> elements.contains(key));
		}

		@Override
		public boolean retainAll(IntCollection elements) {
			Objects.requireNonNull(elements);
			return removeIf((int key) -> !elements.contains(key));
		}

		@Override
		public boolean retainAll(Collection<?> elements) {
			if (elements instanceof IntCollection ints) {
				return retainAll(ints);
			}
			Objects.requireNonNull(elements);
			return removeIf((int key) -> !elements.contains(key));
		}

		@Override
		public boolean contains(int key) {
			return containsKey(key);
		}

		@Override
		public boolean remove(int key) {
			beforeWrite.run();
			return removeNode(key, null) != null;
		}

		@Override
		public int size() {
			return CheckedSingleWriterInt2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterInt2ObjectMap.this.clear();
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

	public final class ValueCollection extends AbstractObjectCollection<V> {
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
			return new ValueIterator();
		}

		public Iterator<V> readOnlyIterator() {
			return new ValueIterator(null);
		}

		@Override
		public boolean remove(Object value) {
			beforeWrite.run();
			ValueIterator it = new ValueIterator();
			while (it.hasNext()) {
				if (Objects.equals(value, it.next())) {
					it.removeLast();
					return true;
				}
			}
			return false;
		}

		@Override
		public boolean removeIf(Predicate<? super V> filter) {
			beforeWrite.run();
			Objects.requireNonNull(filter);
			var it = new ValueIterator();
			boolean changed = false;
			while (it.hasNext()) {
				if (filter.test(it.next())) {
					it.removeLast();
					changed = true;
				}
			}
			return changed;
		}

		@Override
		public boolean removeAll(Collection<?> elements) {
			return removeIf(Objects.requireNonNull(elements)::contains);
		}

		@Override
		public boolean retainAll(Collection<?> elements) {
			Objects.requireNonNull(elements);
			return removeIf(element -> !elements.contains(element));
		}

		@Override
		public boolean contains(Object value) {
			return containsValue(value);
		}

		@Override
		public int size() {
			return CheckedSingleWriterInt2ObjectMap.this.size();
		}

		@Override
		public void clear() {
			CheckedSingleWriterInt2ObjectMap.this.clear();
		}
	}
}
