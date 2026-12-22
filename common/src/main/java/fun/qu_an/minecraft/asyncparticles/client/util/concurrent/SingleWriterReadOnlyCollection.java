package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;

public final class SingleWriterReadOnlyCollection<E> extends AbstractCollection<E> {
	private final AsyncReadArrayList<E> values;

	SingleWriterReadOnlyCollection(AsyncReadArrayList<E> values) {
		this.values = values;
	}

	@SuppressWarnings("unchecked")
	public static <E> Collection<E> wrap(Collection<E> source) {
		if (source instanceof AsyncReadArrayList<?> list) {
			return ((AsyncReadArrayList<E>) list).readOnlyView();
		}
		return Collections.unmodifiableCollection(source);
	}

	@SuppressWarnings("unchecked")
	public static <E> Collection<E> wrap(List<E> source) {
		if (source instanceof AsyncReadArrayList<?> list) {
			return ((AsyncReadArrayList<E>) list).readOnlyView();
		}
		return Collections.unmodifiableList(source);
	}

	@Override
	public int size() {
		return values.size();
	}

	@Override
	public boolean isEmpty() {
		return values.isEmpty();
	}

	@Override
	public boolean contains(Object value) {
		return values.contains(value);
	}

	@Override
	public boolean containsAll(Collection<?> source) {
		return values.containsAll(source);
	}

	@Override
	public Object[] toArray() {
		return values.toArray();
	}

	@Override
	public <T> T[] toArray(T[] target) {
		return values.toArray(target);
	}

	@Override
	public <T> T[] toArray(IntFunction<T[]> generator) {
		return values.toArray(generator);
	}

	@Override
	public void forEach(Consumer<? super E> action) {
		values.forEach(action);
	}

	@Override
	public Spliterator<E> spliterator() {
		return values.spliterator();
	}

	@Override
	public Iterator<E> iterator() {
		return values.readOnlyIterator();
	}

	@Override
	public String toString() {
		return values.toString();
	}

	@Override
	public boolean add(E value) {
		throw new UnsupportedOperationException();
	}

	@Override
	public boolean addAll(Collection<? extends E> source) {
		throw new UnsupportedOperationException();
	}

	@Override
	public boolean remove(Object value) {
		throw new UnsupportedOperationException();
	}

	@Override
	public boolean removeAll(Collection<?> source) {
		throw new UnsupportedOperationException();
	}

	@Override
	public boolean retainAll(Collection<?> source) {
		throw new UnsupportedOperationException();
	}

	@Override
	public boolean removeIf(Predicate<? super E> filter) {
		throw new UnsupportedOperationException();
	}

	@Override
	public void clear() {
		throw new UnsupportedOperationException();
	}
}
