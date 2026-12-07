#version 150

// II09 换位咒：序墨交换裂隙。顶点复用 umbralib:energy。序 0xB9C6D8 为亮墨，三个模式全部加色。
// 模式（材质 forbidden_hex_SwapMode）：
//   0 序印地环：水平方片；0.82 外环 + 0.5 内环，两环之间 0.66 处虚线弧与 2 枚同向箭簇（交换记号），外缘 12 道刻度。
//   1 裂隙：竖直方片，U 横向 0..1，V 自下 0 到上 1；锯齿竖缝，两端收尖，缝内碎光上浮。
//   2 交换带：条带，U = 沿线米数，V = 横向 0..1；亮芯 + 沿 U 流动的人字纹。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_SwapMode;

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

// 箭簇：中心在半径 0.66、角度 base 处，尖端沿切向（逆时针）。
float forbidden_hex_chevron(vec2 p, float base, float aa) {
    vec2 dir = vec2(cos(base), sin(base));
    vec2 tangent = vec2(-dir.y, dir.x);
    vec2 q = p - dir * 0.66;
    float along = dot(q, tangent);
    float across = dot(q, dir);
    float arm = abs(abs(across) - (0.08 - along) * 0.9);
    float span = step(-0.04, along) * (1.0 - step(0.08, along));
    return forbidden_hex_stroke(arm, 0.014, aa) * span;
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.97, 0.99, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_SwapMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float outer = forbidden_hex_stroke(abs(r - 0.82), 0.018, px);
        float d = (r - 0.82) / 0.07;
        float halo = exp(-d * d) * 0.4;
        float inner = forbidden_hex_stroke(abs(r - 0.5), 0.011, px) * 0.8;
        // 12、16 均为整数：fract 在 ±π 处连续。
        float aw = px / max(r, 0.05) / forbidden_hex_TAU;
        float k = fract(ang / forbidden_hex_TAU * 12.0 + t * 0.02);
        float ticks = forbidden_hex_stroke(abs(k - 0.5), 0.05, aw * 12.0)
                * smoothstep(0.85, 0.87, r) * (1.0 - smoothstep(0.93, 0.95, r));
        float dash = step(0.45, fract(ang / forbidden_hex_TAU * 16.0 - t * 0.3));
        float arc = forbidden_hex_stroke(abs(r - 0.66), 0.007, px) * dash * 0.6;
        float spin = t * 0.15;
        float arrows = max(forbidden_hex_chevron(p, spin, px), forbidden_hex_chevron(p, spin + forbidden_hex_PI, px));
        float fill = (1.0 - smoothstep(0.2, 0.8, r)) * (0.08 + 0.08 * forbidden_hex_noise(p * 5.0 + vec2(t * 0.4, 0.0)));
        rgb = mix(ink, hot, clamp(outer * 0.6 + arrows + inner * 0.3, 0.0, 1.0));
        alpha = tint.a * clamp(outer + halo + inner + ticks * 0.6 + arc + arrows + fill, 0.0, 1.0)
                * (1.0 - smoothstep(0.97, 1.0, r)) * GlowStrength;
    } else if (mode == 1) {
        float x = p.x;
        float y = uv.y;
        float taper = smoothstep(0.0, 0.18, y) * (1.0 - smoothstep(0.78, 1.0, y));
        float jag = (forbidden_hex_noise(vec2(y * 14.0, t * 2.0)) - 0.5) * 0.25 * taper;
        float w = 0.12 * taper + 0.01;
        float dx = abs(x - jag);
        float core = 1.0 - smoothstep(0.0, max(w * 0.35, px), dx);
        float glow = exp(-dx * dx / max(w * w, 0.0004)) * 0.6 * taper;
        float sparks = smoothstep(0.82, 0.97, forbidden_hex_noise(vec2(x * 9.0, y * 30.0 - t * 4.0)))
                * (1.0 - smoothstep(0.2, 0.9, abs(x))) * taper;
        rgb = mix(ink, hot, clamp(core + sparks * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(core * taper + glow + sparks * 0.5, 0.0, 1.0)
                * (1.0 - smoothstep(0.85, 1.0, abs(x))) * GlowStrength;
    } else {
        float v = abs(p.y);
        float core = exp(-v * v * 18.0);
        float halo = exp(-v * v * 3.5) * 0.35;
        float chev = fract(uv.x * 2.5 - t * 1.2 - v * 0.6);
        float pattern = forbidden_hex_stroke(abs(chev - 0.5), 0.12, px * 2.5)
                * (1.0 - smoothstep(0.35, 0.95, v)) * 0.55;
        rgb = mix(ink, hot, clamp(core * 0.8, 0.0, 1.0));
        alpha = tint.a * clamp(core + halo + pattern, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, v)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
