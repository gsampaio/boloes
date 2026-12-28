#include <metal_stdlib>
using namespace metal;

// Mirrors of the Swift structs in PrinterRenderer.swift.
struct Vertex { float4 position; float4 normal; float4 uv; };          // position.w: baked shade
struct Frame {
    float4x4 view;
    float4x4 light;
    float4 eye;
    float4 sun;         // direction, intensity
    float4 desk;        // background, sRGB
    float4 glow;        // light pool behind the printer, sRGB
    float4 settings;    // exposure, front z for clipping the slip
};
struct Object { float4x4 model; float4 color; float4 material; };      // roughness, metalness, bump, kind

enum Kind { kLit = 0, kPrint = 1, kPlain = 2, kFloor = 3, kContact = 4, kPaper = 5, kSlip = 6, kCoin = 7, kGlass = 8 };

struct Varying {
    float4 position [[position]];
    float3 world;
    float3 normal;
    float2 uv;
    float shade;
    float4 color [[flat]];
    float4 material [[flat]];
};

vertex Varying printerVertex(uint vid [[vertex_id]], uint iid [[instance_id]],
                             const device Vertex *vertices [[buffer(0)]],
                             const device Object *objects [[buffer(1)]],
                             constant Frame &frame [[buffer(2)]]) {
    Vertex v = vertices[vid];
    Object o = objects[iid];
    float4 world = o.model * float4(v.position.xyz, 1);
    Varying out;
    out.position = frame.view * world;
    out.world = world.xyz;
    out.normal = (o.model * float4(v.normal.xyz, 0)).xyz;
    out.uv = v.uv.xy;
    out.shade = v.position.w;
    out.color = o.color;
    out.material = o.material;
    return out;
}

vertex float4 shadowVertex(uint vid [[vertex_id]], uint iid [[instance_id]],
                           const device Vertex *vertices [[buffer(0)]],
                           const device Object *objects [[buffer(1)]],
                           constant Frame &frame [[buffer(2)]]) {
    return frame.light * objects[iid].model * float4(vertices[vid].position.xyz, 1);
}

struct Backdrop { float4 position [[position]]; float2 uv; };

vertex Backdrop backdropVertex(uint vid [[vertex_id]]) {
    float2 p = float2((vid << 1) & 2, vid & 2);
    return { float4(p * 2 - 1, 1, 1), float2(p.x, 1 - p.y) };
}

static float3 linear(float3 c) { return select(pow((c + 0.055) / 1.055, 2.4), c / 12.92, c <= 0.04045); }

fragment float4 backdropFragment(Backdrop in [[stage_in]], constant Frame &frame [[buffer(2)]]) {
    float k = saturate(length((in.uv - float2(0.5, 0.78)) / float2(1.2, 0.6)) / 0.82);
    float grain = fract(sin(dot(in.position.xy, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    return float4(linear(saturate(mix(frame.glow.rgb, frame.desk.rgb, k) + grain / 255)), 1);
}

// MARK: Light

static float gauss(float x) { // approximation of erf
    float a = abs(x), t = 1 / (1 + 0.47047 * a);
    return sign(x) * (1 - (0.3480242 * t - 0.0958798 * t * t + 0.7478556 * t * t * t) * exp(-a * a));
}

// A softbox seen in direction d, blurred without losing energy.
static float softbox(float3 d, float3 center, float3 u, float3 v, float2 halfSize, float blur) {
    float3 axis = normalize(center);
    float facing = dot(d, axis);
    float reach = length(center);
    float2 p = float2(dot(d, u), dot(d, v)) / max(facing, 0.2) * reach - float2(dot(center - axis * reach, u), dot(center - axis * reach, v));
    float s = max(blur * reach, 0.05);
    float2 hi = (p + halfSize) / s, lo = (p - halfSize) / s;
    return 0.25 * (gauss(hi.x) - gauss(lo.x)) * (gauss(hi.y) - gauss(lo.y)) * smoothstep(0.0, 0.35, facing);
}

static float studio(float3 d, float blur) {
    float3 x = float3(1, 0, 0), y = float3(0, 1, 0), z = float3(0, 0, 1);
    return 0.3 + 8 * softbox(d, float3(0, 11, 1), x, z, float2(4.5, 3), blur)
               + 5 * softbox(d, float3(-11, 5, 3), y, z, float2(4, 2), blur)
               + 7 * softbox(d, float3(11, 3, 5), y, z, float2(5, 0.75), blur)
               + 3 * softbox(d, float3(0, 8, 11.5), x, y, float2(5, 0.35), blur);
}

static float sunlight(float3 world, float3 normal, constant Frame &frame, depth2d<float> shadows) {
    constexpr sampler s(filter::linear, address::clamp_to_edge, compare_func::less_equal);
    float4 p = frame.light * float4(world + normal * 0.03, 1);
    float2 uv = p.xy * float2(0.5, -0.5) + 0.5;
    float2 margin = min(uv, 1 - uv);
    float inside = smoothstep(0.0, 0.18, min(margin.x, margin.y));
    if (inside <= 0 || p.z >= 1) return 1;
    float lit = 0;
    float turn = fract(sin(dot(world.xz + world.y, float2(127.1, 311.7))) * 43758.5453) * 6.2832;
    for (int i = 0; i < 16; i++) {
        float a = i * 2.39996 + turn, r = sqrt((i + 0.5) / 16) * 0.0065;
        lit += shadows.sample_compare(s, uv + float2(cos(a), sin(a)) * r, p.z - 0.0012);
    }
    return mix(1, lit / 16, inside);
}

static float3 filmic(float3 c, float exposure) {
    const float3x3 in = float3x3(float3(0.59719, 0.07600, 0.02840), float3(0.35458, 0.90834, 0.13383), float3(0.04823, 0.01566, 0.83777));
    const float3x3 out = float3x3(float3(1.60475, -0.10208, -0.00327), float3(-0.53108, 1.10813, -0.07276), float3(-0.07367, -0.00605, 1.07602));
    c = in * (c * exposure / 0.6);
    c = (c * (c + 0.0245786) - 0.000090537) / (c * (0.983729 * c + 0.4329510) + 0.238081);
    return saturate(out * c);
}

static float3 shade(float3 albedo, float rough, float metal, float3 n, float3 world, constant Frame &frame, depth2d<float> shadows) {
    float3 v = normalize(frame.eye.xyz - world), l = frame.sun.xyz, h = normalize(v + l);
    float nv = max(dot(n, v), 1e-3), nl = saturate(dot(n, l)), nh = saturate(dot(n, h)), vh = saturate(dot(v, h));
    float3 f0 = mix(float3(0.04), albedo, metal), diffuse = albedo * (1 - metal);
    float a = rough * rough, a2 = a * a;
    float d = a2 / (M_PI_F * pow(nh * nh * (a2 - 1) + 1, 2));
    float k = pow(rough + 1, 2) / 8;
    float g = 1 / (4 * (nl * (1 - k) + k) * (nv * (1 - k) + k));
    float3 f = f0 + (1 - f0) * pow(1 - vh, 5);
    float3 direct = (diffuse / M_PI_F + d * g * f) * nl * frame.sun.w;
    if (nl > 0) direct *= sunlight(world, n, frame, shadows);
    // Karis' fit for the environment term.
    float4 r = rough * float4(-1, -0.0275, -0.572, 0.022) + float4(1, 0.0425, 1.04, -0.04);
    float a004 = min(r.x * r.x, exp2(-9.28 * nv)) * r.x + r.y;
    float2 ab = float2(-1.04, 1.04) * a004 + r.zw;
    float3 ambient = diffuse * studio(n, 0.75) + studio(reflect(-v, n), a * 0.85 + 0.02) * (f0 * ab.x + ab.y);
    return direct + ambient;
}

fragment float4 printerFragment(Varying in [[stage_in]],
                                constant Frame &frame [[buffer(2)]],
                                texture2d<float> image [[texture(0)]],
                                depth2d<float> shadows [[texture(1)]],
                                texture2d<float> grain [[texture(2)]]) {
    constexpr sampler s(filter::linear, mip_filter::linear, max_anisotropy(8), address::clamp_to_edge);
    constexpr sampler tile(filter::linear, mip_filter::linear, address::repeat);
    int kind = int(in.material.w);
    float3 v = normalize(frame.eye.xyz - in.world), n = normalize(in.normal);
    float2 uv = in.uv;
    float2 dx = dfdx(uv), dy = dfdy(uv);
    float3 px = dfdx(in.world), py = dfdy(in.world);
    if (dot(n, v) < 0) n = -n;

    switch (kind) {
    case kPrint: { // ink or light on a transparent label
        float4 t = image.sample(s, uv);
        return float4(t.rgb, t.a) * in.color.a;
    }
    case kPlain: return float4(in.color.rgb * in.color.a, in.color.a);
    case kFloor: return float4(0, 0, 0, in.color.a * (1 - sunlight(in.world, float3(0, 1, 0), frame, shadows)));
    case kContact: { // soft pool of darkness under the body
        float2 p = abs(uv - 0.5) * 2, q = max(p - float2(0.44, 0.36), 0);
        return float4(0, 0, 0, in.color.a * smoothstep(0.42, 0.0, length(q)));
    }
    case kPaper: { // the texture is a loop, see PaperRoll
        constexpr sampler roll(filter::linear, max_anisotropy(8), s_address::clamp_to_edge, t_address::repeat);
        float4 t = image.sample(roll, uv);
        if (t.a < 0.5) discard_fragment();
        // The printed side faces up and forward; the back is blank.
        float3 face = in.normal;
        float3 c = dot(face, v) > 0 ? t.rgb / max(t.a, 0.01) : in.color.rgb;
        return float4(c * in.shade, 1);
    }
    case kSlip:
        if (in.world.z < frame.settings.y) discard_fragment();
        return float4(image.sample(s, uv).rgb, 1);
    case kGlass: { // the display: glowing text behind a faint reflection
        float3 r = reflect(-v, n);
        return float4(image.sample(s, uv).rgb + 0.012 * studio(r, 0.05), 1);
    }
    default: break;
    }

    float3 albedo = in.color.rgb;
    float metal = in.material.y;
    if (kind == kCoin && uv.x >= 0) { albedo = image.sample(s, uv).rgb; metal = 0.55; }
    if (in.material.z > 0) { // moulded plastic grain
        float height = grain.sample(tile, uv).r;
        float hx = grain.sample(tile, uv + dx).r - height, hy = grain.sample(tile, uv + dy).r - height;
        float3 r1 = cross(py, n), r2 = cross(n, px);
        float det = dot(px, r1);
        float3 slope = sign(det) * (hx * r1 + hy * r2) * in.material.z * length(px);
        n = normalize(abs(det) * n - slope);
    }
    return float4(filmic(shade(albedo, in.material.x, metal, n, in.world, frame, shadows), frame.settings.x), 1);
}
