#version 300 es
// Kindle.metal's kindleVertex, in GLSL ES 3.00 (Kindle.glsl says how the port follows Metal): one triangle over the
// whole drawable, which kindleFragment fills.
precision highp float;
precision highp int;

void main() {
    int vid = gl_VertexID;
    vec2 p = vec2(float((vid << 1) & 2), float(vid & 2));
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
