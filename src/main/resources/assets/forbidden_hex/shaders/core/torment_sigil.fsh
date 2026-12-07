#version 150

// IV11 钻心剜骨。顶点复用 umbralib:energy，加色混合。
// 模式（材质 forbidden_hex_TormentMode）：
//   0 法环层：方片，U = 2·层号 + 0..1，V = 0..1；外环 0.92、内环 0.78、刻度与 4 枚印在两环之间。
//   1 锥刺：U = 刺根 0 到刺尖 1，V = 横向 0..1；宽度在着色器里收尖。
//   2 痛点闪光：方片 UV 0..1，环 0.82 + 三道向内的刺纹。
// 成形、脉冲增亮与淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_TormentMode;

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

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    // 导数对连续坐标求，且在任何分支与丢弃之前。
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 base = tint.rgb;
    vec3 pale = vec3(0.92, 0.91, 1.0);
    vec3 grey = vec3(0.74, 0.72, 0.80);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_TormentMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float layer = floor(uv.x * 0.5);
        vec2 p = vec2(uv.x - layer * 2.0, uv.y) * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float outer = 1.0 - smoothstep(0.022, 0.022 + px, abs(r - 0.92));
        float inner = 1.0 - smoothstep(0.014, 0.014 + px, abs(r - 0.78));
        float band = smoothstep(0.79, 0.80, r) * (1.0 - smoothstep(0.90, 0.91, r));
        // 刻度：每层 12 + 4·层号 道，角向抗锯齿按半径换算。
        float count = 12.0 + 4.0 * layer;
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * count;
        float tick = 1.0 - smoothstep(0.07, 0.07 + aw, abs(fract(ang / forbidden_hex_TAU * count) - 0.5));
        // 4 枚印：方框 + 由层号与序号决定朝向的一道刻笔，位于两环之间。
        float sa = ang + layer * 0.35 + 0.3;
        float sector = floor(sa / (forbidden_hex_TAU * 0.25) + 0.5);
        vec2 q = vec2(r - 0.85, (sa - sector * forbidden_hex_TAU * 0.25) * 0.85);
        float box = max(abs(q.x), abs(q.y)) - 0.075;
        float outline = 1.0 - smoothstep(0.011, 0.011 + px, abs(box));
        float pick = forbidden_hex_hash(vec2(sector + 11.0, layer + 3.0));
        float stroke = pick < 0.5 ? abs(q.x) : abs(q.y);
        float bar = (1.0 - smoothstep(0.012, 0.012 + px, stroke)) * (1.0 - smoothstep(0.045, 0.045 + px, max(abs(q.x), abs(q.y))));
        float seal = clamp(outline + bar * 0.9, 0.0, 1.0) * (1.0 - smoothstep(0.0, px, box - 0.02));
        float shimmer = 0.85 + 0.15 * sin(t * 2.0 + layer * 1.7);
        float glow = exp(-forbidden_hex_sq((r - 0.85) / 0.07)) * 0.16;
        float cover = clamp(outer + inner * 0.7 + tick * band * 0.55 + seal + glow, 0.0, 1.0);
        rgb = mix(base, grey, seal * 0.45);
        rgb = mix(rgb, pale, outer * 0.35 + seal * 0.25);
        alpha = tint.a * cover * shimmer * (1.0 - smoothstep(0.96, 1.0, r));
    } else if (mode == 1) {
        float u = clamp(uv.x, 0.0, 1.0);
        float across = abs(uv.y - 0.5);
        float halfWidth = 0.5 * pow(max(1.0 - u, 0.0001), 0.85);
        float edge = footprint.y;
        float body = 1.0 - smoothstep(halfWidth - edge, halfWidth + edge, across);
        float coreWidth = 0.1 * (1.0 - u) + 0.02;
        float core = exp(-forbidden_hex_sq(across / coreWidth));
        rgb = mix(base, pale, clamp(core * 0.7 + u * 0.3, 0.0, 1.0));
        alpha = tint.a * body * (0.55 + 0.45 * core) * smoothstep(0.0, 0.06, u) * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float ring = 1.0 - smoothstep(0.03, 0.03 + px, abs(r - 0.82));
        float barbs = pow(max(0.0, cos(ang * 3.0 + 0.5)), 6.0) * smoothstep(0.25, 0.8, r) * (1.0 - smoothstep(0.82, 0.9, r));
        float fill = (1.0 - smoothstep(0.0, 0.5, r)) * 0.25;
        rgb = mix(base, pale, ring * 0.4 + barbs * 0.3);
        alpha = tint.a * clamp(ring + barbs * 0.8 + fill, 0.0, 1.0) * (1.0 - smoothstep(0.95, 1.0, r));
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
