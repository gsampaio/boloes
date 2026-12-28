#version 300 es
precision highp float;

uniform vec3 uDesk;
uniform vec3 uGlow;
in vec2 uv;
out vec4 color;
void main() {
    float k = clamp(length((uv - vec2(0.5, 0.78)) / vec2(1.2, 0.6)) / 0.82, 0.0, 1.0);
    float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    color = vec4(mix(uGlow, uDesk, k) + grain / 255.0, 1);
}
