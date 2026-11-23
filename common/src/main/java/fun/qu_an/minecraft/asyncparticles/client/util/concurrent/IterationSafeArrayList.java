package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.objects.*;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Array;
import java.util.*;
import java.util.function.Predicate;

public class IterationSafeArrayList<E> extends ObjectArrayList<E> {
	/**
	 * @apiNote This list does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public IterationSafeArrayList() {
		super();
	}

	/**
	 * @apiNote This list does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public IterationSafeArrayList(Collection<E> c) {
		super(c);
	}

	/**
	 * @apiNote This list does not allow the same object to be adjacent elements, which can cause issues with iteration.
	 */
	public IterationSafeArrayList(int i) {
		super(i);
	}

	@SuppressWarnings("unchecked")
	@Override
	public void removeElements(final int from, final int to) {
		it.unimi.dsi.fastutil.Arrays.ensureFromTo(size, from, to);
		if (to != size) {
			final E[] b = (E[]) Array.newInstance(a.getClass().getComponentType(), a.length);
			System.arraycopy(a, 0, b, 0, from);
			System.arraycopy(a, to, b, from, size - to);
			this.a = b;
		} else {
			Arrays.fill(a, from, to, null);
		}
		size -= (to - from);
	}

	@Override
	public void addElements(int index, E[] source, int offset, int length) {
		if (index == size) {
			super.addElements(index, source, offset, length);
			return;
		}
		ensureIndex(index);
		ObjectArrays.ensureOffsetLength(source, offset, length);
		if (length == 0) {
			return;
		}
		int newSize = Math.addExact(size, length);
		// Existing iterators keep the original array when a middle insertion shifts elements.
		E[] replacement = Arrays.copyOf(a, Math.max(a.length, newSize));
		System.arraycopy(a, index, replacement, index + length, size - index);
		System.arraycopy(source, offset, replacement, index, length);
		a = replacement;
		size = newSize;
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean addAll(int index, Collection<? extends E> source) {
		ensureIndex(index);
		E[] values = (E[]) source.toArray();
		addElements(index, values, 0, values.length);
		return values.length != 0;
	}

	@Override
	public boolean addAll(int index, ObjectList<? extends E> source) {
		if (index == size) {
			return super.addAll(index, source);
		}
		return addAll(index, (Collection<? extends E>) source);
	}

	@Override
	public boolean removeAll(final Collection<?> c) {
		return removeIf(c::contains);
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean removeIf(final @NotNull Predicate<? super E> filter) {
		final E[] a = this.a;
		int i = 0;
		int size = this.size;
		for (; i < size; i++) {
			if (filter.test(a[i])) {
				break;
			}
		}
		if (i == size) {
			return false;
		}
		final E[] b = (E[]) Array.newInstance(a.getClass().getComponentType(), a.length);
		System.arraycopy(a, 0, b, 0, i); // Copy the elements before the first removed one.
		int j = i++; // Index of the next element to copy.
		for (; i < size; i++) {
			E e = a[i];
			if (!filter.test(e)) {
				b[j++] = e;
			}
		}
		this.a = b;
		this.size = j;
		return true;
	}

	@SuppressWarnings("unchecked")
	@Override
	public @NotNull ObjectListIterator<E> listIterator(int i) {
		int s = size();
		if (i < 0 || i > s) {
			throw new IndexOutOfBoundsException("Index: " + i + ", Size: " + s);
		}
		if (s == 0) {
			return ObjectIterators.EMPTY_ITERATOR;
		}
		return new ListItr(a, s, i);
	}

	@Override
	public Object @NotNull [] toArray() {
		E[] es = this.a;
		int size = Math.min(es.length, size());
		return Arrays.copyOf(es, size, Object[].class);
	}

	@SuppressWarnings({"unchecked", "SuspiciousSystemArraycopy"})
	@Override
	public <K> K @NotNull [] toArray(K[] a) {
		E[] es = this.a;
		int size = Math.min(es.length, size());
		if (a == null) {
			a = (K[]) new Object[size];
		} else if (a.length < size) {
			a = (K[]) Array.newInstance(a.getClass().getComponentType(), size);
		}
		System.arraycopy(es, 0, a, 0, size);
		if (a.length > size) {
			a[size] = null;
		}
		return a;
	}

	private class ListItr implements ObjectListIterator<E> {
		private final E[] array;
		private int fence;
		private int cursor;
		private int last = -1;
		private E current;
		private boolean lastForward;
		private E buffered;
		private int bufferedIndex;
		private boolean bufferedForward;

		ListItr(E[] array, int size, int index) {
			this.array = array;
			fence = Math.min(array.length, size);
			cursor = Math.min(index, fence);
		}

		private boolean prepare(boolean forward) {
			if (buffered != null && bufferedForward == forward) {
				return true;
			}
			buffered = null;
			E skip = lastForward == forward ? current : null;
			int step = forward ? 1 : -1;
			for (int i = forward ? cursor : cursor - 1; i >= 0 && i < fence; i += step) {
				E value = array[i];
				if (value != null && value != skip) {
					buffered = value;
					bufferedIndex = i;
					bufferedForward = forward;
					return true;
				}
			}
			return false;
		}

		private E take(boolean forward) {
			if (!prepare(forward)) {
				throw new NoSuchElementException();
			}
			last = bufferedIndex;
			cursor = forward ? last + 1 : last;
			lastForward = forward;
			current = buffered;
			buffered = null;
			return current;
		}

		@Override
		public boolean hasNext() {
			return prepare(true);
		}

		@Override
		public E next() {
			return take(true);
		}

		@Override
		public boolean hasPrevious() {
			return prepare(false);
		}

		@Override
		public E previous() {
			return take(false);
		}

		@Override
		public int nextIndex() {
			return cursor;
		}

		@Override
		public int previousIndex() {
			return cursor - 1;
		}

		/** Iterator removal requires exclusive access to the list. */
		@Override
		public void remove() {
			if (last < 0) {
				throw new IllegalStateException();
			}
			if (array != a || last >= size() || array[last] != current) {
				throw new ConcurrentModificationException();
			}
			IterationSafeArrayList.this.remove(last);
			if (last < cursor) {
				--cursor;
			}
			--fence;
			last = -1;
			current = buffered = null;
		}
	}
}
