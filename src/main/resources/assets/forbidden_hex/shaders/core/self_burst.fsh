#version 150

// III01 自爆。顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_BurstMode）：
//   0 地面冲击环（加色）：方片 UV 0..1，环在半径 0.92 处，边缘参差。
//   1 半球热浪壳（加色）：U = 绕圈 0..8（整数周期），V = 地面 0 到顶 1；边缘亮度由顶点 alpha 给出。
//   2 收缩流痕（加色）：U = 沿线米数，V = 横向 0..1。
//   3 热芯 / 核闪（加色）：面向相机方片。
//   4 焦痕（SHADER_ALPHA 非加色）：方片，焦黑环带夹暗火星。
// 成形、淡出与第一人称压暗写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_BurstMode;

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
    vec3 hot = mix(base, vec3(1.0, 0.93, 0.8), 0.6);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_BurstMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        // 参差边缘按方向向量取噪声，没有角向接缝。
        vec2 dir = p / max(r, 0.0001);
        float jag = 0.035 * (forbidden_hex_noise(dir * 2.5 + vec2(t * 1.5, 7.0)) - 0.5);
        float ring = 1.0 - smoothstep(0.035, 0.035 + px, abs(r - (0.92 + jag)));
        float wash = smoothstep(0.35, 0.9, r) * (1.0 - smoothstep(0.9, 0.96, r)) * 0.3;
        rgb = mix(base, hot, ring * 0.7);
        alpha = tint.a * clamp(ring + wash, 0.0, 1.0) * (1.0 - smoothstep(0.97, 1.0, r));
    } else if (mode == 1) {
        float v = clamp(uv.y, 0.0, 1.0);
        // 上升热纹：绕圈用整数周期正弦，噪声只依赖高度，绕一圈无接缝。
        float rise = 0.6 + 0.4 * forbidden_hex_noise(vec2(v * 5.0 - t * 2.0, 3.0));
        float wave = (0.5 + 0.5 * sin(uv.x * forbidden_hex_TAU + v * 6.0 - t * 4.0)) * rise;
        float lower = 0.55 + 0.45 * (1.0 - v);
        rgb = mix(base, hot, wave * 0.35);
        alpha = tint.a * (0.6 + 0.4 * wave) * lower * (1.0 - smoothstep(0.85, 1.0, v));
    } else if (mode == 2) {
        float across = (uv.y - 0.5) / 0.22;
        float core = exp(-across * across);
        rgb = mix(base, vec3(1.0), core * 0.6);
        alpha = tint.a * core * GlowStrength;
    } else if (mode == 3) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float glow = exp(-r * r * 5.0);
        float flick = 0.85 + 0.15 * forbidden_hex_noise(vec2(t * 8.0, 1.0));
        rgb = mix(base, vec3(1.0, 0.95, 0.85), exp(-r * r * 14.0));
        alpha = tint.a * glow * flick * (1.0 - smoothstep(0.9, 1.0, r));
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float outer = 0.8 + 0.12 * forbidden_hex_noise(dir * 3.0 + vec2(5.0, 1.0));
        float band = smoothstep(0.35, 0.55, r) * (1.0 - smoothstep(outer - 0.05, outer + px, r));
        float charring = forbidden_hex_noise(p * 6.0);
        float ember = smoothstep(0.8, 0.9, forbidden_hex_noise(p * 14.0 + vec2(0.0, t * 0.5)));
        rgb = mix(base, vec3(1.0, 0.45, 0.15), ember * 0.8);
        alpha = tint.a * band * (0.55 + 0.45 * charring);
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
