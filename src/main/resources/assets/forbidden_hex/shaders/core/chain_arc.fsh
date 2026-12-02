#version 150

// II05 连锁闪电：飓墨电弧。顶点复用 umbralib:energy。全部加色。
// 模式（材质 forbidden_hex_ArcMode）：
//   0 电弧：面向相机条带，U = 沿线米数，V = 横向 0..1；白热细芯 + 墨色辉光 + 沿线游走的亮珠与闪烁。
//   1 落点闪：面向相机方片，UV 0..1；中心核闪 + 6 道星芒 + 外环 0.85 + 放射火花。
//   2 出手光晕：面向相机方片；柔光球 + 5 道细碎电纹。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_ArcMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;

float forbidden_hex_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float forbidden_hex_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = forbidden_hex_hash(i);
    float b = forbidden_hex_hash(i + vec2(1.0, 0.0));
    float c = forbidden_hex_hash(i + vec2(0.0, 1.0));
    float d = forbidden_hex_hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    // 导数对连续坐标求，且在任何分支与丢弃之前。
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 base = tint.rgb;
    vec3 hot = vec3(0.92, 0.98, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_ArcMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float across = clamp(abs(uv.y - 0.5) * 2.0, 0.0, 1.0);
        float aw = 4.0 * footprint.y;
        float core = 1.0 - smoothstep(0.14, 0.14 + aw, across);
        float glow = exp(-across * across * 6.0) * 0.6;
        float flicker = 0.7 + 0.3 * forbidden_hex_noise(vec2(uv.x * 3.0 - t * 30.0, t * 12.0));
        float bead = smoothstep(0.72, 0.95, forbidden_hex_noise(vec2(uv.x * 6.0 - t * 40.0, 3.0)));
        float edgeFade = 1.0 - smoothstep(0.9, 1.0, across);
        rgb = mix(base, hot, clamp(core * 0.85 + bead * 0.3, 0.0, 1.0));
        alpha = tint.a * clamp(core + glow + bead * glow, 0.0, 1.0) * flicker * edgeFade * GlowStrength;
    } else if (mode == 1) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float ang = atan(p.y, p.x);
        float flare = exp(-r * r * 14.0);
        float rays = pow(abs(cos(ang * 3.0)), 16.0) * exp(-r * 2.5)
                * (0.7 + 0.3 * forbidden_hex_noise(dir * 3.0 + vec2(t * 8.0, 0.0)));
        float ring = 1.0 - smoothstep(0.035, 0.035 + px, abs(r - 0.85));
        float sparks = smoothstep(0.82, 0.95, forbidden_hex_noise(dir * 5.0 + vec2(r * 8.0 - t * 6.0, 0.0)))
                * smoothstep(0.2, 0.5, r) * (1.0 - smoothstep(0.8, 0.95, r));
        rgb = mix(base, hot, clamp(flare * 1.2 + rays * 0.6, 0.0, 1.0));
        alpha = tint.a * clamp(flare + rays * 0.8 + ring * 0.7 + sparks * 0.6, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float halo = exp(-r * r * 5.0);
        // 5 为整数：fract 后在 ±π 处连续；扰动取自连续的 p。
        float k = fract(ang / forbidden_hex_TAU * 5.0 + 0.35 * forbidden_hex_noise(p * 3.0 + vec2(t * 2.0, 0.0)));
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 5.0;
        float flick = 0.5 + 0.5 * forbidden_hex_noise(vec2(t * 20.0, r * 3.0));
        float filaments = (1.0 - smoothstep(0.04, 0.04 + aw, abs(k - 0.5)))
                * smoothstep(0.15, 0.3, r) * (1.0 - smoothstep(0.55, 0.85, r)) * flick;
        rgb = mix(base, hot, halo * 0.6);
        alpha = tint.a * clamp(halo * 0.8 + filaments * 0.6, 0.0, 1.0)
                * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}