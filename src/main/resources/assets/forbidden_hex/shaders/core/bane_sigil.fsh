#version 150

// I01 亡灵杀手 / I02 节肢杀手：耀墨骨印、蔓墨节印。顶点复用 umbralib:energy。两墨均为亮墨，四个模式全部加色。
// 模式（材质 forbidden_hex_BaneMode）：
//   0 骨印腰环：水平方片；0.82 主环 + 0.64 内环，两环之间 4 枚四尖骨印（尖端朝外），外缘 24 道刻度，缓转。
//   1 节印腰环：同上，6 枚六尖节印，外缘改为 12 段分节短弧。
//   2 骨印命中印：面向相机方片；空心四尖星 + 两道 ±45° 白芯斩痕 + 0.86 细环。
//   3 节印命中印：同上，六尖星。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_BaneMode;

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

// n 尖星的填充：n 为偶数，abs(cos(a·n/2)) 在 ±π 处连续；尖端在 +x 方向。
float forbidden_hex_star(vec2 q, float spikes, float size, float aa) {
    float a = atan(q.y, q.x);
    float c = abs(cos(a * spikes * 0.5));
    float c2 = c * c;
    float edge = size * (0.3 + 0.7 * c2 * c2);
    return 1.0 - smoothstep(edge - aa, edge + aa, length(q));
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(1.0, 0.99, 0.94);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_BaneMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    float spikes = (mode == 0 || mode == 2) ? 4.0 : 6.0;
    vec3 rgb = ink;
    float alpha;

    if (mode == 0 || mode == 1) {
        float outer = forbidden_hex_stroke(abs(r - 0.82), 0.02, px);
        float d = (r - 0.82) / 0.08;
        float halo = exp(-d * d) * 0.35;
        float inner = forbidden_hex_stroke(abs(r - 0.64), 0.01, px) * 0.75;
        // 印位：spikes 等分，中心在 0.73，随环缓转；±π 处 idx 相差 spikes 个扇区，角度相同。
        float sector = forbidden_hex_TAU / spikes;
        float rot = t * 0.12;
        float idx = floor((ang - rot) / sector + 0.5);
        float ca = idx * sector + rot;
        vec2 dir = vec2(cos(ca), sin(ca));
        vec2 q = p - dir * 0.73;
        q = vec2(dot(q, dir), dot(q, vec2(-dir.y, dir.x)));
        float glyph = forbidden_hex_star(q, spikes, 0.08, px);
        float hole = forbidden_hex_star(q, spikes, 0.034, px);
        glyph = clamp(glyph - hole * 0.75, 0.0, 1.0);
        // 外缘：骨印为细刻度，节印为分节短弧。整数倍频：fract 在 ±π 处连续。
        float aw = px / max(r, 0.05) / forbidden_hex_TAU;
        float band = smoothstep(0.86, 0.875, r) * (1.0 - smoothstep(0.935, 0.95, r));
        float k = fract(ang / forbidden_hex_TAU * 24.0 - t * 0.03);
        float ticks = forbidden_hex_stroke(abs(k - 0.5), 0.06, aw * 24.0) * band;
        float segs = step(0.32, fract(ang / forbidden_hex_TAU * 12.0 - t * 0.05))
                * forbidden_hex_stroke(abs(r - 0.9), 0.012, px);
        float rim = mode == 0 ? ticks * 0.6 : segs * 0.7;
        float fill = (1.0 - smoothstep(0.62, 0.82, r)) * smoothstep(0.4, 0.62, r)
                * (0.05 + 0.05 * forbidden_hex_noise(p * 6.0 + vec2(t * 0.3, 0.0)));
        rgb = mix(ink, hot, clamp(glyph * 0.7 + outer * 0.45, 0.0, 1.0));
        alpha = tint.a * clamp(outer + halo + inner + glyph + rim + fill, 0.0, 1.0)
                * (1.0 - smoothstep(0.97, 1.0, r)) * GlowStrength;
    } else {
        float shape = forbidden_hex_star(p, spikes, 0.62, px);
        float hollow = forbidden_hex_star(p, spikes, 0.34, px);
        float body = clamp(shape - hollow * 0.6, 0.0, 1.0);
        float glow = exp(-r * r * 4.0) * 0.45;
        // 两道 ±45° 斩痕：沿向半长 0.55（≈ .25 格），半宽 0.028。
        vec2 diag = vec2(p.x + p.y, p.y - p.x) * 0.70710678;
        float s1 = forbidden_hex_stroke(abs(diag.y), 0.028, px) * (1.0 - smoothstep(0.5, 0.58, abs(diag.x)));
        float s2 = forbidden_hex_stroke(abs(diag.x), 0.028, px) * (1.0 - smoothstep(0.5, 0.58, abs(diag.y)));
        float slash = max(s1, s2);
        float ring = forbidden_hex_stroke(abs(r - 0.86), 0.014, px) * 0.7;
        rgb = mix(ink, hot, clamp(slash + body * 0.35 + glow * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(body * 0.85 + slash + glow + ring, 0.0, 1.0)
                * (1.0 - smoothstep(0.95, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
