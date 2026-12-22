#version 330

//.add("oPosition", VertexFormatElement.POSITION)
//		.add("Position", VertexFormatElement.POSITION)
//		.add("Sizes", VertexFormatElement.UV0)
//		.add("UVMin", VertexFormatElement.UV0)
//		.add("UVMax", VertexFormatElement.UV0)
//		.add("oColor", VertexFormatElement.COLOR)
//		.add("Color", VertexFormatElement.COLOR)
//		.add("Rolls", VertexFormatElement.UV0)
//		.add("Light", VertexFormatElement.UV2)
in vec3 oPosition;
in vec3 Position;
in vec2 Sizes;
in vec2 UVMin;
in vec2 UVMax;
in vec4 oColor;
in vec4 Color;
in vec2 Rolls;
in ivec2 Light; // Light.y carries the packed Iris particle ID when enabled.
#ifdef IMM_PTL_CLIPPING
in vec3 ImmPtl_BBCenter;
uniform vec4 ImmPtl_PortalPlane;
#endif

//#if defined(GL_ARB_uniform_buffer_object) || __VERSION__ >= 140
//layout(std140) uniform FrameInfo {
//float PartialTick;
//vec3 CameraLeft;
//vec3 CameraUp;
//vec3 CameraOffset;
//};
//#else
uniform float PartialTick;
uniform vec3 CameraLeft;
uniform vec3 CameraUp;
uniform vec3 CameraOffset;
//#endif

out vec3 Position_0;
out vec2 UV0_0;
out vec4 Color_0;
out ivec2 UV2_0;

out vec3 Position_1;
out vec2 UV0_1;
out vec4 Color_1;
out ivec2 UV2_1;

out vec3 Position_2;
out vec2 UV0_2;
out vec4 Color_2;
out ivec2 UV2_2;

out vec3 Position_3;
out vec2 UV0_3;
out vec4 Color_3;
out ivec2 UV2_3;

// geom shader may be slower but more testing needed
void main() {
#ifdef ASYNCPARTICLES_GL_ON_ES
    // SFPEW requires a position even with rasterizer discard enabled.
    gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
#endif
    vec3 pos = mix(oPosition, Position, PartialTick);
    float nroll = -mix(Rolls.x, Rolls.y, PartialTick);
    float size = mix(Sizes.x, Sizes.y, PartialTick);
#ifdef IMM_PTL_CLIPPING
    vec3 center = ImmPtl_BBCenter + (pos - Position);
    if (dot(ImmPtl_PortalPlane.xyz, center) + ImmPtl_PortalPlane.w <= 0.0) {
        size = 0.0;
    }
#endif
    pos += CameraOffset;
    vec4 color = mix(oColor, Color, PartialTick);

    // code from flerovium but on gpu
    // these code were under LGPL before merged into Sodium, safe to use.
    // Author: MoePus
    // Link: https://github.com/MoePus/Flerovium/blob/e7e43403191613c77b0beded2f12136897c5041c/src/main/java/com/moepus/flerovium/mixins/Particle/SingleQuadParticleMixin.java#L89
    // Lisence: https://github.com/MoePus/Flerovium/blob/e7e43403191613c77b0beded2f12136897c5041c/LICENSE
    float ss = sin(nroll) * size;
    float cs = cos(nroll) * size;
    float a = cs - ss;
    float b = cs + ss;
    vec3 c = a * CameraLeft + b * CameraUp;// (left + up) * size
    vec3 d = b * CameraLeft - a * CameraUp;// (left - up) * size

    Position_0 = pos - c;// left bottom
    UV0_0 = UVMax; // maxU, maxV
    Color_0 = color;
    UV2_0 = Light;

    Position_1 = pos - d;// left top
    UV0_1 = vec2(UVMax.x, UVMin.y); // maxU, minV
    Color_1 = color;
    UV2_1 = Light;

    Position_2 = pos + c;// right top
    UV0_2 = UVMin; // minU, minV
    Color_2 = color;
    UV2_2 = Light;

    Position_3 = pos + d;// right bottom
    UV0_3 = vec2(UVMin.x, UVMax.y); // minU, maxV
    Color_3 = color;
    UV2_3 = Light;
}
