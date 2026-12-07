#version 150

// I07 斥退咒 / I08 牵引咒：飓墨风束。顶点复用 umbralib:energy；四个模式全部加色。
// 模式（材质 forbidden_hex_GustMode）：
//   0 细束：条带，U = 沿线米数，V = 横向 0..1；白芯 + 飓色外晕，沿线向目标流动的细纹。
//   1 推波：panel，p.x 横向、p.y 指向推出方向；只画前半圆。前沿弧带 + 拉长的风纹 + 内侧乱流。
//   2 箭纹：panel，p.y 指向施法者；V 形双划，白芯，尖端更亮。
//   3 风线：条带，U = 沿线米数；断续的流动风纹，尾端由顶点 alpha 收淡。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_GustMode;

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

float forbidden_hex_segment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.92, 0.98, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_GustMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float v = abs(p.y);
        float core = forbidden_hex_stroke(v, 0.26, px);
        float halo = exp(-v * v * 5.0) * 0.5;
        float flow = 0.7 + 0.3 * sin(uv.x * 24.0 - t * 30.0);
        rgb = mix(ink, hot, clamp(core, 0.0, 1.0));
        alpha = tint.a * clamp(core + halo * flow, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, v)) * GlowStrength;
    } else if (mode == 1) {
        float r = length(p);
        float ang = atan(p.x, p.y);
        // 前半圆：p.y / r 由 0 到 .45 渐入，弧两端自然收淡。
        float front = smoothstep(0.0, 0.45, p.y / max(r, 0.001));
        float d = (r - 0.8) / 0.08;
        float band = exp(-d * d);
        float edge = forbidden_hex_stroke(abs(r - 0.8), 0.014, px);
        float wobble = forbidden_hex_noise(vec2(ang * 5.0, r * 3.0 - t * 2.5));
        float s = 0.5 + 0.5 * sin(ang * 24.0 + wobble * 5.0);
        float gust = s * s * s * smoothstep(0.3, 0.78, r) * (1.0 - smoothstep(0.8, 0.96, r)) * 0.55;
        float churn = (1.0 - smoothstep(0.15, 0.75, r)) * forbidden_hex_noise(p * 4.0 + vec2(0.0, -t * 3.0)) * 0.2;
        rgb = mix(ink, hot, clamp(edge * 0.9 + band * 0.25, 0.0, 1.0));
        alpha = tint.a * clamp(band * 0.6 + edge + gust + churn, 0.0, 1.0) * front
                * (1.0 - smoothstep(0.95, 1.0, r)) * GlowStrength;
    } else if (mode == 2) {
        vec2 tip = vec2(0.0, 0.55);
        float d = min(forbidden_hex_segment(p, vec2(-0.75, -0.45), tip),
                forbidden_hex_segment(p, vec2(0.75, -0.45), tip));
        float line = forbidden_hex_stroke(d, 0.07, px);
        float glow = exp(-d * d / 0.02) * 0.45;
        vec2 q = p - tip;
        float boost = 1.0 + 0.6 * exp(-dot(q, q) * 8.0);
        float box = 1.0 - smoothstep(0.9, 1.0, max(abs(p.x), abs(p.y)));
        rgb = mix(ink, hot, clamp(line * 0.85, 0.0, 1.0));
        alpha = tint.a * clamp((line + glow) * boost, 0.0, 1.0) * box * GlowStrength;
    } else {
        float v = abs(p.y);
        // 断续风纹：沿 U 分格，每格一段长度随机的亮段，整体向 +U（目标当前位置）流动。
        float phase = uv.x * 1.6 - t * 2.4;
        float cell = floor(phase);
        float f = phase - cell;
        float len = 0.45 + 0.35 * forbidden_hex_hash(vec2(cell, 4.1));
        float dash = smoothstep(0.0, 0.08, f) * (1.0 - smoothstep(len - 0.15, len, f));
        float core = forbidden_hex_stroke(v, 0.2, px);
        float halo = exp(-v * v * 5.0) * 0.4;
        rgb = mix(ink, hot, clamp(core * 0.6 * dash, 0.0, 1.0));
        alpha = tint.a * clamp((core + halo) * (0.25 + 0.75 * dash), 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, v))
                * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
