#version 150

// IV16 复生誓约：头顶誓约光环 / 触发法环 / 无敌腰带与光柱。顶点复用 forbidden_hex:energy，加色混合。
// UV 约定（由 AncientRebirthVisual 写入）：
//   模式0 光环：UV 0..1 方片，主环在半径 .72 处。
//   模式1 法环：UV 0..1 方片，主环在半径 .80 处。
//   模式2 光带：U = 绕圈 0..6（整数周期，接缝连续），V = 高度 0..1。
// 成形、闪烁和淡出写在顶点色里，这里只做连续的细节。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_OathMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;
const vec3 forbidden_hex_OATH_GOLD = vec3(1.0, 0.89, 0.62);
const vec3 forbidden_hex_OATH_WHITE = vec3(1.0, 0.98, 0.93);

float forbidden_hex_ring(float r, float center, float width) {
    float d = (r - center) / width;
    return exp(-d * d);
}

void main() {
    vec4 base = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    float glow = clamp(GlowStrength, 0.0, 1.5);
    float time = mod(VisualTime * clamp(FlowSpeed, 0.0, 3.0), 600.0);
    int mode = int(forbidden_hex_OathMode + 0.5);
    float light;
    float coverage;

    if (mode == 2) {
        // 光带：竖向羽纹缓缓上流，中线一道亮线，上下边缘柔化。
        float u = texCoord0.x;
        float v = texCoord0.y;
        float coord = u * 4.0;
        // 导数对连续坐标求，且在任何 discard 之前。
        float footprint = fwidth(coord);
        float resolution = 1.0 - smoothstep(0.25, 0.7, footprint);
        float flow = v * 2.0 - time * 0.9;
        float feather = pow(0.5 + 0.5 * cos(forbidden_hex_TAU * (coord + 0.15 * sin(forbidden_hex_TAU * flow))), 8.0);
        feather = mix(0.35, feather, resolution);
        float pulse = 0.6 + 0.4 * (0.5 + 0.5 * cos(forbidden_hex_TAU * flow));
        float edge = smoothstep(0.0, 0.18, v) * (1.0 - smoothstep(0.82, 1.0, v));
        float line = forbidden_hex_ring(v, 0.5, 0.06);
        light = line * 0.8 + feather * 0.3;
        coverage = clamp((line * 0.7 + feather * 0.45 * pulse + 0.12) * edge, 0.0, 1.0);
    } else {
        vec2 p = texCoord0 * 2.0 - 1.0;
        float r = length(p);
        float angle = atan(p.y, p.x);
        float bound = 1.0 - smoothstep(0.95, 1.0, r);
        if (mode == 1) {
            // 法环：双环 + 16 格符刻带 + 4 道辐条 + 中心微光。
            float outer = forbidden_hex_ring(r, 0.80, 0.03);
            float inner = forbidden_hex_ring(r, 0.66, 0.018);
            // 越过接缝时 cells 跳 16（整数），格边界正好落在接缝上。
            float cells = angle / forbidden_hex_TAU * 16.0;
            float seg = fract(cells);
            float lit = step(0.35, fract(floor(cells) * 0.618 + 0.11));
            float band = smoothstep(0.68, 0.70, r) * (1.0 - smoothstep(0.76, 0.78, r));
            float glyph = band * smoothstep(0.2, 0.3, seg) * (1.0 - smoothstep(0.7, 0.8, seg)) * (0.4 + 0.6 * lit);
            float spoke = pow(abs(cos(angle * 2.0)), 60.0) * smoothstep(0.1, 0.6, r) * (1.0 - smoothstep(0.62, 0.66, r));
            float center = exp(-r * r * 30.0) * 0.4;
            light = outer + glyph * 0.7;
            coverage = clamp(outer + inner * 0.7 + glyph * 0.6 + spoke * 0.35 + center, 0.0, 1.0) * bound;
        } else {
            // 光环：主环 + 柔光 + 外圈 8 道缓慢旋转的符刻。
            float primary = forbidden_hex_ring(r, 0.72, 0.045);
            float soft = forbidden_hex_ring(r, 0.72, 0.16) * 0.35;
            float cells = angle / forbidden_hex_TAU * 8.0;
            float seg = fract(cells + time * 0.08);
            float notch = smoothstep(0.42, 0.47, seg) * (1.0 - smoothstep(0.53, 0.58, seg));
            float ticks = forbidden_hex_ring(r, 0.86, 0.03) * notch;
            // 3 是整数，绕一圈连续。
            float shimmer = 0.75 + 0.25 * sin(angle * 3.0 + time * 2.0);
            light = primary * shimmer + ticks * 0.8;
            coverage = clamp(primary * (0.6 + 0.4 * shimmer) + soft + ticks, 0.0, 1.0) * bound;
        }
    }

    vec3 tint = mix(base.rgb, forbidden_hex_OATH_GOLD, 0.3);
    vec3 color = mix(tint, forbidden_hex_OATH_WHITE, clamp(light * glow, 0.0, 0.9));
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float alpha = base.a * coverage * fog;
    if (alpha < 0.003) discard;
    fragColor = vec4(color, alpha);
}
