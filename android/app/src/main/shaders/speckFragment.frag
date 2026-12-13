#version 300 es
// Kindle.metal's speckFragment, in GLSL ES 3.00 (Kindle.glsl says how the port follows Metal): a soft round point,
// added onto the frame (KindleRenderer.kt blends it so).
precision highp float;
precision highp int;

in vec3 color;
out vec4 fragColor;

void main() {
    float r = clamp(1.0 - length(gl_PointCoord - 0.5) * 2.0, 0.0, 1.0);
    fragColor = vec4(color * r * r, 0.0);
}
