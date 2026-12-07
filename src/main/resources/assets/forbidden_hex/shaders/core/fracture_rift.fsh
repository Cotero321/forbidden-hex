#version 150

// I09 裂甲刺：壤墨土刺与裂甲。顶点复用 umbralib:energy。壤 0x8C6239 偏暗：模式 0–2 走 SHADER_ALPHA（非加色），模式 3 加色。
// 模式（材质 forbidden_hex_FractureMode）：
//   0 土刺：条带，U = 沿线米数，V = 横向 0..1；粗糙土色主体 + 一侧亮边 + 沿 U 的层理。
//   1 石片：面向相机方片；不规则多边形碎石，顶面受光、底面压暗。
//   2 裂甲纹（暗主体）：面向相机方片；圆形甲片上的放射裂纹，裂纹处压暗、甲片边缘碎裂。
//   3 裂缝亮光：同一方片与裂纹走向，只画裂纹内的热亮线与微弱外晕（加色）。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_FractureMode;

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

// 7 道放射裂纹到最近一道的距离（单位：方片坐标）。裂纹角度带确定性抖动，并随半径折曲。
// 7 为整数：扇区索引在 ±π 处回绕到同一裂纹。
float forbidden_hex_crack(vec2 p, float r, float ang) {
    float sector = forbidden_hex_TAU / 7.0;
    float idx = floor(ang / sector + 0.5);
    float best = 10.0;
    for (int k = -1; k <= 1; k++) {
        float i = idx + float(k);
        float j = mod(i, 7.0);
        float base = i * sector + (forbidden_hex_hash(vec2(j, 3.1)) - 0.5) * 0.5;
        float bend = (forbidden_hex_noise(vec2(j * 5.3, r * 6.0)) - 0.5) * 0.35 * r;
        float a = base + bend;
        vec2 dir = vec2(cos(a), sin(a));
        float along = dot(p, dir);
        float across = abs(dot(p, vec2(-dir.y, dir.x)));
        best = min(best, along > 0.0 ? across : length(p));
    }
    return best;
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(1.0, 0.78, 0.46);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_FractureMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float v = abs(p.y);
        float grain = forbidden_hex_noise(vec2(uv.x * 9.0, uv.y * 4.0));
        float strata = 0.82 + 0.18 * sin(uv.x * 40.0 + grain * 3.0);
        float edgeNoise = 0.82 + 0.16 * forbidden_hex_noise(vec2(uv.x * 14.0, 1.7));
        float body = 1.0 - smoothstep(edgeNoise - 0.08, edgeNoise + max(px, 0.02), v);
        // 亮边只在 V 的一侧（受光面），沿线略微闪动。
        float lit = smoothstep(0.35, 0.95, uv.y) * body;
        float rim = forbidden_hex_stroke(abs(uv.y - 0.9), 0.05, px) * body;
        vec3 earth = ink * (0.55 + 0.35 * grain) * strata;
        rgb = mix(earth, ink * 1.35 + vec3(0.12, 0.08, 0.03), clamp(lit * 0.35 + rim * 0.9, 0.0, 1.0));
        alpha = tint.a * clamp(body * 0.92 + rim * 0.2, 0.0, 1.0) * GlowStrength;
    } else if (mode == 1) {
        // 6 边形碎石：每个顶点半径带确定性抖动。6 为整数：±π 连续。
        float sector = forbidden_hex_TAU / 6.0;
        float k = ang / sector;
        float i0 = floor(k);
        float f = k - i0;
        float ra = 0.55 + 0.35 * forbidden_hex_hash(vec2(mod(i0, 6.0), 7.7));
        float rb = 0.55 + 0.35 * forbidden_hex_hash(vec2(mod(i0 + 1.0, 6.0), 7.7));
        float edge = mix(ra, rb, f);
        float body = 1.0 - smoothstep(edge - max(px, 0.02), edge + max(px, 0.02), r);
        float shade = 0.5 + 0.5 * clamp(p.y * 0.9 + 0.3, 0.0, 1.0);
        float facet = 0.85 + 0.15 * forbidden_hex_hash(vec2(i0, 2.3));
        float rim = forbidden_hex_stroke(abs(r - edge), 0.04, px) * smoothstep(-0.2, 0.6, p.y);
        rgb = ink * shade * facet + vec3(0.16, 0.11, 0.06) * rim;
        alpha = tint.a * body * GlowStrength;
    } else if (mode == 2) {
        // 甲片：圆形，边缘碎裂；裂纹处压暗。
        float chip = forbidden_hex_noise(vec2(ang * 3.0, 4.2));
        float edge = 0.78 + 0.12 * (chip - 0.5);
        float plate = 1.0 - smoothstep(edge - 0.05, edge + max(px, 0.02), r);
        float d = forbidden_hex_crack(p, r, ang);
        float crack = forbidden_hex_stroke(d, 0.018 + 0.02 * r, px) * smoothstep(0.08, 0.2, r);
        float grain = 0.7 + 0.3 * forbidden_hex_noise(p * 6.0);
        float shade = 0.55 + 0.25 * clamp(p.y + 0.4, 0.0, 1.0);
        rgb = ink * grain * shade * (1.0 - 0.75 * crack);
        alpha = tint.a * clamp(plate * (0.55 + 0.35 * crack), 0.0, 1.0) * GlowStrength;
    } else {
        float d = forbidden_hex_crack(p, r, ang);
        float line = forbidden_hex_stroke(d, 0.008 + 0.01 * r, px);
        float glow = exp(-d * d / 0.0018) * 0.45;
        // 热光沿裂纹自中心向外脉动。
        float pulse = 0.65 + 0.35 * sin(r * 14.0 - t * 4.0);
        float span = smoothstep(0.08, 0.2, r) * (1.0 - smoothstep(0.72, 0.84, r));
        rgb = mix(ink * 1.4, hot, clamp(line, 0.0, 1.0));
        alpha = tint.a * clamp((line + glow) * pulse, 0.0, 1.0) * span * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
