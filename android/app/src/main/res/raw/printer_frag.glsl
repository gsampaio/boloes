#version 300 es
precision highp float;
precision highp sampler2DShadow;

uniform sampler2D uImage;
uniform sampler2DShadow uShadow;
uniform sampler2D uGrain;
uniform mat4 uLight;
uniform vec3 uEye;
uniform vec4 uSun;
uniform vec4 uColor;
uniform vec3 uMaterial; // roughness, metalness, grain
uniform float uExposure;
uniform float uSlot;
uniform int uKind;

in vec3 world;
in vec3 normal;
in vec2 uv;
in float shade;
out vec4 color;

const float PI = 3.14159265;
const int LABEL = 1, PLAIN = 2, FLOOR = 3, CONTACT = 4;
const int PAPER = 5, SLIP = 6, COIN = 7, GLASS = 8;

// Android Canvas bitmaps and the default EGL surface are both sRGB-encoded.
// Lighting, exposure, reflections and the curl's shade use linear light.
vec3 linearRgb(vec3 c) {
    return mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, lessThanEqual(c, vec3(0.04045)));
}

vec3 srgb(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, c * 12.92, lessThanEqual(c, vec3(0.0031308)));
}

float gauss(float x) {
    float a = abs(x), t = 1.0 / (1.0 + 0.47047 * a);
    return sign(x) * (1.0 - (0.3480242 * t - 0.0958798 * t * t + 0.7478556 * t * t * t) * exp(-a * a));
}

float softbox(vec3 d, vec3 center, vec3 u, vec3 v, vec2 halfSize, float blur) {
    float facing = dot(d, normalize(center));
    if (facing <= 0.0) return 0.0;
    float reach = length(center);
    vec2 p = vec2(dot(d, u), dot(d, v)) / max(facing, 0.2) * reach;
    float s = max(blur * reach, 0.05);
    vec2 hi = (p + halfSize) / s, lo = (p - halfSize) / s;
    return 0.25 * (gauss(hi.x) - gauss(lo.x)) * (gauss(hi.y) - gauss(lo.y)) * smoothstep(0.0, 0.35, facing);
}

float studio(vec3 d, float blur) {
    vec3 x = vec3(1, 0, 0), y = vec3(0, 1, 0), z = vec3(0, 0, 1);
    return 0.3 + 8.0 * softbox(d, vec3(0, 11, 1), x, z, vec2(4.5, 3), blur)
               + 5.0 * softbox(d, vec3(-11, 5, 3), y, z, vec2(4, 2), blur)
               + 7.0 * softbox(d, vec3(11, 3, 5), y, z, vec2(5, 0.75), blur)
               + 3.0 * softbox(d, vec3(0, 8, 11.5), x, y, vec2(5, 0.35), blur);
}

float sunlight(vec3 n) {
    // GL depth and both UV coordinates map from [-1, 1] to [0, 1].
    vec3 p = (uLight * vec4(world + n * 0.03, 1)).xyz * 0.5 + 0.5;
    vec2 margin = min(p.xy, 1.0 - p.xy);
    float inside = smoothstep(0.0, 0.18, min(margin.x, margin.y));
    if (inside <= 0.0 || p.z >= 1.0) return 1.0;
    float lit = 0.0;
    float turn = fract(sin(dot(world.xz + world.y, vec2(127.1, 311.7))) * 43758.5453) * 6.2832;
    for (int i = 0; i < 16; i++) {
        float a = float(i) * 2.39996 + turn;
        float radius = sqrt((float(i) + 0.5) / 16.0) * 0.0065;
        lit += texture(uShadow, vec3(p.xy + vec2(cos(a), sin(a)) * radius, p.z - 0.0012));
    }
    return mix(1.0, lit / 16.0, inside);
}

vec3 filmic(vec3 c) {
    const mat3 toFilm = mat3(vec3(0.59719, 0.07600, 0.02840), vec3(0.35458, 0.90834, 0.13383), vec3(0.04823, 0.01566, 0.83777));
    const mat3 toRgb = mat3(vec3(1.60475, -0.10208, -0.00327), vec3(-0.53108, 1.10813, -0.07276), vec3(-0.07367, -0.00605, 1.07602));
    c = toFilm * (c * uExposure / 0.6);
    c = (c * (c + 0.0245786) - 0.000090537) / (c * (0.983729 * c + 0.4329510) + 0.238081);
    return clamp(toRgb * c, 0.0, 1.0);
}

vec3 lightMaterial(vec3 albedo, float rough, float metal, vec3 n, vec3 v) {
    vec3 l = uSun.xyz, h = normalize(v + l);
    float nv = max(dot(n, v), 0.001), nl = max(dot(n, l), 0.0);
    float nh = clamp(dot(n, h), 0.0, 1.0), vh = clamp(dot(v, h), 0.0, 1.0);
    vec3 f0 = mix(vec3(0.04), albedo, metal), diffuse = albedo * (1.0 - metal);
    float a = rough * rough, a2 = a * a;
    float d = a2 / (PI * pow(nh * nh * (a2 - 1.0) + 1.0, 2.0));
    float k = pow(rough + 1.0, 2.0) / 8.0;
    float g = 1.0 / (4.0 * (nl * (1.0 - k) + k) * (nv * (1.0 - k) + k));
    vec3 f = f0 + (1.0 - f0) * pow(1.0 - vh, 5.0);
    vec3 direct = (diffuse / PI + d * g * f) * nl * uSun.w;
    if (nl > 0.0) direct *= sunlight(n);
    vec4 r = rough * vec4(-1, -0.0275, -0.572, 0.022) + vec4(1, 0.0425, 1.04, -0.04);
    float a004 = min(r.x * r.x, exp2(-9.28 * nv)) * r.x + r.y;
    vec2 ab = vec2(-1.04, 1.04) * a004 + r.zw;
    vec3 ambient = diffuse * studio(n, 0.75) + studio(reflect(-v, n), a * 0.85 + 0.02) * (f0 * ab.x + ab.y);
    return direct + ambient;
}

void main() {
    vec3 v = normalize(uEye - world), n = normalize(normal);
    vec2 dx = dFdx(uv), dy = dFdy(uv);
    vec3 px = dFdx(world), py = dFdy(world);
    if (dot(n, v) < 0.0) n = -n;

    if (uKind == LABEL) {
        color = texture(uImage, uv) * uColor.a;
        return;
    }
    if (uKind == PLAIN) {
        color = vec4(uColor.rgb * uColor.a, uColor.a);
        return;
    }
    if (uKind == FLOOR || uKind == CONTACT) {
        vec2 q = max(abs(uv - 0.5) * 2.0 - vec2(0.44, 0.36), 0.0);
        float darkness = uKind == FLOOR ? 1.0 - sunlight(vec3(0, 1, 0)) : 1.0 - smoothstep(0.0, 0.42, length(q));
        color = vec4(0, 0, 0, 1.0 - pow(1.0 - uColor.a * darkness, 1.0 / 2.2));
        return;
    }
    if (uKind == PAPER) {
        vec4 t = texture(uImage, uv);
        if (t.a < 0.5) discard;
        vec3 paper = dot(normal, v) > 0.0 ? t.rgb / t.a : uColor.rgb;
        color = vec4(srgb(linearRgb(paper) * shade), 1.0);
        return;
    }
    if (uKind == SLIP) {
        if (world.z < uSlot) discard;
        color = vec4(texture(uImage, uv).rgb, 1.0);
        return;
    }
    if (uKind == GLASS) {
        vec3 image = linearRgb(texture(uImage, uv).rgb) + 0.012 * studio(reflect(-v, n), 0.05);
        color = vec4(srgb(image), 1.0);
        return;
    }
    vec3 albedo = linearRgb(uColor.rgb);
    float metal = uMaterial.y;
    if (uKind == COIN && uv.x >= 0.0) {
        albedo = linearRgb(texture(uImage, uv).rgb);
        metal = 0.55;
    }
    if (uMaterial.z > 0.0) {
        float height = texture(uGrain, uv).r;
        float hx = texture(uGrain, uv + dx).r - height;
        float hy = texture(uGrain, uv + dy).r - height;
        vec3 r1 = cross(py, n), r2 = cross(n, px);
        float det = dot(px, r1);
        vec3 slope = sign(det) * (hx * r1 + hy * r2) * uMaterial.z * length(px);
        n = normalize(abs(det) * n - slope);
    }
    color = vec4(srgb(filmic(lightMaterial(albedo, uMaterial.x, metal, n, v))), 1.0);
}
