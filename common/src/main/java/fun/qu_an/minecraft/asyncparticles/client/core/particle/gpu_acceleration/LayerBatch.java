package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import it.unimi.dsi.fastutil.Hash;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

public class LayerBatch {
	// Vanilla layers use identity. Custom keys can be value records.
	public static final Hash.Strategy<Object> KEY_STRATEGY = new Hash.Strategy<>() {
		@Override
		public int hashCode(Object key) {
			return key instanceof ParticleRenderType ? System.identityHashCode(key) : key.hashCode();
		}

		@Override
		public boolean equals(Object a, Object b) {
			return a == b || a != null && !(a instanceof ParticleRenderType) && a.equals(b);
		}
	};

	public final IParticleBatchKey key;
	public final @Nullable ExtraData extraData;
	public int tickOffset;    // particle index in source buffer
	public int tickCount;
	public int appendOffset;  // particle index in append region (relative to capacity)
	public int appendCount;
	public int targetOffset;

	public LayerBatch(IParticleBatchKey key) {
		this.key = key;
		this.extraData = key.createExtraData();
	}

	public Vec3 positionOrigin(Vec3 cameraPos) {
		return extraData == null ? cameraPos : extraData.origin;
	}

	public abstract static class ExtraData {
		public final Vec3 origin;
		public final int size;

		protected ExtraData(Vec3 origin, int size) {
			this.origin = origin;
			this.size = size;
		}

		public abstract void extract(TextureSheetParticle particle, long address);
	}

	public int count() {
		return tickCount + appendCount;
	}

	public static LayerBatch find(Collection<LayerBatch> batches, IParticleBatchKey key) {
		for (LayerBatch batch : batches) {
			if (KEY_STRATEGY.equals(batch.key, key)) {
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
