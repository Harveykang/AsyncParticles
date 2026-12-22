package fun.qu_an.minecraft.asyncparticles.client.compat.async;

import com.axalotl.async.common.parallelised.fastutil.ConcurrentLongSortedSet;
import com.axalotl.async.common.parallelised.fastutil.Int2ObjectConcurrentHashMap;
import com.axalotl.async.common.parallelised.fastutil.Long2ObjectConcurrentHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;

public final class AsyncCompat {
	public static boolean isConcurrent(Int2ObjectMap<?> map) {
		return map instanceof Int2ObjectConcurrentHashMap<?>;
	}

	public static boolean isConcurrent(Long2ObjectMap<?> map) {
		return map instanceof Long2ObjectConcurrentHashMap<?>;
	}

	public static boolean isConcurrent(LongSortedSet set) {
		return set instanceof ConcurrentLongSortedSet;
	}
}
