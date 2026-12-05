package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Provides an internal cache for {@code ClassInstanceMultiMap.find}. Read threads call {@code get} or {@code computeIfAbsent}
 * May return dynamic filtered views that have not yet been published. {@code containsKey}, {@code size}, and {@code entrySet} reflect only the published cache.
 * The owning thread publishes type mappings in the order they were inserted. Iterators return immutable entries;
 * if an entry has been replaced or deleted since it was read, the iterator skips it when it is removed.
 */
public final class SingleWriterClassCache extends AbstractMap<Class<?>, List<?>> {
	private static final TypeEntry[] EMPTY = new TypeEntry[0];
	private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(TypeEntry[].class);
	private static final int MAX_LINEAR = 4;
	// Concurrent reinsertion invalidates both SIZED and DISTINCT.
	private static final int SPLITERATOR_CHARACTERISTICS = Spliterator.CONCURRENT | Spliterator.ORDERED;
	private static final VarHandle TYPES, COUNT;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			TYPES = lookup.findVarHandle(SingleWriterClassCache.class, "types", TypeEntry[].class);
			COUNT = lookup.findVarHandle(SingleWriterClassCache.class, "count", int.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@SuppressWarnings("FieldMayBeFinal")
	private TypeEntry[] types = EMPTY;
	private int count;
	private TypeEntry[] slots;
	private final AsyncReadArrayList<?> allInstances;
	volatile EntityIndexRequests.PendingIndex[] pendingIndexes = EntityIndexRequests.NO_PENDING;
	private int generation;
	private final Set<Entry<Class<?>, List<?>>> entries = new EntrySet();
	private Set<Class<?>> keys;
	private Collection<List<?>> values;

	private TypeEntry[] publishedTypes() {
		return (TypeEntry[]) TYPES.getAcquire(this);
	}

	private static TypeEntry readSlot(TypeEntry[] array, int index, boolean onOwner) {
		return onOwner ? array[index] : (TypeEntry) SLOT.getAcquire(array, index);
	}

	private static TypeEntry findEntry(TypeEntry[] array, Object key) {
		for (int i = 0; i < array.length; ++i) {
			TypeEntry entry = (TypeEntry) SLOT.getAcquire(array, i);
			if (entry == null || entry.getKey() == key) {
				return entry;
			}
		}
		return null;
	}

	private List<?> publishedValue(Object key) {
		TypeEntry entry = findEntry(publishedTypes(), key);
		return entry == null ? null : entry.getValue();
	}

	private static int firstSlot(Object key, int mask) {
		return HashCommon.mix(System.identityHashCode(key)) & mask;
	}

	private static int findSlot(TypeEntry[] table, Object key) {
		int mask = table.length - 1;
		int index = firstSlot(key, mask);
		TypeEntry entry;
		while ((entry = table[index]) != null) {
			if (entry.getKey() == key) {
				return index;
			}
			index = (index + 1) & mask;
		}
		return ~index;
	}

	private int ownerIndex(Object key) {
		TypeEntry[] array = types;
		for (int i = 0, size = count; i < size; ++i) {
			if (array[i].getKey() == key) {
				return i;
			}
		}
		return -1;
	}

	private static TypeEntry getHashed(TypeEntry[] table, Object key) {
		int mask = table.length - 1;
		int index = firstSlot(key, mask);
		TypeEntry entry;
		while ((entry = table[index]) != null && entry.getKey() != key) {
			index = (index + 1) & mask;
		}
		return entry;
	}

	TypeEntry getOwnedEntry(Object key) {
		TypeEntry[] table = slots;
		if (table != null) {
			return getHashed(table, key);
		}
		TypeEntry[] array = types;
		for (int i = 0, size = count; i < size; ++i) {
			TypeEntry entry = array[i];
			if (entry.getKey() == key) {
				return entry;
			}
		}
		return null;
	}

	private List<?> getOwned(Object key) {
		TypeEntry entry = getOwnedEntry(key);
		return entry == null ? null : entry.getValue();
	}

	private void reindex(int capacity) {
		TypeEntry[] table = new TypeEntry[capacity];
		int mask = capacity - 1;
		TypeEntry[] array = types;
		for (int i = 0, size = count; i < size; ++i) {
			TypeEntry entry = array[i];
			int index = firstSlot(entry.getKey(), mask);
			while (table[index] != null) {
				index = (index + 1) & mask;
			}
			table[index] = entry;
		}
		slots = table;
	}

	private void append(TypeEntry entry, int insertionSlot) {
		TypeEntry[] array = types;
		int size = count;
		if (array.length == size) {
			array = Arrays.copyOf(array, size == 0 ? 1 : Math.max(4, 2 * size));
			array[size] = entry;
			TYPES.setRelease(this, array);
		} else {
			SLOT.setRelease(array, size, entry);
		}
		++size;
		COUNT.setRelease(this, size);
		if (slots != null && size <= slots.length - (slots.length >>> 2)) {
			slots[insertionSlot] = entry;
		} else if (size > MAX_LINEAR) {
			reindex(slots == null ? MAX_LINEAR * 2 : slots.length * 2);
		}
	}

	public SingleWriterClassCache(Map<Class<?>, List<?>> source, Class<?> baseClass, AsyncReadArrayList<?> allInstances) {
		this.allInstances = allInstances;
		if (source.isEmpty() || (source.size() == 1 && source.containsKey(baseClass))) {
			putAt(baseClass, allInstances, -1, false);
			return;
		}
		boolean hasBaseClass = false;
		for (Entry<Class<?>, List<?>> entry : source.entrySet()) {
			Class<?> type = entry.getKey();
			if (type == baseClass) {
				hasBaseClass = true;
				putOwned(type, allInstances);
			} else {
				putOwned(type, entry.getValue());
			}
		}
		if (!hasBaseClass) {
			putOwned(baseClass, allInstances);
		}
	}

	public int generation() {
		return generation;
	}

	private void checkOwner() {
		if (!allInstances.isOwnerThread()) {
			throw new IllegalStateException("Only the owning thread may modify type caches");
		}
	}

	@Override
	public List<?> get(Object key) {
		if (allInstances.isOwnerThread()) {
			return getOwned(key);
		}
		return key instanceof Class<?> type ? readerGet(type) : publishedValue(key);
	}

	@Override
	public List<?> getOrDefault(Object key, List<?> defaultValue) {
		List<?> value = get(key);
		return value == null ? defaultValue : value;
	}

	@Override
	public List<?> put(Class<?> type, List<?> list) {
		if (!allInstances.isOwnerThread()) {
			// The original `find` implementation may call `put` to write temporary results.
			// Temporary results from read threads cannot be published.
			return publishedValue(type);
		}
		return putOwned(type, list);
	}

	// The write location for a subdirectory is the array index based on the insertion order.
	// After a hash index is created, it becomes a hash slot.
	private int writeSlot(Object key) {
		TypeEntry[] table = slots;
		return table == null ? ownerIndex(key) : findSlot(table, key);
	}

	private List<?> valueAt(int slot) {
		return (slots == null ? types : slots)[slot].getValue();
	}

	private List<?> putAfterLookup(Class<?> type, List<?> list, int slot, int version, boolean returnNewValue) {
		List<?> safe = allInstances.listForCache(list);
		return putAt(type, safe, version == generation ? slot : writeSlot(type), returnNewValue);
	}

	private List<?> putOwned(Class<?> type, List<?> list) {
		return putAt(type, allInstances.listForCache(list), writeSlot(type), false);
	}

	private List<?> putAt(Class<?> type, List<?> safe, int slot, boolean returnNewValue) {
		TypeEntry entry = new TypeEntry(type, safe);
		if (slot < 0) {
			append(entry, ~slot);
			++generation;
			return returnNewValue ? safe : null;
		}
		int index = slots == null ? slot : ownerIndex(type);
		List<?> result = returnNewValue ? safe : types[index].getValue();
		replaceAt(index, slot, entry);
		return result;
	}

	private void replaceAt(int index, int slot, TypeEntry entry) {
		SLOT.setRelease(types, index, entry);
		if (slots != null) {
			slots[slot] = entry;
		}
		++generation;
	}

	@Override
	public List<?> putIfAbsent(Class<?> type, List<?> list) {
		checkOwner();
		int slot = writeSlot(type);
		return slot >= 0 ? valueAt(slot) : putAfterLookup(type, list, slot, generation, false);
	}

	@Override
	public List<?> remove(Object key) {
		checkOwner();
		return removeAtSlot(key, writeSlot(key));
	}

	private List<?> removeAtSlot(Object key, int slot) {
		if (slot < 0) {
			return null;
		}
		return removeAt(slots == null ? slot : ownerIndex(key), slot);
	}

	private List<?> removeAt(int index, int hashSlot) {
		TypeEntry[] table = slots;
		TypeEntry[] array = types;
		TypeEntry previous = array[index];
		int size = count - 1;
		if (size == 0) {
			TYPES.setRelease(this, EMPTY);
		} else {
			int capacity = array.length;
			if (size == 1) {
				capacity = 1;
			} else if (size <= capacity / 4) {
				capacity = Math.max(4, capacity / 2);
			}
			if (index == size && capacity == array.length) {
				SLOT.setRelease(array, size, null);
			} else {
				TypeEntry[] replacement = new TypeEntry[capacity];
				System.arraycopy(array, 0, replacement, 0, index);
				System.arraycopy(array, index + 1, replacement, index, size - index);
				TYPES.setRelease(this, replacement);
			}
		}
		COUNT.setRelease(this, size);
		if (table != null) {
			if (size <= MAX_LINEAR / 2) {
				slots = null;
			} else if (size <= table.length / 8) {
				reindex(table.length / 2);
			} else {
				removeSlot(table, hashSlot);
			}
		}
		++generation;
		return previous.getValue();
	}

	private static void removeSlot(TypeEntry[] table, int gap) {
		int mask = table.length - 1;
		TypeEntry entry;
		for (int i = (gap + 1) & mask; (entry = table[i]) != null; i = (i + 1) & mask) {
			int home = firstSlot(entry.getKey(), mask);
			// Move the entry only if its search path passes through an empty slot.
			if (((gap - home) & mask) < ((i - home) & mask)) {
				table[gap] = entry;
				gap = i;
			}
		}
		table[gap] = null;
	}

	@Override
	public boolean remove(Object key, Object value) {
		checkOwner();
		int slot = writeSlot(key);
		int version = generation;
		if (slot < 0 || !Objects.equals(valueAt(slot), value)) {
			return false;
		}
		removeAtSlot(key, version == generation ? slot : writeSlot(key));
		return true;
	}

	@Override
	public void clear() {
		checkOwner();
		TYPES.setRelease(this, EMPTY);
		COUNT.setRelease(this, 0);
		slots = null;
		++generation;
	}

	@Override
	public List<?> replace(Class<?> type, List<?> list) {
		checkOwner();
		int slot = writeSlot(type);
		return slot < 0 ? null : putAfterLookup(type, list, slot, generation, false);
	}

	@Override
	public boolean replace(Class<?> type, List<?> previous, List<?> list) {
		checkOwner();
		int slot = writeSlot(type);
		int version = generation;
		if (slot < 0 || !Objects.equals(valueAt(slot), previous)) {
			return false;
		}
		putAfterLookup(type, list, slot, version, true);
		return true;
	}

	@Override
	public void replaceAll(BiFunction<? super Class<?>, ? super List<?>, ? extends List<?>> function) {
		checkOwner();
		Objects.requireNonNull(function);
		for (int i = 0; i < count; ++i) {
			TypeEntry entry = types[i];
			Class<?> type = entry.getKey();
			List<?> safe = allInstances.listForCache(function.apply(type, entry.getValue()));
			if (i < count && types[i] == entry) {
				int slot = slots == null ? i : findSlot(slots, type);
				replaceAt(i, slot, new TypeEntry(type, safe));
			} else {
				putAt(type, safe, writeSlot(type), true);
			}
		}
	}

	@Override
	public List<?> computeIfAbsent(Class<?> type, Function<? super Class<?>, ? extends List<?>> factory) {
		if (!allInstances.isOwnerThread()) {
			return readerGet(type);
		}
		TypeEntry entry = getOwnedEntry(type);
		if (entry != null) {
			return entry.getValue();
		}
		List<?> created = factory.apply(type);
		if (created == null) {
			return null;
		}
		List<?> safe = allInstances.listForCache(created);
		return putAt(type, safe, writeSlot(type), true);
	}

	private List<?> readerGet(Class<?> type) {
		List<?> cached = publishedValue(type);
		return cached == null ? allInstances.filteredView(type) : cached;
	}

	@Override
	public List<?> computeIfPresent(Class<?> type, BiFunction<? super Class<?>, ? super List<?>, ? extends List<?>> function) {
		checkOwner();
		Objects.requireNonNull(function);
		int slot = writeSlot(type);
		if (slot < 0) {
			return null;
		}
		int version = generation;
		return storeRemapped(type, slot, version, function.apply(type, valueAt(slot)));
	}

	@Override
	public List<?> compute(Class<?> type, BiFunction<? super Class<?>, ? super List<?>, ? extends List<?>> function) {
		checkOwner();
		Objects.requireNonNull(function);
		int slot = writeSlot(type);
		int version = generation;
		List<?> current = slot < 0 ? null : valueAt(slot);
		return storeRemapped(type, slot, version, function.apply(type, current));
	}

	@Override
	public List<?> merge(Class<?> type, List<?> list, BiFunction<? super List<?>, ? super List<?>, ? extends List<?>> function) {
		checkOwner();
		Objects.requireNonNull(function);
		Objects.requireNonNull(list);
		int slot = writeSlot(type);
		int version = generation;
		return storeRemapped(type, slot, version, slot < 0 ? list : function.apply(valueAt(slot), list));
	}

	private List<?> storeRemapped(Class<?> type, int slot, int version, List<?> result) {
		if (result == null) {
			removeAtSlot(type, version == generation ? slot : writeSlot(type));
			return null;
		}
		return putAfterLookup(type, result, slot, version, true);
	}

	public <T> Collection<T> readView(Class<T> type) {
		Collection<T> cached = cachedReadView(type);
		return cached != null ? cached : allInstances.filteredView(type);
	}

	@Nullable
	@SuppressWarnings("unchecked")
	public <T> Collection<T> cachedReadView(Class<T> type) {
		List<?> cached;
		if (allInstances.isOwnerThread()) {
			// When find updates the cache, it usually appends this type at the end.
			TypeEntry entry = count == 0 ? null : types[count - 1];
			if (entry != null && entry.getKey() != type) {
				entry = getOwnedEntry(type);
			}
			cached = entry == null ? null : entry.getValue();
		} else {
			cached = publishedValue(type);
		}
		return cached == null ? null : SingleWriterReadOnlyCollection.wrap((List<T>) cached);
	}

	@Override
	public boolean containsKey(Object key) {
		return allInstances.isOwnerThread() ? getOwnedEntry(key) != null : findEntry(publishedTypes(), key) != null;
	}

	@Override
	public int size() {
		return allInstances.isOwnerThread() ? count : (int) COUNT.getAcquire(this);
	}

	@Override
	public Set<Entry<Class<?>, List<?>>> entrySet() {
		return entries;
	}

	@Override
	public Set<Class<?>> keySet() {
		Set<Class<?>> view = keys;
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
	public Collection<List<?>> values() {
		Collection<List<?>> view = values;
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
	public void putAll(Map<? extends Class<?>, ? extends List<?>> source) {
		checkOwner();
		for (Entry<? extends Class<?>, ? extends List<?>> entry : source.entrySet()) {
			put(entry.getKey(), entry.getValue());
		}
	}

	AsyncReadArrayList<?> getAllInstances() {
		return allInstances;
	}

	// Create entries only when the type mapping changes so the owner can reuse them during iteration.
	private static final class TypeEntry extends SimpleImmutableEntry<Class<?>, List<?>> {
		TypeEntry(Class<?> key, List<?> value) {
			super(key, value);
		}
	}

	private abstract class TypeIterator<T> implements Iterator<T> {
		private final boolean owner = allInstances.isOwnerThread();
		private final TypeEntry[] array = owner ? types : publishedTypes();
		private final int fence = owner ? count : array.length;
		private int cursor;
		private TypeEntry next;
		private TypeEntry last;
		private int nextIndex = -1;
		private int lastIndex;

		@Override
		public boolean hasNext() {
			if (next != null || cursor >= fence) {
				return next != null;
			}
			// Recheck the current thread because the iterator may have been passed to another thread.
			boolean onOwner = allInstances.isOwnerThread();
			while (cursor < fence) {
				int index = cursor++;
				TypeEntry entry = readSlot(array, index, onOwner);
				if (entry == null) {
					cursor = fence;
					break;
				}
				if (owner) {
					TypeEntry[] current = onOwner ? types : publishedTypes();
					if (array != current) {
						index = currentIndex(current, entry, index, onOwner);
						if (index < 0) {
							continue;
						}
					}
				}
				nextIndex = index;
				next = entry;
				return true;
			}
			return false;
		}

		private int currentIndex(TypeEntry[] current, TypeEntry entry, int index, boolean onOwner) {
			if (index < current.length && readSlot(current, index, onOwner) == entry) {
				return index;
			}
			int following = nextIndex + 1;
			if (following < index && following < current.length && readSlot(current, following, onOwner) == entry) {
				return following;
			}
			for (int i = 0, end = Math.min(index, current.length); i < end; ++i) {
				if (readSlot(current, i, onOwner) == entry) {
					return i;
				}
			}
			return -1;
		}

		final TypeEntry nextEntry() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			lastIndex = nextIndex;
			last = next;
			next = null;
			return last;
		}

		@Override
		public void remove() {
			checkOwner();
			if (last == null) {
				throw new IllegalStateException();
			}
			int index = lastIndex;
			Class<?> key = last.getKey();
			if (index < 0 || index >= count || types[index] != last) {
				index = ownerIndex(key);
				if (index < 0 || types[index] != last) {
					last = null;
					return;
				}
			}
			removeAt(index, slots == null ? index : findSlot(slots, key));
			if (index <= nextIndex) {
				--nextIndex;
			}
			last = null;
		}
	}

	private final class KeySet extends AbstractSet<Class<?>> {
		@Override
		public Iterator<Class<?>> iterator() {
			return new TypeIterator<>() {
				@Override
				public Class<?> next() {
					return nextEntry().getKey();
				}
			};
		}

		@Override
		public Spliterator<Class<?>> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), SPLITERATOR_CHARACTERISTICS);
		}

		@Override
		public boolean contains(Object key) {
			return containsKey(key);
		}

		@Override
		public int size() {
			return SingleWriterClassCache.this.size();
		}

		@Override
		public void clear() {
			SingleWriterClassCache.this.clear();
		}
	}

	private final class Values extends AbstractCollection<List<?>> {
		@Override
		public Iterator<List<?>> iterator() {
			return new TypeIterator<>() {
				@Override
				public List<?> next() {
					return nextEntry().getValue();
				}
			};
		}

		@Override
		public Spliterator<List<?>> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), SPLITERATOR_CHARACTERISTICS);
		}

		@Override
		public int size() {
			return SingleWriterClassCache.this.size();
		}

		@Override
		public void clear() {
			SingleWriterClassCache.this.clear();
		}
	}

	private final class EntrySet extends AbstractSet<Entry<Class<?>, List<?>>> {
		@Override
		public Iterator<Entry<Class<?>, List<?>>> iterator() {
			return new TypeIterator<>() {
				@Override
				public Entry<Class<?>, List<?>> next() {
					return nextEntry();
				}
			};
		}

		@Override
		public Spliterator<Entry<Class<?>, List<?>>> spliterator() {
			return Spliterators.spliteratorUnknownSize(iterator(), SPLITERATOR_CHARACTERISTICS);
		}

		@Override
		public int size() {
			return SingleWriterClassCache.this.size();
		}

		@Override
		public void clear() {
			SingleWriterClassCache.this.clear();
		}

		@Override
		public boolean remove(Object object) {
			return object instanceof Map.Entry<?, ?> entry && SingleWriterClassCache.this.remove(entry.getKey(), entry.getValue());
		}
	}
}
