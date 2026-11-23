package fun.qu_an.minecraft.asyncparticles.client.core.particle;

import fun.qu_an.minecraft.asyncparticles.client.core.Diagnostic;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.ThreadUtil;
import fun.qu_an.minecraft.asyncparticles.client.util.concurrent.UnsplitView;

import java.util.Collections;
import java.util.Iterator;
import java.util.NoSuchElementException;

public class EntityStorageHelper {
	public static boolean isReadBlocked() {
		if (!ThreadUtil.isOnParticleThread()) {
			return false;
		}
		Diagnostic.illegalEntityStorageAccess();
		return true;
	}

	@SuppressWarnings("unchecked")
	public static <T> Iterable<T> guardReads(Iterable<? extends T> source) {
		return (UnsplitView<T>) () -> {
			if (isReadBlocked()) {
				return Collections.emptyIterator();
			}
			Iterator<T> iterator = (Iterator<T>) source.iterator();
			return new Iterator<>() {
				@Override
				public boolean hasNext() {
					return !isReadBlocked() && iterator.hasNext();
				}

				@Override
				public T next() {
					if (isReadBlocked()) {
						throw new NoSuchElementException();
					}
					return iterator.next();
				}
			};
		};
	}
}
