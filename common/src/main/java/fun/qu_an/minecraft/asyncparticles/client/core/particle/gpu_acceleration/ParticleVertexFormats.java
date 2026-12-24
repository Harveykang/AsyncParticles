package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import java.util.List;

public class ParticleVertexFormats {
	public static final VertexFormatElement IDENTITY_COLOR = new VertexFormatElement(1, 0, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.GENERIC, 4);
	public static final VertexFormatElement IDENTITY_UV2 = new VertexFormatElement(4, 0, VertexFormatElement.Type.INT, VertexFormatElement.Usage.UV, 2);
	public static final VertexFormat RAW_PARTICLE = rawParticleBuilder().build();

	public static VertexFormat.Builder rawParticleBuilder() {
		return VertexFormat.builder()
			.add("oPosition", VertexFormatElement.POSITION)
			.add("Position", VertexFormatElement.POSITION)
			.add("Sizes", VertexFormatElement.UV0)
			.add("UVMin", VertexFormatElement.UV0)
			.add("UVMax", VertexFormatElement.UV0)
			.add("oColor", VertexFormatElement.COLOR)
			.add("Color", VertexFormatElement.COLOR)
			.add("Rolls", VertexFormatElement.UV0)
			.add("Light", VertexFormatElement.UV2);
	}

	public static final VertexFormat IDENTITY_PARTICLE = VertexFormat.builder()
		.add("Position", VertexFormatElement.POSITION)
		.add("UV0", VertexFormatElement.UV0)
		.add("Color", IDENTITY_COLOR)
		.add("UV2", IDENTITY_UV2)
		.build();

	public static void glBindAttr(VertexFormat format) {
		int vertexSize = format.getVertexSize();
		List<VertexFormatElement> elements = format.getElements();
		// Vanilla looks up offsets by element ID, but our inputs reuse elements.
		for (int i = 0, offset = 0; i < elements.size(); i++) {
			VertexFormatElement element = elements.get(i);
			GlStateManager._enableVertexAttribArray(i);
			element.setupBufferState(i, offset, vertexSize);
			offset += element.byteSize();
		}
	}
}
