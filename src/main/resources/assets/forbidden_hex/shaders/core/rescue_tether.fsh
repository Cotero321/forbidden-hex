#version 150

// II16 援护之手：飓墨援护拉索。顶点复用 umbralib:energy。飓 0x6FD3E8 为亮墨，三个模式全部加色。
// 模式（材质 forbidden_hex_RescueMode）：
//   0 拉索：条带，U = 沿线米数（施法者端 0），V = 横向 0..1；绞索双股 + 亮芯 + 朝施法者流动的光珠。
//   1 掌印：面向相机方片；掌心圆 + 4 指 + 拇指剪影，外圈 0.82 风环与 3 道旋涡弧。
//   2 风痕拖尾：条带，U = 沿线米数，V = 横向 0..1；渐细的流纹，断续风丝。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_RescueMode;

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

float forbidden_hex_capsule(vec2 p, vec2 a, vec2 b, float radius) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 0.0001), 0.0, 1.0);
    return length(pa - ba * h) - radius;
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.9, 1.0, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_RescueMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float v = p.y;
        float s = uv.x;
        // 双股绞索：两条正弦线相位相反。
        float twist = sin(s * 9.0 + t * 0.6) * 0.45;
        float strandA = forbidden_hex_stroke(abs(v - twist), 0.09, px * 2.0);
        float strandB = forbidden_hex_stroke(abs(v + twist), 0.09, px * 2.0);
        float core = exp(-v * v * 14.0) * 0.55;
        // 光珠：沿 U 每 0.7 格一颗，向 U 减小方向（施法者端）流动。
        float cell = fract(s / 0.7 + t * 0.9);
        float bd = (cell - 0.5) * 0.7 / 0.08;
        float bead = exp(-bd * bd - v * v * 6.0);
        rgb = mix(ink, hot, clamp(core + bead, 0.0, 1.0));
        alpha = tint.a * clamp((strandA + strandB) * 0.7 + core + bead, 0.0, 1.0)
                * (1.0 - smoothstep(0.85, 1.0, abs(v))) * GlowStrength;
    } else if (mode == 1) {
        float r = length(p);
        float ang = atan(p.y, p.x);
        vec2 h = p * 1.25;
        float palm = forbidden_hex_capsule(h, vec2(0.0, -0.22), vec2(0.0, 0.0), 0.24);
        float f1 = forbidden_hex_capsule(h, vec2(-0.18, 0.12), vec2(-0.21, 0.42), 0.055);
        float f2 = forbidden_hex_capsule(h, vec2(-0.06, 0.16), vec2(-0.07, 0.52), 0.058);
        float f3 = forbidden_hex_capsule(h, vec2(0.06, 0.16), vec2(0.07, 0.5), 0.058);
        float f4 = forbidden_hex_capsule(h, vec2(0.18, 0.12), vec2(0.22, 0.38), 0.05);
        float thumb = forbidden_hex_capsule(h, vec2(-0.2, -0.18), vec2(-0.4, 0.02), 0.06);
        float hand = min(min(min(palm, f1), min(f2, f3)), min(f4, thumb));
        float outline = forbidden_hex_stroke(abs(hand), 0.02, px * 1.25);
        float fill = (1.0 - smoothstep(-0.01, 0.0, hand)) * 0.35;
        float ring = forbidden_hex_stroke(abs(r - 0.82), 0.014, px);
        // 3 道旋涡弧：3 为整数，fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 3.0 + r * 1.2 - t * 0.12);
        float swirl = smoothstep(0.0, 0.25, k) * (1.0 - smoothstep(0.25, 0.5, k))
                * smoothstep(0.6, 0.66, r) * (1.0 - smoothstep(0.76, 0.8, r)) * 0.5;
        float glow = exp(-r * r * 2.5) * 0.15;
        rgb = mix(ink, hot, clamp(outline * 0.7 + fill * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(outline + fill + ring + swirl + glow, 0.0, 1.0)
                * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    } else {
        float v = abs(p.y);
        float wisp = forbidden_hex_noise(vec2(uv.x * 3.0 - t * 1.5, p.y * 3.0));
        float threads = smoothstep(0.45, 0.75, wisp);
        float core = exp(-v * v * 8.0) * 0.4;
        rgb = mix(ink, hot, clamp(core * 0.6, 0.0, 1.0));
        alpha = tint.a * clamp(core + threads * 0.6, 0.0, 1.0) * (1.0 - smoothstep(0.6, 1.0, v)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
