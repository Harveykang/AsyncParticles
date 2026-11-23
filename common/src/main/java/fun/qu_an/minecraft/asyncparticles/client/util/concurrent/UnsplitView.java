package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import java.util.Iterator;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;

@FunctionalInterface
public interface UnsplitView<T> extends Iterable<T> {
	@Override
	default Spliterator<T> spliterator() {
		Iterator<T> entities = iterator();
		return new Spliterators.AbstractSpliterator<>(Long.MAX_VALUE, Spliterator.ORDERED) {
			@Override
			public boolean tryAdvance(Consumer<? super T> action) {
				Objects.requireNonNull(action);
				if (!entities.hasNext()) {
					return false;
				}
				action.accept(entities.next());
				return true;
			}

			@Override
			public Spliterator<T> trySplit() {
				return null;
			}
		};
	}
}
