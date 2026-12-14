package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.HashCommon;

final class HashTableCapacity {
	static final int MAX_BUCKET_COUNT = 1 << 30;

	private HashTableCapacity() {
	}

	static int forExpectedSize(int expectCapacity) {
		if (expectCapacity < 0) {
			throw new IllegalArgumentException("Expected number of mappings must be non-negative: " + expectCapacity);
		}
		int buckets = HashCommon.nextPowerOfTwo(Math.min(MAX_BUCKET_COUNT, Math.max(expectCapacity, 4)));
		// The next power of two either fits at 3/4 load or needs one doubling.
		if (buckets < MAX_BUCKET_COUNT && expectCapacity > (buckets >>> 2) * 3) {
			buckets <<= 1;
		}
		return buckets;
	}
}
