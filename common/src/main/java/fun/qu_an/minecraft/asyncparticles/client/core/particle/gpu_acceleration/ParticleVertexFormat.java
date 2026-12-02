package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.platform.GlStateManager;

import java.util.Arrays;

public class ParticleVertexFormat {
	private final ParticleVertexFormatElement[] elements;
	private final int[] offsets;
	private final int size;

	public ParticleVertexFormat(ParticleVertexFormatElement... elements) {
		this.offsets = new int[elements.length];

		int offset = 0;
		for (int i = 0, l = elements.length; i < l; ++i) {
			this.offsets[i] = offset;
			offset += elements[i].size();
		}

		this.elements = elements;
		size = offset;
	}

	public void glSetupBufferState() {
		for (int i = 0, l = elements.length; i < l; ++i) {
			ParticleVertexFormatElement element = elements[i];
			GlStateManager._enableVertexAttribArray(i);
			element.setupBufferState(getVertexSize(), offsets[i], i);
		}
	}

	public ParticleVertexFormat append(ParticleVertexFormatElement element) {
		ParticleVertexFormatElement[] extended = Arrays.copyOf(elements, elements.length + 1);
		extended[elements.length] = element;
		return new ParticleVertexFormat(extended);
	}

	public int getVertexSize() {
		return size;
	}
}
