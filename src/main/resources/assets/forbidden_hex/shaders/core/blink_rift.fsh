#version 150

// II07 闪现：飓墨风隙。顶点复用 umbralib:energy。全部加色。
// 模式（材质 forbidden_hex_RiftMode）：
//   0 风隙：竖直方片，U 横向 0..1，V 自下 0 到上 1；两端收尖，中间亮芯。
//   1 风环：方片 UV 0..1，环在半径 0.88，带风切缺口与淡旋纹。
//   2 风痕：U = 沿线米数，V = 横向 0..1；断续流动。
//   3 到达涡环：方片 UV 0..1，三臂旋涡 + 外环 0.9。
// 张开、淡出、近相机淡出与第一人称压暗写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_RiftMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_PI = 3.14159265;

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
    vec3 pale = mix(base, vec3(1.0), 0.55);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_RiftMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float v = clamp(uv.y, 0.0, 1.0);
        float lens = pow(max(sin(forbidden_hex_PI * v), 0.0), 0.7);
        float wobble = 0.15 * (forbidden_hex_noise(vec2(v * 6.0 - t * 5.0, 1.0)) - 0.5);
        float edge = abs(abs(uv.x - 0.5) * 2.0 / max(lens, 0.001) + wobble);
        float core = exp(-edge * edge * 9.0);
        float glow = exp(-edge * edge * 2.0) * 0.35;
        float drift = 0.75 + 0.25 * forbidden_hex_noise(vec2(uv.x * 9.0, v * 3.0 - t * 6.0));
        rgb = mix(base, vec3(1.0), core * 0.7);
        alpha = tint.a * (core + glow) * drift * (1.0 - smoothstep(0.8, 1.0, edge));
    } else if (mode == 1) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float gap = smoothstep(0.3, 0.6, forbidden_hex_noise(dir * 2.2 + vec2(t * 1.2, 4.0)));
        float ring = 1.0 - smoothstep(0.03, 0.03 + px, abs(r - 0.88));
        // 4 倍角为整数，atan 在 ±π 处无接缝。
        float swirl = (0.5 + 0.5 * sin(atan(p.y, p.x) * 4.0 + r * 9.0 - t * 7.0))
                * smoothstep(0.3, 0.8, r) * (1.0 - smoothstep(0.8, 0.9, r)) * 0.25;
        rgb = mix(base, pale, ring);
        alpha = tint.a * (ring * (0.35 + 0.65 * gap) + swirl) * (1.0 - smoothstep(0.95, 1.0, r));
    } else if (mode == 2) {
        float across = (uv.y - 0.5) / 0.25;
        float core = exp(-across * across);
        float k = fract(uv.x * 1.4 - t * 5.0);
        float dash = 0.4 + 0.6 * smoothstep(0.0, 0.5, k) * (1.0 - smoothstep(0.85, 1.0, k));
        rgb = mix(base, vec3(1.0), core * 0.5);
        alpha = tint.a * core * dash * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float arms = smoothstep(0.55, 0.95, 0.5 + 0.5 * sin(atan(p.y, p.x) * 3.0 - r * 8.0 + t * 9.0));
        float disc = smoothstep(0.2, 0.55, r) * (1.0 - smoothstep(0.78, 0.92, r));
        float ring = 1.0 - smoothstep(0.025, 0.025 + px, abs(r - 0.9));
        rgb = mix(base, pale, ring * 0.8 + arms * 0.2);
        alpha = tint.a * clamp(arms * disc * 0.8 + ring, 0.0, 1.0) * (1.0 - smoothstep(0.95, 1.0, r));
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}