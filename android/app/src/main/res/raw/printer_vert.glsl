#version 300 es
precision highp float;

layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in mat4 aInstance;

uniform mat4 uView;
uniform mat4 uModel;
uniform bool uInstanced;

out vec3 world;
out vec3 normal;
out vec2 uv;
out float shade;

void main() {
    mat4 model = uInstanced ? aInstance : uModel;
    vec4 p = model * vec4(aPosition.xyz, 1.0);
    world = p.xyz;
    normal = mat3(model) * aNormal;
    uv = aUv;
    shade = aPosition.w;
    gl_Position = uView * p;
}
