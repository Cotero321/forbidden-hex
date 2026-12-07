#version 150

// I10 缚足咒 / I11 短愈术：蔓墨藤缠与生机。顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_VerdantMode）：
//   0 藤条：条带，U = 沿线米数，V = 横向 0..1；双股扭纹树皮、一侧受光、两侧交替小刺。SHADER_ALPHA（非加色）。
//   1 叶片：方片；尖叶形，主脉与侧脉，背光侧压暗。SHADER_ALPHA。
//   2 愈环：水平方片；0.78 主环 + 绕环起伏的细藤 + 12 颗环外芽点 + 内侧淡光，加色。
//   3 愈光点：面向相机方片；白芯 + 5 瓣小花晕，加色。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_VerdantMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;
const float forbidden_hex_PI = 3.1415927;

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
    vec3 hot = vec3(0.92, 1.0, 0.85);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_VerdantMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float v = abs(p.y);
        // 每 1/3 米一格，格中心长一根小刺，刺交替在两侧。
        float seg = uv.x * 3.0;
        float cell = floor(seg);
        float k = seg - cell;
        float sideSign = mod(cell, 2.0) < 0.5 ? 1.0 : -1.0;
        float thorn = max(0.0, 1.0 - abs(k - 0.5) / 0.12) * step(0.0, p.y * sideSign);
        float edge = 0.72 + 0.26 * thorn;
        float body = 1.0 - smoothstep(edge - 0.06, edge + max(px, 0.02), v);
        float twist = fract(uv.x * 6.0 + uv.y * 0.9);
        float groove = 1.0 - smoothstep(0.03, 0.11, abs(twist - 0.5));
        float grain = forbidden_hex_noise(vec2(uv.x * 12.0, uv.y * 3.0));
        float shade = 0.6 + 0.4 * (1.0 - v * v);
        float lit = smoothstep(0.25, 0.9, uv.y);
        vec3 bark = ink * (0.55 + 0.3 * grain) * shade * (1.0 - 0.35 * groove);
        rgb = bark + vec3(0.10, 0.16, 0.06) * lit * 0.6;
        alpha = tint.a * body * GlowStrength;
    } else if (mode == 1) {
        float y = p.y;
        float along = clamp((y + 0.9) / 1.8, 0.0, 1.0);
        float w = 0.42 * pow(max(sin(forbidden_hex_PI * along), 0.0), 0.8) * (1.0 - 0.3 * along);
        float inside = step(-0.9, y) * step(y, 0.9);
        float body = (1.0 - smoothstep(w - max(px, 0.02), w + max(px, 0.02), abs(p.x))) * inside;
        float midrib = forbidden_hex_stroke(abs(p.x), 0.025, px) * inside;
        float vein = forbidden_hex_stroke(abs(fract((y - abs(p.x) * 0.9) * 4.0) - 0.5), 0.05, px * 4.0) * body * 0.5;
        float shade = 0.65 + 0.35 * clamp(p.x * 0.8 + 0.5, 0.0, 1.0);
        vec3 leaf = ink * shade * (0.85 + 0.15 * forbidden_hex_noise(p * 5.0));
        rgb = mix(leaf, ink * 1.45 + vec3(0.08, 0.14, 0.04), clamp(midrib * 0.6 + vein * 0.4, 0.0, 1.0));
        alpha = tint.a * body * GlowStrength;
    } else if (mode == 2) {
        float r = length(p);
        float ang = atan(p.y, p.x);
        float ring = forbidden_hex_stroke(abs(r - 0.78), 0.02, px);
        float d = (r - 0.78) / 0.07;
        float halo = exp(-d * d) * 0.35;
        // 细藤绕主环起伏 12 次；12 为整数，±π 处连续。
        float wave = 0.78 + 0.045 * sin(ang * 12.0 + t * 2.0);
        float vine = forbidden_hex_stroke(abs(r - wave), 0.011, px) * 0.8;
        float k = fract(ang / forbidden_hex_TAU * 12.0 + t * 0.03) - 0.5;
        float br = (r - 0.88) / 0.035;
        float bud = exp(-k * k / 0.004) * exp(-br * br) * 0.8;
        float fill = (1.0 - smoothstep(0.2, 0.78, r)) * (0.06 + 0.06 * forbidden_hex_noise(p * 4.0 + vec2(t * 0.4, 0.0)));
        rgb = mix(ink, hot, clamp(ring * 0.6 + bud * 0.7 + fill, 0.0, 1.0));
        alpha = tint.a * clamp(ring + halo + vine + bud + fill, 0.0, 1.0) * (1.0 - smoothstep(0.95, 1.0, r)) * GlowStrength;
    } else {
        float r = length(p);
        float ang = atan(p.y, p.x);
        float core = exp(-r * r * 24.0);
        float glow = exp(-r * r * 5.0) * 0.5;
        // 5 瓣：整数，±π 处连续。
        float lobe = 0.5 + 0.5 * cos(ang * 5.0 + t * 1.5);
        float pr = (r - 0.38) / 0.12;
        float petal = exp(-pr * pr) * lobe * lobe * lobe * 0.45;
        rgb = mix(ink, hot, clamp(core * 1.2 + petal * 0.4, 0.0, 1.0));
        alpha = tint.a * clamp(core + glow + petal, 0.0, 1.0) * (1.0 - smoothstep(0.88, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
