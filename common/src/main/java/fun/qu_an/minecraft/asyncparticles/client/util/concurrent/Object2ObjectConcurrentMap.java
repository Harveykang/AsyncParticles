package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import com.google.common.collect.ForwardingMapEntry;
import com.google.common.collect.Iterators;
import it.unimi.dsi.fastutil.objects.*;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

public final class Object2ObjectConcurrentMap<K, V> extends Object2ObjectFunctions.SynchronizedFunction<K, V>
	implements Object2ObjectMap<K, V> {
	private final ConcurrentHashMap<K, V> delegate;
	private volatile V defRetValue;

	public Object2ObjectConcurrentMap() {
		this(new ConcurrentHashMap<>());
	}

	public Object2ObjectConcurrentMap(Object2ObjectMap<K, V> original) {
		this(new ConcurrentHashMap<>(original));
		defRetValue = original.defaultReturnValue();
	}

	public Object2ObjectConcurrentMap(ConcurrentHashMap<K, V> map) {
		super(Object2ObjectMaps.emptyMap());
		delegate = Objects.requireNonNull(map);
	}

	private V orDefault(V value) {
		return value == null ? defRetValue : value;
	}

	@Override public V defaultReturnValue() { return defRetValue; }
	@Override public void defaultReturnValue(V value) { defRetValue = value; }
	@Override public int size() { return delegate.size(); }
	@Override public boolean isEmpty() { return delegate.isEmpty(); }
	@Override public boolean containsKey(Object key) { return delegate.containsKey(key); }
	@Override public boolean containsValue(Object value) { return delegate.containsValue(value); }
	@Override public V get(Object key) { return orDefault(delegate.get(key)); }
	@Override public V apply(K key) { return get(key); }
	@Override public V getOrDefault(Object key, V fallback) { return delegate.getOrDefault(key, fallback); }
	@Override public V put(K key, V value) { return orDefault(delegate.put(key, value)); }
	@Override public V putIfAbsent(K key, V value) { return orDefault(delegate.putIfAbsent(key, value)); }
	@Override public void putAll(Map<? extends K, ? extends V> m) { delegate.putAll(m); }
	@Override public V remove(Object key) { return orDefault(delegate.remove(key)); }
	@Override public boolean remove(Object key, Object value) { return delegate.remove(key, value); }
	@Override public V replace(K key, V value) { return orDefault(delegate.replace(key, value)); }
	@Override public boolean replace(K key, V oldValue, V newValue) { return delegate.replace(key, oldValue, newValue); }
	@Override public void replaceAll(BiFunction<? super K, ? super V, ? extends V> f) { delegate.replaceAll(f); }
	@Override public void forEach(BiConsumer<? super K, ? super V> action) { delegate.forEach(action); }
	@Override public void clear() { delegate.clear(); }
	@Override public int hashCode() { return delegate.hashCode(); }
	@Override public boolean equals(Object o) { return o == this || delegate.equals(o); }
	@Override public String toString() { return delegate.toString(); }

	@Override
	public V computeIfAbsent(K key, Function<? super K, ? extends V> factory) {
		Objects.requireNonNull(factory);
		V value = delegate.get(key);
		return value != null ? value : delegate.computeIfAbsent(key, factory);
	}

	@Override
	public V computeIfAbsent(K key, Object2ObjectFunction<? super K, ? extends V> factory) {
		Objects.requireNonNull(factory);
		V value = delegate.get(key);
		if (value != null) {
			return value;
		}
		return orDefault(delegate.computeIfAbsent(key, k -> factory.containsKey(k) ? factory.get(k) : null));
	}

	@Override
	public V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> f) {
		return orDefault(delegate.computeIfPresent(key, f));
	}

	@Override
	public V compute(K key, BiFunction<? super K, ? super V, ? extends V> f) {
		return orDefault(delegate.compute(key, f));
	}

	@Override
	public V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> f) {
		return orDefault(delegate.merge(key, value, f));
	}

	@Override
	public ObjectSet<K> keySet() {
		return new AbstractObjectSet<>() {
			@Override public int size() { return delegate.size(); }
			@Override public boolean contains(Object key) { return delegate.containsKey(key); }
			@Override public boolean remove(Object key) { return delegate.remove(key) != null; }
			@Override public void clear() { delegate.clear(); }
			@Override public ObjectIterator<K> iterator() { return ObjectIterators.asObjectIterator(delegate.keySet().iterator()); }
		};
	}

	@Override
	public ObjectCollection<V> values() {
		return new AbstractObjectCollection<>() {
			@Override public int size() { return delegate.size(); }
			@Override public boolean contains(Object value) { return delegate.containsValue(value); }
			@Override public boolean remove(Object value) { return delegate.values().remove(value); }
			@Override public void clear() { delegate.clear(); }
			@Override public ObjectIterator<V> iterator() { return ObjectIterators.asObjectIterator(delegate.values().iterator()); }
		};
	}

	@Override
	public ObjectSet<Entry<K, V>> object2ObjectEntrySet() {
		return new AbstractObject2ObjectMap.BasicEntrySet<>(this) {
			@Override
			public ObjectIterator<Entry<K, V>> iterator() {
				Iterator<Map.Entry<K, V>> entries = delegate.entrySet().iterator();
				return ObjectIterators.asObjectIterator(Iterators.transform(entries, EntryView::new));
			}
		};
	}

	private static final class EntryView<K, V> extends ForwardingMapEntry<K, V> implements Entry<K, V> {
		private final Map.Entry<K, V> entry;

		EntryView(Map.Entry<K, V> entry) {
			this.entry = entry;
		}

		@Override protected Map.Entry<K, V> delegate() { return entry; }
	}
}
