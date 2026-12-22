package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import net.minecraft.client.particle.SingleQuadParticle;

import java.util.Map;

public record ParticleLayout(int totalCount, Map<IParticleRenderKey, Slice> slices, int maxCount) {
	public ParticleLayout(int totalCount, Map<IParticleRenderKey, Slice> slices) {
		this(totalCount, slices, maxCount(slices));
	}

	public static ParticleLayout of(int totalCount, Map<IParticleRenderKey, Slice> slices) {
		return new ParticleLayout(totalCount, slices);
	}

	public int totalVertexCount() {
		return totalCount * 4;
	}

	public int totalIndexCount() {
		return totalCount * 6;
	}

	public int maxIndexCount() {
		return maxCount * 6;
	}

	private static int maxCount(Map<IParticleRenderKey, Slice> slices) {
		int max = 0;
		for (Slice slice : slices.values()) {
			max = Math.max(max, slice.count());
		}
		return max;
	}

	public record Slice(SingleQuadParticle.Layer layer, int baseCount, int count) {
		public int vertexOffset() {
			return baseCount * 4;
		}

		public int vertexCount() {
			return count * 4;
		}

		public int indexCount() {
			return count * 6;
		}

		public int indexOffset() {
			return baseCount * 6;
		}
	}
}
