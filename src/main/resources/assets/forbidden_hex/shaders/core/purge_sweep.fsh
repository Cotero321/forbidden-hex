#version 150

// II15 净域术：耀墨净化扫环。顶点复用 umbralib:energy。耀 0xFFE07A 为亮墨，三个模式全部加色。
// 模式（材质 forbidden_hex_PurgeMode）：
//   0 扫环：水平方片，几何半宽 = 当前扫过半径；0.9 处亮环 + 外缘拖光 + 24 道细芒刻。
//   1 净面：水平方片，几何半宽 = 法术半径；内亮外淡的填充 + 缓转的 8 重光纹，淡出写在顶点 alpha。
//   2 金尘：面向相机方片；暖白核 + 金色光晕 + 4 道细芒。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_PurgeMode;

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

float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(1.0, 0.97, 0.86);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_PurgeMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float d = abs(r - 0.9) / 0.035;
        float ring = exp(-d * d);
        // 内侧拖光：扫过之处留一道渐弱余辉。
        float trail = smoothstep(0.45, 0.9, r) * (1.0 - smoothstep(0.9, 0.93, r)) * 0.35;
        // 24 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 24.0 + t * 0.05);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 24.0;
        float ticks = forbidden_hex_stroke(abs(k - 0.5), 0.06, aw)
                * smoothstep(0.72, 0.8, r) * (1.0 - smoothstep(0.86, 0.9, r));
        float sparkle = smoothstep(0.7, 0.95, forbidden_hex_noise(p * 18.0 + vec2(t * 1.5, 0.0))) * ring;
        rgb = mix(ink, hot, clamp(ring * 0.7 + sparkle, 0.0, 1.0));
        alpha = tint.a * clamp(ring + trail + ticks * 0.5 + sparkle * 0.5, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else if (mode == 1) {
        // 8 为整数：光纹在 ±π 处连续。
        float rays = 0.5 + 0.5 * cos(ang * 8.0 + t * 0.3 + r * 3.0);
        float fill = (0.35 + 0.25 * rays) * (1.0 - smoothstep(0.55, 0.98, r));
        float center = exp(-r * r * 6.0) * 0.35;
        float rim = forbidden_hex_stroke(abs(r - 0.94), 0.012, px) * 0.5;
        rgb = mix(ink, hot, clamp(center + rays * 0.15, 0.0, 1.0));
        alpha = tint.a * clamp(fill * 0.5 + center + rim, 0.0, 1.0) * (1.0 - smoothstep(0.97, 1.0, r)) * GlowStrength;
    } else {
        float core = exp(-r * r * 26.0);
        float halo = exp(-r * r * 6.0) * 0.4;
        float rays = (exp(-abs(p.x) * 45.0) * exp(-abs(p.y) * 4.5) + exp(-abs(p.y) * 45.0) * exp(-abs(p.x) * 4.5)) * 0.55;
        rgb = mix(ink, hot, core);
        alpha = tint.a * clamp(core + halo + rays, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}