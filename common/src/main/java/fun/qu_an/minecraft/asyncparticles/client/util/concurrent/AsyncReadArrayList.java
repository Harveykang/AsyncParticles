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

/**
 * 不允许空值元素的列表，仅所属线程可写；读取迭代器的遍历范围有界，并提供弱一致性。
 * 所属线程以普通方式读取数组；其他线程以 acquire 语义读取单个元素，
 * 并在使用元素前校验批量复制的版本，全程不获取读锁。
 * 读取迭代器可选择跳过相邻的重复引用；索引读取按捕获的范围检查边界。
 * 显式传入的判定在每次检查时执行，列表生命周期内最多只能认定同一个写线程。
 * clone 沿用原列表的所属线程判定。
 */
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
	private E read(Object[] array, int index) {
		if (isOwnerThread()) {
			return (E) array[index];
		}
		if (array.length < COPY_THRESHOLD) {
			return (E) ELEMENT.getAcquire(array, index);
		}
		return readAsync(array, index);
	}

	@SuppressWarnings("unchecked")
	private E readAsync(Object[] array, int index) {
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
		E value = read(array, index);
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

	private void grow(int count) {
		int required = Math.addExact(size, count);
		if (required > a.length) {
			if (required > MAX_GROW_CAPACITY) {
				throw new OutOfMemoryError("List capacity exceeded");
			}
			ensureCapacity(Math.clamp(a.length + a.length / 2, required, MAX_GROW_CAPACITY));
		}
	}

	@Override
	public boolean add(E value) {
		checkOwner();
		Objects.requireNonNull(value);
		grow(1);
		write(size++, value);
		publishSize();
		return true;
	}

	@Override
	public void add(int index, E value) {
		checkOwner();
		Objects.checkIndex(index, size + 1);
		Objects.requireNonNull(value);
		grow(1);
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
		Arrays.fill(a, newSize, size, null);
		size = newSize;
		publishSize();
	}

	@Override
	public void clear() {
		checkOwner();
		Arrays.fill(a, 0, size, null);
		size = 0;
		publishSize();
	}

	/**
	 * 仅允许保持或缩小长度，否则抛异常。
	 */
	@Override
	public void size(int newSize) {
		checkOwner();
		if (newSize < 0 || newSize > size) {
			throw new IllegalArgumentException("A non-null list can only shrink through size(int)");
		}
		removeElements(newSize, size);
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
	public boolean addAll(int index, ObjectList<? extends E> source) {
		return addAll(index, (Collection<? extends E>) source);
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
		grow(length);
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
		Arrays.fill(array, newSize, length, null);
		size = newSize;
		publishSize();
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
		for (int i = 0; i < size; ++i) {
			E[] array = a;
			int length = size;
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
	public void trim() {
		trim(0);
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
	 * 所属线程获取底层数组；其他线程获取独立的数组副本。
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
			result[i] = read(array, i);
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
			Object entry = read(array, i);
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
			Object entry = read(array, i);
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
		return isOwnerThread() ? new OwnerReadOnlyIterator(0) : new WorkerReadOnlyIterator(null);
	}

	@SuppressWarnings("unchecked")
	private <T> Iterator<T> filteredIterator(Class<T> type) {
		return (Iterator<T>) (isOwnerThread() ? new OwnerFilteredIterator(type) : new WorkerReadOnlyIterator(type));
	}

	private class OwnerReadOnlyIterator implements Iterator<E> {
		int cursor;
		BoundedListIterator reader;

		private OwnerReadOnlyIterator(int cursor) {
			this.cursor = cursor;
		}

		int lastIndex() {
			return -1;
		}

		void advance(int position, int lastIndex) {
			cursor = position;
		}

		final BoundedListIterator reader() {
			if (reader == null || reader.cursor != cursor) {
				reader = newBoundedListIterator(cursor);
				reader.last = lastIndex();
			}
			return reader;
		}

		@Override
		public boolean hasNext() {
			return isOwnerThread() ? cursor < size : reader().hasNext();
		}

		@Override
		public E next() {
			if (isOwnerThread()) {
				if (cursor >= size) {
					throw new NoSuchElementException();
				}
				return nextOwner();
			}
			BoundedListIterator iterator = reader();
			E value = iterator.next();
			advance(iterator.cursor, iterator.last);
			return value;
		}

		private E nextOwner() {
			int index = cursor;
			advance(index + 1, index);
			return a[index];
		}

		@Override
		public void forEachRemaining(Consumer<? super E> action) {
			Objects.requireNonNull(action);
			if (isOwnerThread()) {
				while (cursor < size) {
					action.accept(nextOwner());
				}
			} else {
				BoundedListIterator iterator = reader();
				try {
					iterator.forEachRemaining(action);
				} finally {
					advance(iterator.cursor, iterator.last);
				}
			}
		}
	}

	private final class OwnerListIterator extends OwnerReadOnlyIterator implements ObjectListIterator<E> {
		private int last = -1;

		private OwnerListIterator(int cursor) {
			super(cursor);
		}

		@Override
		int lastIndex() {
			return last;
		}

		@Override
		void advance(int position, int lastIndex) {
			cursor = position;
			last = lastIndex;
		}

		@Override
		public boolean hasPrevious() {
			return isOwnerThread() ? cursor > 0 : reader().hasPrevious();
		}

		@Override
		public E previous() {
			if (!isOwnerThread()) {
				BoundedListIterator iterator = reader();
				E value = iterator.previous();
				advance(iterator.cursor, iterator.last);
				return value;
			}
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
			checkOwner();
			if (last < 0) {
				throw new IllegalStateException();
			}
			AsyncReadArrayList.this.remove(last);
			if (last < cursor) {
				--cursor;
			}
			last = -1;
			reader = null;
		}

		@Override
		public void set(E value) {
			checkOwner();
			if (last < 0) {
				throw new IllegalStateException();
			}
			AsyncReadArrayList.this.set(last, value);
			reader = null;
		}

		@Override
		public void add(E value) {
			checkOwner();
			AsyncReadArrayList.this.add(cursor, value);
			++cursor;
			last = -1;
			reader = null;
		}
	}

	private final class OwnerFilteredIterator extends OwnerReadOnlyIterator {
		private final Class<?> type;
		private E next;

		private OwnerFilteredIterator(Class<?> type) {
			super(0);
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

		@Override
		public void forEachRemaining(Consumer<? super E> action) {
			Objects.requireNonNull(action);
			while (hasNext()) {
				action.accept(next());
			}
		}
	}

	private final class WorkerReadOnlyIterator implements Iterator<E> {
		private final Object[] array = readArray;
		private final int bound = Math.min(readSize, array.length);
		private int cursor;
		private E previous;
		private final Class<?> type;
		private E next;

		private WorkerReadOnlyIterator(Class<?> type) {
			this.type = type;
		}

		@Override
		public boolean hasNext() {
			if (next != null) {
				return true;
			}
			for (int i = cursor; i < bound; ++i) {
				E value = read(array, i);
				if (value == null || value == previous) {
					continue;
				}
				cursor = i + 1;
				if (skipAdjacentDuplicates) {
					previous = value;
				}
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

	private class BoundedListIterator implements ObjectListIterator<E> {
		private Object[] array;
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
				E value = read(array, i);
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
				E value = read(array, i);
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
			checkOwner();
			if (last < 0) {
				throw new IllegalStateException();
			}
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
			checkOwner();
			if (last < 0) {
				throw new IllegalStateException();
			}
			AsyncReadArrayList.this.set(last, value);
			forget();
		}

		@Override
		public void add(E value) {
			checkOwner();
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
		return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.ORDERED | Spliterator.NONNULL);
	}

	@Override
	public Object[] toArray() {
		if (isOwnerThread()) {
			return Arrays.copyOf(a, size, Object[].class);
		}
		return copyElements(skipAdjacentDuplicates);
	}

	private Object[] copyElements(boolean distinct) {
		Object[] array = readArray;
		BoundedListIterator iterator = newBoundedListIterator(array, 0, Math.min(readSize, array.length), 0, distinct, null);
		Object[] values = new Object[iterator.bound];
		int size = ObjectIterators.unwrap(iterator, values);
		return size == values.length ? values : Arrays.copyOf(values, size);
	}

	@SuppressWarnings("unchecked")
	@Override
	public <T> T[] toArray(T[] target) {
		Objects.requireNonNull(target);
		if (isOwnerThread()) {
			return super.toArray(target);
		}
		if (target == a) {
			checkOwner();
		}
		Object[] values = toArray();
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
			E value = read(array, from + i);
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
			} else {
				if (index < 0) {
					throw new IndexOutOfBoundsException(index);
				}
				index = Math.min(index, viewSize);
			}
			return newBoundedListIterator(array, start, start + viewSize, start + index,
				skipAdjacentDuplicates && !ownerThread, this);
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
			return ObjectSpliterators.asSpliteratorUnknownSize(iterator(), Spliterator.ORDERED | Spliterator.NONNULL);
		}

		@Override
		public Object[] toArray() {
			if (isOwnerThread()) {
				int size = size();
				return size == 0 ? new Object[0] : Arrays.copyOfRange(a, from, from + size, Object[].class);
			}
			ArrayList<E> values = new ArrayList<>();
			forEach(values::add);
			return values.toArray();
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
			ArrayList<E> values = new ArrayList<>();
			forEach(values::add);
			return values.toArray(target);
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
	}

	@Override
	@SuppressWarnings({"unchecked", "MethodDoesntCallSuperMethod"})
	public AsyncReadArrayList<E> clone() {
		E[] values = isOwnerThread() ? Arrays.copyOf(a, size) : (E[]) copyElements(false);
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
			E value = read(array, i);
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
	 * 按类型筛选的只读动态视图；创建视图不会填充所属线程的类型缓存。
	 */
	public <T> List<T> filteredView(Class<T> type) {
		Objects.requireNonNull(type);
		return Collections.unmodifiableList(new AbstractList<>() {
			@Override
			public Spliterator<T> spliterator() {
				return Spliterators.spliteratorUnknownSize(iterator(), Spliterator.ORDERED | Spliterator.NONNULL);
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
