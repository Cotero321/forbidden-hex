#version 150

// IV13 奥术风暴。顶点复用 umbralib:energy，加色混合。
// 模式（材质 forbidden_hex_StormMode）：
//   0 地面涡旋盘：UV 0..1 方片，主环在半径 0.92 处；3 条旋臂自内向外绕一圈。
//   1 折线闪光：U = 沿线米数，V = 横向 0..1。
//   2 伤害脉冲冲击环：UV 0..1 方片，环在半径 0.9 处。
//   3 涡柱：U = 绕圈 0..4（整数周期，接缝连续），V = 高度 0..1。
//   4 地痕：U = 沿线米数，V = 横向 0..1。
// 淡入淡出、近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_StormMode;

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
    vec3 hot = mix(base, vec3(1.0), 0.6);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_StormMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float ring = 1.0 - smoothstep(0.03, 0.03 + px, abs(r - 0.92));
        float glow = exp(-forbidden_hex_sq((r - 0.92) / 0.08)) * 0.45;
        // 旋臂：角度 + 一整圈 × 半径，3 条，整体旋转；atan 的 ±π 跳变乘 3 后被 fract 吸收。
        float s = fract((ang + forbidden_hex_TAU * r) / forbidden_hex_TAU * 3.0 - t * 0.75);
        float armWidth = 0.07 + 0.06 * r;
        float arm = (1.0 - smoothstep(armWidth, armWidth + px * 3.0, abs(s - 0.5)))
                * smoothstep(0.12, 0.25, r) * (1.0 - smoothstep(0.84, 0.92, r));
        // 旋流湍纹：在旋转后的直角坐标上取噪声，避免角向接缝。
        float sw = t * 1.4 + (1.0 - r) * 2.5;
        vec2 q = vec2(p.x * cos(sw) - p.y * sin(sw), p.x * sin(sw) + p.y * cos(sw));
        float turb = forbidden_hex_noise(q * 5.0) * (1.0 - smoothstep(0.6, 0.95, r)) * smoothstep(0.05, 0.3, r);
        float eye = 1.0 - smoothstep(0.08, 0.16, r);
        float body = clamp(ring + glow + arm * 0.8 + turb * 0.25, 0.0, 1.0);
        rgb = mix(base, hot, clamp(ring * 0.7 + arm * 0.35, 0.0, 1.0));
        alpha = tint.a * body * (1.0 - eye * 0.7) * (1.0 - smoothstep(0.97, 1.0, r));
    } else if (mode == 1) {
        float across = (uv.y - 0.5) / 0.18;
        float core = exp(-across * across);
        float halo = exp(-forbidden_hex_sq(across * 0.35)) * 0.35;
        float flicker = 0.75 + 0.25 * forbidden_hex_noise(vec2(uv.x * 6.0 - t * 20.0, 1.7));
        rgb = mix(base, vec3(1.0), core * 0.8);
        alpha = tint.a * (core + halo) * flicker * GlowStrength;
    } else if (mode == 2) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float width = 0.05 + 0.04 * forbidden_hex_noise(p * 6.0 + vec2(t, -t));
        float ring = 1.0 - smoothstep(width, width + px, abs(r - 0.9));
        float wash = smoothstep(0.4, 0.9, r) * (1.0 - smoothstep(0.9, 0.95, r)) * 0.25;
        rgb = mix(base, hot, ring * 0.6);
        alpha = tint.a * (ring + wash);
    } else if (mode == 3) {
        float v = clamp(uv.y, 0.0, 1.0);
        float s = fract(uv.x * 2.0 + v * 1.2 - t * 1.1);
        float aa = 2.0 * (footprint.x * 2.0 + footprint.y * 1.2);
        float streak = 1.0 - smoothstep(0.08, 0.08 + aa, abs(s - 0.5));
        float swell = 0.5 + 0.5 * sin(uv.x * forbidden_hex_TAU * 2.0 + v * 5.0 - t * 3.0);
        float fade = smoothstep(0.0, 0.15, v) * (1.0 - smoothstep(0.6, 1.0, v));
        rgb = mix(base, hot, streak * 0.5);
        alpha = tint.a * (streak * 0.7 + swell * 0.2) * fade;
    } else {
        float across = (uv.y - 0.5) * 2.0;
        float edge = 1.0 - smoothstep(0.5, 1.0, abs(across));
        float streak = forbidden_hex_noise(vec2(uv.x * 3.0 - t * 2.0, uv.y * 4.0));
        rgb = mix(base * 0.8, hot, streak * 0.4);
        alpha = tint.a * edge * (0.5 + 0.5 * streak);
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
