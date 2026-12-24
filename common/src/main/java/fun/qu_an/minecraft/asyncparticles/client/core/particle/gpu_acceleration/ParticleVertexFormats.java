package fun.qu_an.minecraft.asyncparticles.client.core.particle.gpu_acceleration;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

public class ParticleVertexFormats {
	public static final VertexFormatElement IDENTITY_COLOR = new VertexFormatElement(0, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.GENERIC, 4);
	public static final VertexFormatElement IDENTITY_UV2 = new VertexFormatElement(2, VertexFormatElement.Type.INT, VertexFormatElement.Usage.UV, 2);
	public static final VertexFormat RAW_PARTICLE = new VertexFormat(rawParticleBuilder().build());

	public static ImmutableMap.Builder<String, VertexFormatElement> rawParticleBuilder() {
		return ImmutableMap.<String, VertexFormatElement>builder()
			.put("oPosition", DefaultVertexFormat.ELEMENT_POSITION)
			.put("Position", DefaultVertexFormat.ELEMENT_POSITION)
			.put("Sizes", DefaultVertexFormat.ELEMENT_UV0)
			.put("UVMin", DefaultVertexFormat.ELEMENT_UV0)
			.put("UVMax", DefaultVertexFormat.ELEMENT_UV0)
			.put("oColor", DefaultVertexFormat.ELEMENT_COLOR)
			.put("Color", DefaultVertexFormat.ELEMENT_COLOR)
			.put("Rolls", DefaultVertexFormat.ELEMENT_UV0)
			.put("Light", DefaultVertexFormat.ELEMENT_UV2);
	}

	public static final VertexFormat IDENTITY_PARTICLE = new VertexFormat(ImmutableMap.of(
		"Position", DefaultVertexFormat.ELEMENT_POSITION,
		"UV0", DefaultVertexFormat.ELEMENT_UV0,
		"Color", IDENTITY_COLOR,
		"UV2", IDENTITY_UV2));
}
