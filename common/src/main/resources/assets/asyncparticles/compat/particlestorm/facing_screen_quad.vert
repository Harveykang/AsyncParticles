#version 150

in vec3 oPosition;
in vec3 Position;
in vec2 Sizes;
in vec2 UVMin;
in vec2 UVMax;
in vec4 oColor;
in vec4 Color;
in vec2 Rolls;
in ivec2 Light;
in vec4 Rotations; // Previous XY, current XY
in vec4 Facing;
in int FacingMode;
#ifdef IMM_PTL_CLIPPING
in vec3 ImmPtl_BBCenter;
uniform vec4 ImmPtl_PortalPlane;
#endif

uniform float PartialTick;
uniform vec3 CameraOffset;
uniform vec3 CameraLeft;
uniform vec3 CameraUp;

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

void main() {
#ifdef ASYNCPARTICLES_GL_ON_ES
    // SFPEW requires a position even with rasterizer discard enabled.
    gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
#endif
    vec3 pos = mix(oPosition, Position, PartialTick);
    vec2 uvMin = UVMin;
    vec2 uvMax = UVMax;
    // Adapted from gl_particle_transformfeedback.vert for rectangular Size and one tick color.
    // Original algorithm: MoePus / Flerovium, under LGPL before its merge into Sodium.
    // https://github.com/MoePus/Flerovium/blob/e7e43403191613c77b0beded2f12136897c5041c/src/main/java/com/moepus/flerovium/mixins/Particle/SingleQuadParticleMixin.java#L89
    // https://github.com/MoePus/Flerovium/blob/e7e43403191613c77b0beded2f12136897c5041c/LICENSE
    vec2 size = Sizes;
#ifdef IMM_PTL_CLIPPING
    vec3 center = ImmPtl_BBCenter + (pos - Position);
    if (dot(ImmPtl_PortalPlane.xyz, center) + ImmPtl_PortalPlane.w <= 0.0) {
        size = vec2(0.0);
    }
#endif
    pos += CameraOffset;
    // In 1.20.1 CameraLeft is the rotated +X axis, so use ParticleStorm's positive Z roll.
    float roll = mix(Rolls.x, Rolls.y, PartialTick);
    float s = sin(roll);
    float cs = cos(roll);
    vec3 right = -(CameraLeft * cs + CameraUp * s) * size.x;
    vec3 up = (-CameraLeft * s + CameraUp * cs) * size.y;

    if (dot(cross(right, up), pos) > 0.0) {
        right = -right;
        float u = uvMin.x;
        uvMin.x = uvMax.x;
        uvMax.x = u;
    }
    vec3 c = up - right;
    vec3 d = -up - right;

    Position_0 = pos - c;// left bottom
    UV0_0 = uvMax; // maxU, maxV
    Color_0 = Color;
    UV2_0 = Light;

    Position_1 = pos - d;// left top
    UV0_1 = vec2(uvMax.x, uvMin.y); // maxU, minV
    Color_1 = Color;
    UV2_1 = Light;

    Position_2 = pos + c;// right top
    UV0_2 = uvMin; // minU, minV
    Color_2 = Color;
    UV2_2 = Light;

    Position_3 = pos + d;// right bottom
    UV0_3 = vec2(uvMin.x, uvMax.y); // minU, maxV
    Color_3 = Color;
    UV2_3 = Light;
}
