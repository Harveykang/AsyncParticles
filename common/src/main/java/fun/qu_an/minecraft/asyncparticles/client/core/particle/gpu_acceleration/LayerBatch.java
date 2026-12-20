package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import java.util.Collection;

public class LayerBatch {
	public final IParticleBatchKey key;
	public int tickOffset;
	public int tickCount;
	public int appendOffset;
	public int appendCount;
	public int targetOffset;

	public LayerBatch(IParticleBatchKey key) {
		this.key = key;
	}

	public int count() {
		return tickCount + appendCount;
	}

	public static LayerBatch find(Collection<LayerBatch> batches, IParticleBatchKey key) {
		for (LayerBatch batch : batches) {
			if (batch.key.equals(key)) {
				return batch;
			}
		}
		return null;
	}

	public static int totalAppendCount(Collection<LayerBatch> batches) {
		int count = 0;
		for (LayerBatch batch : batches) {
			count += batch.appendCount;
		}
		return count;
	}
}
