#version 150

// II14 风障：飓墨风幕。顶点复用 umbralib:energy。飓 0x6FD3E8 为亮墨，四个模式全部加色。
// 模式（材质 forbidden_hex_GaleMode）：
//   0 风幕：竖直方片，UV 0..1 对应 3×3 平面；沿 U 流动的风纹 + 四边框辉光 + 淡底。
//   1 阵风涟漪：贴平面方片，UV 0..1；两圈外扩波纹 + 中心闪光，扩散由几何半径控制。
//   2 碎片：竖直小方片，UV 0..1；不规则轮廓内带风纹，轮廓一道亮边。
//   3 风丝：条带，U = 沿线米数，V 横向 0..1；细亮丝上沿 U 流动的断续光段。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_GaleMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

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

// 风纹：9 条横向流道，流道随 U 起伏；断续段沿 U 流动。
float forbidden_hex_streaks(vec2 uv, float t, float px) {
    float lane = uv.y * 9.0 + 0.35 * sin(uv.x * 6.0 + t * 1.3) + 0.2 * sin(uv.x * 13.0 - t * 2.1);
    float across = abs(fract(lane) - 0.5);
    float line = forbidden_hex_stroke(across, 0.05, px * 9.0);
    float dash = smoothstep(0.35, 0.85, forbidden_hex_noise(vec2(uv.x * 3.0 - t * 1.8, floor(lane) * 7.13)));
    return line * dash;
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.86, 0.98, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_GaleMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        vec2 c = uv - 0.5;
        float edgeDist = 0.5 - max(abs(c.x), abs(c.y));
        float frame = 1.0 - smoothstep(0.0, 0.05, edgeDist);
        float corner = exp(-length(abs(c) - 0.5) * 14.0) * 0.6;
        float streak = forbidden_hex_streaks(uv, t, px);
        float fill = 0.10 * (0.6 + 0.4 * forbidden_hex_noise(uv * 4.0 + vec2(-t * 0.8, 0.0)));
        float inside = smoothstep(0.0, max(px, 0.004), edgeDist);
        rgb = mix(ink, hot, clamp(streak * 0.5 + frame * 0.4 + corner * 0.5, 0.0, 1.0));
        alpha = tint.a * inside * clamp(fill + streak * 0.55 + frame * 0.65 + corner, 0.0, 1.0) * GlowStrength;
    } else if (mode == 1) {
        // sin(ang * 5) 的系数为整数，±π 处连续。
        float rr = r + 0.025 * sin(ang * 5.0 + t * 3.0);
        float outer = abs(rr - 0.82) / 0.06;
        float second = abs(rr - 0.52) / 0.05;
        float ring = exp(-outer * outer) + 0.5 * exp(-second * second);
        float flash = exp(-r * r * 12.0) * 0.4;
        rgb = mix(ink, hot, clamp(ring * 0.7 + flash, 0.0, 1.0));
        alpha = tint.a * clamp(ring + flash, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    } else if (mode == 2) {
        float edgeR = 0.36 + 0.07 * sin(ang * 3.0 + 0.7) + 0.04 * sin(ang * 5.0 + 2.1);
        float body = 1.0 - smoothstep(edgeR - px, edgeR + px, r);
        float rim = forbidden_hex_stroke(abs(r - edgeR), 0.025, px);
        float streak = forbidden_hex_streaks(uv * 0.6, t, px * 0.6);
        rgb = mix(ink, hot, clamp(rim * 0.6 + streak * 0.4, 0.0, 1.0));
        alpha = tint.a * clamp(body * (0.16 + streak * 0.45) + rim * 0.8, 0.0, 1.0) * GlowStrength;
    } else {
        float across = abs(uv.y - 0.5) * 2.0;
        float core = exp(-across * across * 7.0);
        float dash = smoothstep(0.3, 0.8, forbidden_hex_noise(vec2(uv.x * 1.5 - t * 3.0, 0.5)));
        rgb = mix(ink, hot, core * 0.6);
        alpha = tint.a * core * (1.0 - smoothstep(0.7, 1.0, across)) * (0.3 + 0.7 * dash) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}