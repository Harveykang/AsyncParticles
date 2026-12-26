package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.objects.*;
import org.jetbrains.annotations.NotNull;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

///
/// A list that does not allow null elements, writable only by the owning thread,
/// the iteration range of the read iterator is bounded, and weak consistency is provided.
/// The owning thread reads the array in the usual way, other threads read individual elements with `acquire` semantics,
/// and verifies the batch-replicated version before using the element, without acquiring any read locks throughout the process.
/// Read iterators may optionally skip adjacent duplicate references, index-based reads check boundaries based on the captured range.
/// Explicitly provided determinations are executed during each check, only one write thread can be identified throughout the list’s lifetime.
/// Iterators must be traversed by the thread that created them.
/// `clone` inherits the original list’s thread determination.
///
public final class AsyncReadArrayList<E> extends ObjectArrayList<E> {
	private static final VarHandle ELEMENT = MethodHandles.arrayElementVarHandle(Object[].class);
	private static final VarHandle ARRAY, SIZE, COPY_VERSION;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			ARRAY = lookup.findVarHandle(AsyncReadArrayList.class, "readArray", Object[].class);
			SIZE = lookup.findVarHandle(AsyncReadArrayList.class, "readSize", int.class);
			COPY_VERSION = lookup.findVarHandle(AsyncReadArrayList.class, "copyVersion", long.class);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private static final int COPY_THRESHOLD = 32;
	private static final int MAX_GROW_CAPACITY = 1 << 30;
	private SingleWriterReadOnlyCollection<E> readOnlyView;
	private final BooleanSupplier ownerCheck;
	private final boolean skipAdjacentDuplicates;
	@SuppressWarnings("FieldMayBeFinal")
	private volatile Object[] readArray;
	private volatile int readSize;
	private volatile long copyVersion;

	public AsyncReadArrayList() {
		this(10);
	}

	public AsyncReadArrayList(int capacity) {
		this(capacity, false);
	}

	public AsyncReadArrayList(int capacity, boolean skipAdjacentDuplicates) {
		this(capacity, skipAdjacentDuplicates, ThreadUtil.currentThreadPredicate());
	}

	public AsyncReadArrayList(int capacity, boolean skipAdjacentDuplicates, BooleanSupplier ownerCheck) {
		super(capacity);
		this.ownerCheck = Objects.requireNonNull(ownerCheck);
		this.skipAdjacentDuplicates = skipAdjacentDuplicates;
		readArray = a;
	}

	public AsyncReadArrayList(Collection<? extends E> source) {
		this(source, false);
	}

	public AsyncReadArrayList(Collection<? extends E> source, boolean skipAdjacentDuplicates) {
		this(source, skipAdjacentDuplicates, ThreadUtil.currentThreadPredicate());
	}

	@SuppressWarnings("unchecked")
	public AsyncReadArrayList(Collection<? extends E> source, boolean skipAdjacentDuplicates, BooleanSupplier ownerCheck) {
		this((E[]) source.toArray(), skipAdjacentDuplicates, ownerCheck);
	}

	private AsyncReadArrayList(E[] values, boolean skipAdjacentDuplicates, BooleanSupplier ownerCheck) {
		super(0);
		this.ownerCheck = Objects.requireNonNull(ownerCheck);
		this.skipAdjacentDuplicates = skipAdjacentDuplicates;
		a = values;
		for (E value : a) {
			Objects.requireNonNull(value);
		}
		size = a.length;
		readArray = a;
		readSize = size;
	}

	@SuppressWarnings("unchecked")
	private E readAsync(Object[] array, int index) {
		if (array.length < COPY_THRESHOLD) {
			return (E) ELEMENT.getAcquire(array, index);
		}
		for (; ; ) {
			long version = copyVersion;
			if ((version & 1) == 0) {
				E value = (E) ELEMENT.getAcquire(array, index);
				if (copyVersion == version) {
					return value;
				}
			}
			Thread.onSpinWait();
		}
	}

	private long beginCopy() {
		long version = (long) COPY_VERSION.get(this);
		copyVersion = version + 1;
		VarHandle.storeStoreFence();
		return version;
	}

	private void copy(Object[] source, int offset, int index, int length) {
		if (length == 0) {
			return;
		}
		if (length < COPY_THRESHOLD) {
			if (source == a && index > offset) {
				for (int i = length - 1; i >= 0; --i) {
					ELEMENT.setRelease(a, index + i, source[offset + i]);
				}
			} else {
				for (int i = 0; i < length; ++i) {
					ELEMENT.setRelease(a, index + i, source[offset + i]);
				}
			}
			return;
		}
		long version = beginCopy();
		try {
			System.arraycopy(source, offset, a, index, length);
		} finally {
			copyVersion = version + 2;
		}
	}

	public Collection<E> readOnlyView() {
		SingleWriterReadOnlyCollection<E> view = readOnlyView;
		if (view == null) {
			readOnlyView = view = new SingleWriterReadOnlyCollection<>(this);
		}
		return view;
	}

	public boolean isOwnerThread() {
		return ownerCheck.getAsBoolean();
	}

	AsyncReadArrayList<?> listForCache(List<?> values) {
		if (values instanceof AsyncReadArrayList<?> list && list.skipAdjacentDuplicates == skipAdjacentDuplicates
			&& (list.ownerCheck == ownerCheck || (isOwnerThread() && list.isOwnerThread()))) {
			return list;
		}
		return new AsyncReadArrayList<>(values, skipAdjacentDuplicates, ownerCheck);
	}

	private void checkOwner() {
		if (!isOwnerThread()) {
			throw new IllegalStateException("This operation is restricted to the owning thread");
		}
	}

	private void publishSize() {
		SIZE.setRelease(this, size);
	}

	private void write(int index, E value) {
		ELEMENT.setRelease(a, index, value);
	}

	@Override
	public int size() {
		return isOwnerThread() ? size : readSize;
	}

	@Override
	public boolean isEmpty() {
		return size() == 0;
	}

	@Override
	public E get(int index) {
		if (isOwnerThread()) {
			Objects.checkIndex(index, size);
			return a[index];
		}
		return getAsync(index);
	}

	private E getAsync(int index) {
		Object[] array = readArray;
		Objects.checkIndex(index, Math.min(readSize, array.length));
		E value = readAsync(array, index);
		if (value == null) {
			throw new IndexOutOfBoundsException(index);
		}
		return value;
	}

	@Override
	public void ensureCapacity(int capacity) {
		checkOwner();
		if (capacity > a.length) {
			a = Arrays.copyOf(a, capacity);
			ARRAY.setRelease(this, a);
		}
	}

	public void grow(int capacity) {
		checkOwner();
		if (capacity > a.length) {
			growArray(capacity - size);
		}
	}

	private void growArray(int count) {
		int required = Math.addExact(size, count);
		if (required > a.length) {
			if (required > MAX_GROW_CAPACITY) {
				throw new OutOfMemoryError("List capacity exceeded");
			}
			ensureCapacity((int) Math.min(MAX_GROW_CAPACITY, Math.max(required, (long) a.length + a.length / 2)));
		}
	}

	@Override
	public boolean add(E value) {
		checkOwner();
		Objects.requireNonNull(value);
		growArray(1);
		write(size++, value);
		publishSize();
		return true;
	}

	@Override
	public void add(int index, E value) {
		checkOwner();
		Objects.checkIndex(index, size + 1);
		Objects.requireNonNull(value);
		growArray(1);
		copy(a, index, index + 1, size - index);
		write(index, value);
		++size;
		publishSize();
	}

	@Override
	public E set(int index, E value) {
		checkOwner();
		Objects.checkIndex(index, size);
		Objects.requireNonNull(value);
		E previous = a[index];
		write(index, value);
		return previous;
	}

	@Override
	public E remove(int index) {
		checkOwner();
		Objects.checkIndex(index, size);
		E previous = a[index];
		removeAt(index);
		return previous;
	}

	@Override
	public boolean remove(Object value) {
		checkOwner();
		int index = super.indexOf(value);
		if (index < 0) {
			return false;
		}
		removeAt(index);
		return true;
	}

	private void removeAt(int index) {
		int last = --size;
		if (last - index < COPY_THRESHOLD) {
			for (int i = index; i < last; ++i) {
				write(i, a[i + 1]);
			}
		} else {
			long version = beginCopy();
			try {
				System.arraycopy(a, index + 1, a, index, last - index);
			} finally {
				copyVersion = version + 2;
			}
		}
		write(last, null);
		publishSize();
	}

	@Override
	public void removeElements(int from, int to) {
		checkOwner();
		Objects.checkFromToIndex(from, to, size);
		if (from == to) {
			return;
		}
		int newSize = size - (to - from);
		copy(a, to, from, newSize - from);
		truncate(newSize);
	}

	private void truncate(int newSize) {
		Arrays.fill(a, newSize, size, null);
		size = newSize;
		publishSize();
	}

	@Override
	public void clear() {
		checkOwner();
		truncate(0);
	}

	/**
	 * Throws if the requested size exceeds the current size.
	 */
	@Override
	public void size(int newSize) {
		checkOwner();
		if (newSize < 0 || newSize > size) {
			throw new IllegalArgumentException("A non-null list can only shrink through size(int)");
		}
		if (newSize < size) {
			truncate(newSize);
		}
	}

	@Override
	public boolean addAll(Collection<? extends E> source) {
		return addAll(size, source);
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean addAll(int index, Collection<? extends E> source) {
		checkOwner();
		Objects.checkIndex(index, size + 1);
		E[] values;
		int length;
		if (source instanceof ObjectArrayList<? extends E> list
			&& (list.getClass() == ObjectArrayList.class
			|| list instanceof AsyncReadArrayList<?> async && async.isOwnerThread())) {
			values = list.elements();
			length = list.size();
		} else {
			values = (E[]) source.toArray();
			length = values.length;
		}
		addElements(index, values, 0, length);
		return length != 0;
	}

	@Override
	public void addElements(int index, E[] source, int offset, int length) {
		checkOwner();
		Objects.checkIndex(index, size + 1);
		Objects.checkFromIndexSize(offset, length, source.length);
		for (int i = offset; i < offset + length; ++i) {
			Objects.requireNonNull(source[i]);
		}
		if (length == 0) {
			return;
		}
		growArray(length);
		if (source == a && offset > index) {
			source = Arrays.copyOfRange(source, offset, offset + length);
			offset = 0;
		}
		copy(a, index, index + length, size - index);
		copy(source, offset, index, length);
		size += length;
		publishSize();
	}

	@Override
	public void setElements(int index, E[] source, int offset, int length) {
		checkOwner();
		Objects.checkFromIndexSize(index, length, size);
		Objects.checkFromIndexSize(offset, length, source.length);
		for (int i = offset; i < offset + length; ++i) {
			Objects.requireNonNull(source[i]);
		}
		copy(source, offset, index, length);
	}

	@Override
	public boolean removeIf(@NotNull Predicate<? super E> filter) {
		checkOwner();
		Objects.requireNonNull(filter);
		E[] array = a;
		int length = size;
		int first = -1;
		BitSet removed = null;
		for (int i = 0; i < length; ++i) {
			boolean remove = filter.test(array[i]);
			checkUnmodified(array, length);
			if (remove) {
				if (removed == null) {
					first = i;
					removed = new BitSet(length - first);
				}
				removed.set(i - first);
			}
		}
		if (removed == null) {
			return false;
		}
		int newSize = first;
		for (int i = first + 1; i < length; ++i) {
			if (!removed.get(i - first)) {
				write(newSize++, array[i]);
			}
		}
		truncate(newSize);
		return true;
	}

	@Override
	public boolean removeAll(Collection<?> source) {
		return removeIf(source::contains);
	}

	@Override
	public boolean retainAll(Collection<?> source) {
		Objects.requireNonNull(source);
		return removeIf(value -> !source.contains(value));
	}

	@Override
	public void replaceAll(UnaryOperator<E> operator) {
		checkOwner();
		Objects.requireNonNull(operator);
		E[] array = a;
		int length = size;
		for (int i = 0; i < length; ++i) {
			E value = Objects.requireNonNull(operator.apply(array[i]));
			checkUnmodified(array, length);
			write(i, value);
		}
	}

	@Override
	public void sort(Comparator<? super E> comparator) {
		checkOwner();
		E[] array = a;
		int length = size;
		E[] sorted = array.clone();
		Arrays.sort(sorted, 0, length, comparator);
		checkUnmodified(array, length);
		a = sorted;
		ARRAY.setRelease(this, sorted);
	}

	private void checkUnmodified(Object[] array, int length) {
		if (a != array || size != length) {
			throw new ConcurrentModificationException();
		}
	}

	@Override
	public void unstableSort(Comparator<? super E> comparator) {
		checkOwner();
		E[] array = a;
		int length = size;
		if (length < 2) {
			return;
		}
		E[] sorted = array.clone();
		if (comparator == null) {
			ObjectArrays.unstableSort(sorted, 0, length);
		} else {
			ObjectArrays.unstableSort(sorted, 0, length, comparator);
		}
		checkUnmodified(array, length);
		a = sorted;
		ARRAY.setRelease(this, sorted);
	}

	@Override
	public void trim(int capacity) {
		checkOwner();
		int length = Math.max(size, capacity);
		if (length < a.length) {
			a = Arrays.copyOf(a, length);
			ARRAY.setRelease(this, a);
		}
	}

	/**
	 * Returns the backing array to the owner thread and a separate copy to other threads.
	 */
	@Override
	public E[] elements() {
		return isOwnerThread() ? a : elementsAsync();
	}

	@SuppressWarnings("unchecked")
	private E[] elementsAsync() {
		Object[] array = readArray;
		E[] result = (E[]) new Object[array.length];
		for (int i = 0; i < array.length; ++i) {
			result[i] = readAsync(array, i);
		}
		return result;
	}

	@Override
	public int indexOf(Object value) {
		if (isOwnerThread()) {
			return super.indexOf(value);
		}
		Object[] array = readArray;
		int bound = Math.min(readSize, array.length);
		for (int i = 0; i < bound; ++i) {
			Object entry = readAsync(array, i);
			if (entry != null && Objects.equals(value, entry)) {
				return i;
			}
		}
		return -1;
	}

	@Override
	public int lastIndexOf(Object value) {
		if (isOwnerThread()) {
			return super.lastIndexOf(value);
		}
		Object[] array = readArray;
		for (int i = Math.min(readSize, array.length) - 1; i >= 0; --i) {
			Object entry = readAsync(array, i);
			if (entry != null && Objects.equals(value, entry)) {
				return i;
			}
		}
		return -1;
	}

	@Override
	public ObjectListIterator<E> listIterator(int index) {
		if (isOwnerThread()) {
			Objects.checkIndex(index, size + 1);
			return new OwnerListIterator(index);
		}
		if (index < 0) {
			throw new IndexOutOfBoundsException(index);
		}
		return newBoundedListIterator(index);
	}

	private BoundedListIterator newBoundedListIterator(int index) {
		Object[] array = readArray;
		int bound = Math.min(readSize, array.length);
		return newBoundedListIterator(array, 0, bound, index, skipAdjacentDuplicates, null);
	}

	private BoundedListIterator newBoundedListIterator(Object[] array, int start, int bound, int cursor, boolean distinct, SubList view) {
		return distinct ? new DistinctListIterator(array, start, bound, cursor, view)
			: new BoundedListIterator(array, start, bound, cursor, view);
	}

	Iterator<E> readOnlyIterator() {
		return isOwnerThread() ? new OwnerReadOnlyIterator() : newWorkerIterator(null, 0, Integer.MAX_VALUE, skipAdjacentDuplicates);
	}

	@SuppressWarnings("unchecked")
	private <T> Iterator<T> filteredIterator(Class<T> type) {
		return (Iterator<T>) (isOwnerThread() ? new OwnerFilteredIterator(type) : newWorkerIterator(type, 0, Integer.MAX_VALUE, skipAdjacentDuplicates));
	}

	private class OwnerReadOnlyIterator implements Iterator<E> {
		private int cursor;

		@Override
		public boolean hasNext() {
			return cursor < size;
		}

		@Override
		public E next() {
			if (cursor >= size) {
				throw new NoSuchElementException();
			}
			return a[cursor++];
		}
	}

	private void checkLastReturned(int last) {
		if (last < 0) {
			checkOwner();
			throw new IllegalStateException();
		}
	}

	private final class OwnerListIterator implements ObjectListIterator<E> {
		private int cursor;
		private int last = -1;

		private OwnerListIterator(int cursor) {
			this.cursor = cursor;
		}

		@Override
		public boolean hasNext() {
			return cursor < size;
		}

		@Override
		public E next() {
			if (cursor >= size) {
				throw new NoSuchElementException();
			}
			return a[last = cursor++];
		}

		@Override
		public boolean hasPrevious() {
			return cursor > 0;
		}

		@Override
		public E previous() {
			if (cursor <= 0) {
				throw new NoSuchElementException();
			}
			return a[last = --cursor];
		}

		@Override
		public int nextIndex() {
			return cursor;
		}

		@Override
		public int previousIndex() {
			return nextIndex() - 1;
		}

		@Override
		public void remove() {
			checkLastReturned(last);
			AsyncReadArrayList.this.remove(last);
			if (last < cursor) {
				--cursor;
			}
			last = -1;
		}

		@Override
		public void set(E value) {
			checkLastReturned(last);
			AsyncReadArrayList.this.set(last, value);
		}

		@Override
		public void add(E value) {
			AsyncReadArrayList.this.add(cursor, value);
			++cursor;
			last = -1;
		}
	}

	private final class OwnerFilteredIterator extends OwnerReadOnlyIterator {
		private final Class<?> type;
		private E next;

		private OwnerFilteredIterator(Class<?> type) {
			this.type = type;
		}

		@Override
		public boolean hasNext() {
			while (next == null && super.hasNext()) {
				E value = super.next();
				if (type.isInstance(value)) {
					next = value;
				}
			}
			return next != null;
		}

		@Override
		public E next() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			E value = next;
			next = null;
			return value;
		}
	}

	private WorkerReadOnlyIterator newWorkerIterator(Class<?> type, int from, int length, boolean distinct) {
		return distinct ? new DistinctReadOnlyIterator(type, from, length) : new WorkerReadOnlyIterator(type, from, length);
	}

	private class WorkerReadOnlyIterator implements ObjectIterator<E> {
		private final Object[] array = readArray;
		private final int bound;
		private int cursor;
		private final Class<?> type;
		private E next;

		private WorkerReadOnlyIterator(Class<?> type, int from, int length) {
			int available = Math.min(readSize, array.length);
			cursor = Math.min(from, available);
			bound = cursor + Math.min(length, available - cursor);
			this.type = type;
		}

		boolean skip(E value) {
			return false;
		}

		@Override
		public boolean hasNext() {
			if (next != null) {
				return true;
			}
			for (int i = cursor; i < bound; ++i) {
				E value = readAsync(array, i);
				if (value == null || skip(value)) {
					continue;
				}
				cursor = i + 1;
				if (type == null || type.isInstance(value)) {
					next = value;
					return true;
				}
			}
			return false;
		}

		@Override
		public E next() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			E result = next;
			next = null;
			return result;
		}
	}

	private final class DistinctReadOnlyIterator extends WorkerReadOnlyIterator {
		private E previous;

		private DistinctReadOnlyIterator(Class<?> type, int from, int length) {
			super(type, from, length);
		}

		@Override
		boolean skip(E value) {
			if (previous == value) {
				return true;
			}
			previous = value;
			return false;
		}
	}

	private class BoundedListIterator implements ObjectListIterator<E> {
		Object[] array;
		private final int start;
		private int bound;
		private int cursor;
		private int last = -1;
		private int nextSlot = -1;
		private int previousSlot = -1;
		private E next;
		private E previous;

		private final SubList view;

		private BoundedListIterator(Object[] array, int start, int bound, int cursor, SubList view) {
			this.view = view;
			this.array = array;
			this.start = Math.min(start, array.length);
			this.bound = Math.min(bound, array.length);
			this.cursor = Math.min(cursor, this.bound);
		}

		E valueAt(int index) {
			return readAsync(array, index);
		}

		E skipValue(boolean forward) {
			return null;
		}

		void remember(E value, boolean forward) {
		}

		@Override
		public boolean hasNext() {
			if (nextSlot >= 0) {
				return true;
			}
			E skip = skipValue(true);
			for (int i = cursor; i < bound; ++i) {
				E value = valueAt(i);
				if (value != null && value != skip) {
					next = value;
					nextSlot = i;
					return true;
				}
			}
			return false;
		}

		@Override
		public E next() {
			if (!hasNext()) {
				throw new NoSuchElementException();
			}
			E result = next;
			last = nextSlot;
			cursor = nextSlot + 1;
			remember(result, true);
			forget();
			return result;
		}

		@Override
		public boolean hasPrevious() {
			if (previousSlot >= 0) {
				return true;
			}
			E skip = skipValue(false);
			for (int i = cursor - 1; i >= start; --i) {
				E value = valueAt(i);
				if (value != null && value != skip) {
					previous = value;
					previousSlot = i;
					return true;
				}
			}
			return false;
		}

		@Override
		public E previous() {
			if (!hasPrevious()) {
				throw new NoSuchElementException();
			}
			E result = previous;
			last = previousSlot;
			cursor = previousSlot;
			remember(result, false);
			forget();
			return result;
		}

		private void forget() {
			nextSlot = previousSlot = -1;
			next = previous = null;
		}

		@Override
		public int nextIndex() {
			return cursor - start;
		}

		@Override
		public int previousIndex() {
			return nextIndex() - 1;
		}

		@Override
		public void remove() {
			checkLastReturned(last);
			AsyncReadArrayList.this.remove(last);
			if (last < cursor) {
				--cursor;
			}
			--bound;
			if (view != null) {
				view.resize(-1);
			}
			last = -1;
			forget();
		}

		@Override
		public void set(E value) {
			checkLastReturned(last);
			AsyncReadArrayList.this.set(last, value);
			forget();
		}

		@Override
		public void add(E value) {
			AsyncReadArrayList.this.add(cursor, value);
			++cursor;
			array = a;
			bound = Math.min(bound + 1, array.length);
			if (view != null) {
				view.resize(1);
			}
			last = -1;
			forget();
		}
	}

	private final class OwnerSubListIterator extends BoundedListIterator {
		private OwnerSubListIterator(Object[] array, int start, int bound, int cursor, SubList view) {
			super(array, start, bound, cursor, view);
		}

		@Override
		@SuppressWarnings("unchecked")
		E valueAt(int index) {
			return (E) array[index];
		}
	}

	private final class DistinctListIterator extends BoundedListIterator {
		private E lastValue;
		private boolean lastForward;

		private DistinctListIterator(Object[] array, int start, int bound, int cursor, SubList view) {
			super(array, start, bound, cursor, view);
		}

		@Override
		E skipValue(boolean forward) {
			return forward == lastForward ? lastValue : null;
		}

		@Override
		void remember(E value, boolean forward) {
			lastValue = value;
			lastForward = forward;
		}
	}

	@Override
	public void forEach(Consumer<? super E> action) {
		Objects.requireNonNull(action);
		if (isOwnerThread()) {
			for (int i = 0, bound = size; i < bound && i < size; ++i) {
				action.accept(a[i]);
			}
		} else {
			iterator().forEachRemaining(action);
		}
	}

	@Override
	public ObjectSpliterator<E> spliterator() {
		return boundedSpliterator(null, 0, Integer.MAX_VALUE);
	}

	private ObjectSpliterator<E> boundedSpliterator(Class<?> type, int from, int length) {
		ObjectIterator<E> iterator = newWorkerIterator(type, from, length, skipAdjacentDuplicates && !isOwnerThread());
		return ObjectSpliterators.asSpliteratorUnknownSize(iterator, Spliterator.ORDERED | Spliterator.NONNULL);
	}

	@Override
	public Object[] toArray() {
		if (isOwnerThread()) {
			return Arrays.copyOf(a, size, Object[].class);
		}
		return copyElements(0, Integer.MAX_VALUE, skipAdjacentDuplicates);
	}

	private Object[] copyElements(int from, int length, boolean distinct) {
		WorkerReadOnlyIterator iterator = newWorkerIterator(null, from, length, distinct);
		Object[] values = new Object[iterator.bound - iterator.cursor];
		int size = ObjectIterators.unwrap(iterator, values);
		return size == values.length ? values : Arrays.copyOf(values, size);
	}

	@Override
	public <T> T[] toArray(T[] target) {
		Objects.requireNonNull(target);
		if (isOwnerThread()) {
			return super.toArray(target);
		}
		if (target == a) {
			checkOwner();
		}
		return copyElements(0, Integer.MAX_VALUE, target);
	}

	@SuppressWarnings("unchecked")
	private <T> T[] copyElements(int from, int length, T[] target) {
		Object[] values = copyElements(from, length, skipAdjacentDuplicates);
		if (target.length < values.length) {
			return (T[]) Arrays.copyOf(values, values.length, target.getClass());
		}
		System.arraycopy(values, 0, target, 0, values.length);
		if (target.length > values.length) {
			target[values.length] = null;
		}
		return target;
	}

	@Override
	public void getElements(int from, Object[] target, int offset, int length) {
		Objects.checkFromIndexSize(offset, length, target.length);
		if (!isOwnerThread()) {
			getElementsAsync(from, target, offset, length);
			return;
		}
		Objects.checkFromIndexSize(from, length, size);
		if (target == a) {
			copy(a, from, offset, length);
		} else {
			System.arraycopy(a, from, target, offset, length);
		}
	}

	private void getElementsAsync(int from, Object[] target, int offset, int length) {
		if (target == a) {
			checkOwner();
		}
		Object[] array = readArray;
		Objects.checkFromIndexSize(from, length, Math.min(readSize, array.length));
		for (int i = 0; i < length; ++i) {
			E value = readAsync(array, from + i);
			if (value == null) {
				throw new IndexOutOfBoundsException(from + i);
			}
			target[offset + i] = value;
		}
	}

	@Override
	public ObjectList<E> subList(int from, int to) {
		Objects.checkFromToIndex(from, to, size());
		return new SubList(null, from, to - from);
	}

	/*
	 * Forward fastutil entry points to the local implementations.
	 */
	@Override
	public void trim() {
		trim(0);
	}

	@Override
	public ObjectListIterator<E> iterator() {
		return listIterator();
	}

	@Override
	public ObjectListIterator<E> listIterator() {
		return listIterator(0);
	}

	@Override
	public boolean contains(Object value) {
		return indexOf(value) >= 0;
	}

	@Override
	public void addElements(int index, E[] source) {
		addElements(index, source, 0, source.length);
	}

	@Override
	public void setElements(E[] source) {
		setElements(0, source);
	}

	@Override
	public void setElements(int index, E[] source) {
		setElements(index, source, 0, source.length);
	}

	@Override
	public boolean addAll(ObjectList<? extends E> source) {
		return addAll(size(), source);
	}

	@Override
	public boolean addAll(int index, ObjectList<? extends E> source) {
		return addAll(index, (Collection<? extends E>) source);
	}

	@Override
	public void push(E value) {
		add(value);
	}

	@Override
	public E pop() {
		if (isEmpty()) {
			throw new NoSuchElementException();
		}
		return remove(size() - 1);
	}

	@Override
	public E top() {
		if (isEmpty()) {
			throw new NoSuchElementException();
		}
		return get(size() - 1);
	}

	@Override
	public E peek(int offset) {
		return get(size() - 1 - offset);
	}

	private class SubList extends AbstractObjectList<E> {
		private final SubList parent;
		private final int from;
		private volatile int length;

		private SubList(SubList parent, int from, int length) {
			this.parent = parent;
			this.from = from;
			this.length = length;
		}

		private void resize(int delta) {
			for (SubList view = this; view != null; view = view.parent) {
				view.length += delta;
			}
		}

		@Override
		public ObjectList<E> subList(int from, int to) {
			Objects.checkFromToIndex(from, to, size());
			return new SubList(this, this.from + from, to - from);
		}

		@Override
		public ObjectListIterator<E> listIterator(int index) {
			boolean ownerThread = isOwnerThread();
			Object[] array = ownerThread ? a : readArray;
			int available = ownerThread ? AsyncReadArrayList.this.size : Math.min(readSize, array.length);
			int start = Math.min(from, available);
			int viewSize = Math.min(length, Math.max(0, available - from));
			if (ownerThread) {
				Objects.checkIndex(index, viewSize + 1);
				return new OwnerSubListIterator(array, start, start + viewSize, start + index, this);
			}
			if (index < 0) {
				throw new IndexOutOfBoundsException(index);
			}
			return newBoundedListIterator(array, start, start + viewSize, start + Math.min(index, viewSize),
				skipAdjacentDuplicates, this);
		}

		@Override
		public E get(int index) {
			Objects.checkIndex(index, size());
			return isOwnerThread() ? a[from + index] : getAsync(from + index);
		}

		@Override
		public void getElements(int index, Object[] target, int offset, int length) {
			Objects.checkFromIndexSize(index, length, size());
			AsyncReadArrayList.this.getElements(from + index, target, offset, length);
		}

		@Override
		public int size() {
			return Math.min(length, Math.max(0, AsyncReadArrayList.this.size() - from));
		}

		@Override
		public E set(int index, E value) {
			Objects.checkIndex(index, size());
			return AsyncReadArrayList.this.set(from + index, value);
		}

		@Override
		public void add(int index, E value) {
			Objects.checkIndex(index, size() + 1);
			AsyncReadArrayList.this.add(from + index, value);
			resize(1);
		}

		@Override
		public E remove(int index) {
			Objects.checkIndex(index, size());
			E value = AsyncReadArrayList.this.remove(from + index);
			resize(-1);
			return value;
		}

		@Override
		public void size(int newSize) {
			checkOwner();
			super.size(newSize);
		}

		@Override
		public boolean addAll(int index, Collection<? extends E> source) {
			checkOwner();
			return super.addAll(index, source);
		}

		@Override
		public void addElements(int index, E[] source, int offset, int length) {
			checkOwner();
			super.addElements(index, source, offset, length);
		}

		@Override
		public void setElements(int index, E[] source, int offset, int length) {
			checkOwner();
			super.setElements(index, source, offset, length);
		}

		@Override
		public void removeElements(int from, int to) {
			checkOwner();
			super.removeElements(from, to);
		}

		@Override
		public boolean remove(Object value) {
			checkOwner();
			return super.remove(value);
		}

		@Override
		public boolean removeIf(Predicate<? super E> filter) {
			checkOwner();
			return super.removeIf(filter);
		}

		@Override
		public boolean removeAll(Collection<?> source) {
			checkOwner();
			return super.removeAll(source);
		}

		@Override
		public boolean retainAll(Collection<?> source) {
			checkOwner();
			return super.retainAll(source);
		}

		@Override
		public void replaceAll(UnaryOperator<E> operator) {
			checkOwner();
			super.replaceAll(operator);
		}

		@Override
		public void sort(Comparator<? super E> comparator) {
			checkOwner();
			super.sort(comparator);
		}

		@Override
		public void unstableSort(Comparator<? super E> comparator) {
			checkOwner();
			super.unstableSort(comparator);
		}

		@Override
		public void forEach(Consumer<? super E> action) {
			Objects.requireNonNull(action);
			if (isOwnerThread()) {
				E[] array = a;
				for (int i = from, bound = from + size(); i < bound; ++i) {
					E value = array[i];
					if (value != null) {
						action.accept(value);
					}
				}
			} else {
				iterator().forEachRemaining(action);
			}
		}

		@Override
		public ObjectSpliterator<E> spliterator() {
			return boundedSpliterator(null, from, length);
		}

		@Override
		public Object[] toArray() {
			if (isOwnerThread()) {
				int size = size();
				return size == 0 ? new Object[0] : Arrays.copyOfRange(a, from, from + size, Object[].class);
			}
			return copyElements(from, length, skipAdjacentDuplicates);
		}

		@SuppressWarnings("unchecked")
		@Override
		public <T> T[] toArray(T[] target) {
			Objects.requireNonNull(target);
			if (target == a) {
				checkOwner();
				throw new IllegalArgumentException("Cannot export a sublist into the backing array");
			}
			if (isOwnerThread()) {
				int size = size();
				if (target.length < size) {
					return (T[]) Arrays.copyOfRange(a, from, from + size, target.getClass());
				}
				if (size != 0) {
					System.arraycopy(a, from, target, 0, size);
				}
				if (target.length > size) {
					target[size] = null;
				}
				return target;
			}
			return copyElements(from, length, target);
		}

		@Override
		public int hashCode() {
			return hash(this);
		}

		@Override
		public boolean equals(Object other) {
			return equal(this, other);
		}

		@Override
		public String toString() {
			return text(this);
		}

		/*
		 * Preserve fastutil's method delegation.
		 */
		@Override
		public ObjectListIterator<E> iterator() {
			return listIterator();
		}

		@Override
		public ObjectListIterator<E> listIterator() {
			return listIterator(0);
		}

		@Override
		public boolean add(E value) {
			add(size(), value);
			return true;
		}

		@Override
		public boolean addAll(Collection<? extends E> source) {
			return addAll(size(), source);
		}

		@Override
		public void clear() {
			removeElements(0, size());
		}

		@Override
		public void addElements(int index, E[] source) {
			addElements(index, source, 0, source.length);
		}

		@Override
		public void setElements(E[] source) {
			setElements(0, source);
		}

		@Override
		public void setElements(int index, E[] source) {
			setElements(index, source, 0, source.length);
		}

		@Override
		public boolean addAll(ObjectList<? extends E> source) {
			return addAll(size(), source);
		}

		@Override
		public boolean addAll(int index, ObjectList<? extends E> source) {
			return addAll(index, (Collection<? extends E>) source);
		}

		@Override
		public void push(E value) {
			add(value);
		}

		@Override
		public E pop() {
			if (isEmpty()) {
				throw new NoSuchElementException();
			}
			return remove(size() - 1);
		}

		@Override
		public E top() {
			if (isEmpty()) {
				throw new NoSuchElementException();
			}
			return get(size() - 1);
		}

		@Override
		public E peek(int offset) {
			return get(size() - 1 - offset);
		}
	}

	@Override
	@SuppressWarnings({"unchecked", "MethodDoesntCallSuperMethod"})
	public AsyncReadArrayList<E> clone() {
		E[] values = isOwnerThread() ? Arrays.copyOf(a, size) : (E[]) copyElements(0, Integer.MAX_VALUE, false);
		return new AsyncReadArrayList<>(values, skipAdjacentDuplicates, ownerCheck);
	}

	@Override
	public int hashCode() {
		return hash(this);
	}

	private static int hash(Iterable<?> source) {
		int hash = 1;
		for (Object value : source) {
			hash = 31 * hash + value.hashCode();
		}
		return hash;
	}

	@Override
	public String toString() {
		return text(this);
	}

	private static String text(Iterable<?> source) {
		StringBuilder result = new StringBuilder("[");
		String separator = "";
		for (Object value : source) {
			result.append(separator).append(value == source ? "(this list)" : value);
			separator = ", ";
		}
		return result.append(']').toString();
	}

	@Override
	public boolean equals(ObjectArrayList<E> other) {
		return equals((Object) other);
	}

	@Override
	public boolean equals(Object other) {
		return equal(this, other);
	}

	private static boolean equal(Iterable<?> source, Object other) {
		if (other == source) {
			return true;
		}
		if (!(other instanceof List<?> list)) {
			return false;
		}
		Iterator<?> right = list.iterator();
		for (Object value : source) {
			if (!right.hasNext() || !Objects.equals(value, right.next())) {
				return false;
			}
		}
		return !right.hasNext();
	}

	@Override
	public int compareTo(ObjectArrayList<? extends E> other) {
		return compareTo((List<? extends E>) other);
	}

	@SuppressWarnings("unchecked")
	@Override
	public int compareTo(List<? extends E> other) {
		Iterator<? extends E> right = other.iterator();
		for (E value : this) {
			if (!right.hasNext()) {
				return 1;
			}
			int result = ((Comparable<E>) value).compareTo(right.next());
			if (result != 0) {
				return result;
			}
		}
		return right.hasNext() ? -1 : 0;
	}

	private int countWorkerMatches(Class<?> type, boolean stopAtFirst) {
		Object[] array = readArray;
		int bound = Math.min(readSize, array.length);
		E previous = null;
		int count = 0;
		for (int i = 0; i < bound; ++i) {
			E value = readAsync(array, i);
			if (value == null || value == previous) {
				continue;
			}
			if (skipAdjacentDuplicates) {
				previous = value;
			}
			if (type.isInstance(value)) {
				if (stopAtFirst) {
					return 1;
				}
				++count;
			}
		}
		return count;
	}

	/**
	 * Returns a read-only live view filtered by type. Creating the view leaves the owner's type cache untouched.
	 */
	public <T> List<T> filteredView(Class<T> type) {
		Objects.requireNonNull(type);
		return Collections.unmodifiableList(new AbstractList<>() {
			@Override
			@SuppressWarnings("unchecked")
			public Spliterator<T> spliterator() {
				return (Spliterator<T>) boundedSpliterator(type, 0, Integer.MAX_VALUE);
			}

			@Override
			public <A> A[] toArray(A[] target) {
				if (target == a) {
					checkOwner();
					throw new IllegalArgumentException("Cannot export a filtered view into the backing array");
				}
				return super.toArray(target);
			}

			@Override
			public T get(int index) {
				if (index < 0) {
					throw new IndexOutOfBoundsException(index);
				}
				Iterator<T> iterator = iterator();
				for (int i = 0; iterator.hasNext(); ++i) {
					T value = iterator.next();
					if (i == index) {
						return value;
					}
				}
				throw new IndexOutOfBoundsException(index);
			}

			@Override
			public int indexOf(Object value) {
				int index = 0;
				for (T entry : this) {
					if (Objects.equals(value, entry)) {
						return index;
					}
					++index;
				}
				return -1;
			}

			@Override
			public int lastIndexOf(Object value) {
				int index = 0;
				int found = -1;
				for (T entry : this) {
					if (Objects.equals(value, entry)) {
						found = index;
					}
					++index;
				}
				return found;
			}

			@Override
			public boolean equals(Object other) {
				return equal(this, other);
			}

			@Override
			public Iterator<T> iterator() {
				return filteredIterator(type);
			}

			@Override
			public boolean isEmpty() {
				if (!isOwnerThread()) {
					return countWorkerMatches(type, true) == 0;
				}
				for (E value : AsyncReadArrayList.this) {
					if (type.isInstance(value)) {
						return false;
					}
				}
				return true;
			}

			@Override
			public int size() {
				if (!isOwnerThread()) {
					return countWorkerMatches(type, false);
				}
				int count = 0;
				for (E value : AsyncReadArrayList.this) {
					if (type.isInstance(value)) {
						++count;
					}
				}
				return count;
			}
		});
	}
}
