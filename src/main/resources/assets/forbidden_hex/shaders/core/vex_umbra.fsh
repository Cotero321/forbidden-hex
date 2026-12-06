#version 150

// III02 恼鬼召唤：黯墨暗影。顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_UmbraMode）；0/1/2/4/5 走 SHADER_ALPHA 非加色，3/6 走加色亮边：
//   0 出生法圈：方片 UV 0..1，外环带 0.80–0.92、内环 0.52、五辐、烟纹填充。
//   1 暗柱：U = 绕圈 0..4（整数周期），V = 高度 0..1。
//   2 攻击线主体：U = 沿线米数，V = 横向 0..1。
//   3 亮芯（加色）：同 2，高斯细芯。
//   4 消失烟团：面向相机方片，参差烟边。
//   5 存活暗雾：面向相机方片，柔和衰减。
//   6 法圈亮缘 / 命中小环（加色）：方片，环 0.9 与 0.52。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_UmbraMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// GLSL leaves pow(x, y) undefined for x < 0; square explicitly.
float forbidden_hex_sq(float x) {
    return x * x;
}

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
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_UmbraMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float band = smoothstep(0.79, 0.80 + px, r) * (1.0 - smoothstep(0.92 - px, 0.93, r));
        float ringInner = 1.0 - smoothstep(0.02, 0.02 + px, abs(r - 0.52));
        // 五辐：ang/TAU·5 在 ±π 处跳 5 个整数，fract 后连续。
        float s = fract(ang / forbidden_hex_TAU * 5.0 + 0.25);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 5.0;
        float spoke = (1.0 - smoothstep(0.04, 0.04 + aw, abs(s - 0.5))) * smoothstep(0.15, 0.25, r)
                * (1.0 - smoothstep(0.5, 0.54, r));
        float smoke = forbidden_hex_noise(p * 4.0 + vec2(t * 0.4, -t * 0.3));
        float fill = (1.0 - smoothstep(0.0, 0.8, r)) * 0.25 * smoke;
        float cover = clamp(band * (0.7 + 0.3 * smoke) + ringInner * 0.8 + spoke * 0.8 + fill, 0.0, 1.0);
        rgb = base * (0.75 + 0.5 * smoke);
        alpha = tint.a * cover * (1.0 - smoothstep(0.95, 1.0, r));
    } else if (mode == 1) {
        float v = clamp(uv.y, 0.0, 1.0);
        float wisp = 0.5 + 0.5 * sin(uv.x * forbidden_hex_TAU + v * 5.0 - t * 3.0);
        float drift = forbidden_hex_noise(vec2(v * 4.0 - t * 2.0, 2.0));
        float density = 0.45 + 0.35 * wisp + 0.2 * drift;
        rgb = base * (0.6 + 0.5 * wisp);
        alpha = tint.a * density * smoothstep(0.0, 0.08, v) * (1.0 - smoothstep(0.55, 1.0, v));
    } else if (mode == 2) {
        float across = abs(uv.y - 0.5) * 2.0;
        float body = 1.0 - smoothstep(0.6, 1.0, across);
        rgb = base * 0.85;
        alpha = tint.a * body;
    } else if (mode == 3) {
        float across = (uv.y - 0.5) / 0.22;
        float core = exp(-across * across);
        rgb = mix(base, vec3(1.0), core * 0.4);
        alpha = tint.a * core * GlowStrength;
    } else if (mode == 4) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float drift = forbidden_hex_noise(p * 3.0 + vec2(t * 0.6, t * 0.3));
        float edgeR = 0.55 + 0.3 * forbidden_hex_noise(dir * 2.5 + vec2(t * 0.5, 3.0));
        float body = 1.0 - smoothstep(edgeR - 0.25, edgeR + px, r);
        rgb = base * (0.5 + 0.4 * drift);
        alpha = tint.a * body * (0.55 + 0.45 * drift);
    } else if (mode == 5) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float drift = forbidden_hex_noise(p * 3.5 + vec2(0.0, -t * 0.8));
        float fall = exp(-r * r * 3.0) * (1.0 - smoothstep(0.85, 1.0, r));
        rgb = base * (0.6 + 0.5 * drift);
        alpha = tint.a * fall * (0.5 + 0.5 * drift);
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float outerGlow = exp(-forbidden_hex_sq((r - 0.9) / 0.035));
        float innerGlow = exp(-forbidden_hex_sq((r - 0.52) / 0.025)) * 0.5;
        rgb = mix(base, vec3(1.0), outerGlow * 0.3);
        alpha = tint.a * clamp(outerGlow + innerGlow, 0.0, 1.0) * (1.0 - smoothstep(0.97, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
