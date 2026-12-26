package fun.qu_an.minecraft.asyncparticles.client.compat.iris;

import com.google.common.collect.Iterators;
import it.unimi.dsi.fastutil.objects.*;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

public class IrisParticleIdMap<K, V> extends Object2ObjectFunctions.SynchronizedFunction<K, V> implements Object2ObjectMap<K, V> {
	private final ConcurrentHashMap<K, V> delegate;

	public IrisParticleIdMap(Object2ObjectMap<K, V> original) {
		this(new ConcurrentHashMap<>(original));
	}

	public IrisParticleIdMap(ConcurrentHashMap<K, V> map) {
		super(Object2ObjectMaps.emptyMap());
		delegate = Objects.requireNonNull(map);
	}

	@Override
	public int size() {
		return delegate.size();
	}

	@Override
	public boolean isEmpty() {
		return delegate.isEmpty();
	}

	@Override
	public boolean containsKey(Object key) {
		return delegate.containsKey(key);
	}

	@Override
	public boolean containsValue(Object value) {
		return delegate.containsValue(value);
	}

	@Override
	public V get(Object key) {
		return delegate.get(key);
	}

	@Override
	public V apply(K key) {
		return get(key);
	}

	@Override
	public V getOrDefault(Object key, V fallback) {
		return delegate.getOrDefault(key, fallback);
	}

	@Override
	public V put(K key, V value) {
		return delegate.put(key, value);
	}

	@Override
	public V putIfAbsent(K key, V value) {
		return delegate.putIfAbsent(key, value);
	}

	@Override
	public void putAll(Map<? extends K, ? extends V> m) {
		delegate.putAll(m);
	}

	@Override
	public V remove(Object key) {
		return delegate.remove(key);
	}

	@Override
	public boolean remove(Object key, Object value) {
		return delegate.remove(key, value);
	}

	@Override
	public V replace(K key, V value) {
		return delegate.replace(key, value);
	}

	@Override
	public boolean replace(K key, V oldValue, V newValue) {
		return delegate.replace(key, oldValue, newValue);
	}

	@Override
	public void replaceAll(BiFunction<? super K, ? super V, ? extends V> f) {
		delegate.replaceAll(f);
	}

	@Override
	public void forEach(BiConsumer<? super K, ? super V> action) {
		delegate.forEach(action);
	}

	@Override
	public void clear() {
		delegate.clear();
	}

	@Override
	public int hashCode() {
		return delegate.hashCode();
	}

	@Override
	public boolean equals(Object o) {
		return delegate.equals(o);
	}

	@Override
	public String toString() {
		return delegate.toString();
	}

	@Override
	public V computeIfAbsent(K key, Function<? super K, ? extends V> factory) {
		return delegate.computeIfAbsent(key, factory);
	}

	@Override
	public V computeIfAbsent(K key, Object2ObjectFunction<? super K, ? extends V> factory) {
		return delegate.computeIfAbsent(key, factory);
	}

	@Override
	public V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> f) {
		return delegate.computeIfPresent(key, f);
	}

	@Override
	public V compute(K key, BiFunction<? super K, ? super V, ? extends V> f) {
		return delegate.compute(key, f);
	}

	@Override
	public V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> f) {
		return delegate.merge(key, value, f);
	}

	@Override
	public ObjectSet<K> keySet() {
		return new AbstractObjectSet<>() {
			@Override
			public int size() {
				return delegate.size();
			}

			@Override
			public boolean contains(Object key) {
				return delegate.containsKey(key);
			}

			@Override
			public boolean remove(Object key) {
				return delegate.remove(key) != null;
			}

			@Override
			public void clear() {
				delegate.clear();
			}

			@Override
			public ObjectIterator<K> iterator() {
				return ObjectIterators.asObjectIterator(delegate.keySet().iterator());
			}
		};
	}

	@Override
	public ObjectCollection<V> values() {
		return new AbstractObjectCollection<>() {
			@Override
			public int size() {
				return delegate.size();
			}

			@Override
			public boolean contains(Object value) {
				return delegate.containsValue(value);
			}

			@Override
			public boolean remove(Object value) {
				return delegate.values().remove(value);
			}

			@Override
			public void clear() {
				delegate.clear();
			}

			@Override
			public ObjectIterator<V> iterator() {
				return ObjectIterators.asObjectIterator(delegate.values().iterator());
			}
		};
	}

	@Override
	public ObjectSet<Entry<K, V>> object2ObjectEntrySet() {
		return new AbstractObject2ObjectMap.BasicEntrySet<>(this) {
			@Override
			public ObjectIterator<Entry<K, V>> iterator() {
				return ObjectIterators.asObjectIterator(Iterators.transform(delegate.entrySet().iterator(),
					e -> new AbstractObject2ObjectMap.BasicEntry<>(e.getKey(), e.getValue()) {
						@Override
						public V setValue(V value) {
							V old = e.setValue(value);
							this.value = value;
							return old;
						}
					}));
			}
		};
	}
}
