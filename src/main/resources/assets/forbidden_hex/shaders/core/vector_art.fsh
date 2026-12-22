#version 150

// Multi-layer exact-coverage vector art (UVA1) for Forbidden Hex codex plates and illustrations.
// Each layer stores y-monotonic quadratic Bezier outlines as 16-bit fixed-point coordinates in an
// RGBA8 data texture, indexed by horizontal bands sorted by descending segment max-x.
//
// Texel layout per layer (relative to layerBase):
//   0: (segOffset, segCount)
//   1 .. bands: (firstRef, refCount)
//   then segment index pairs (2 x u16 per texel), then 3 texels per segment: (x0,y0) (cx,cy) (x1,y1).

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float forbidden_hex_ViewHeight;
uniform float forbidden_hex_Bands;
uniform vec2 forbidden_hex_Fixed;

in vec4 vertexColor;
in vec2 artPos;
flat in int layerBase;
flat in float layerBlur;
flat in float layerGrain;

out vec4 fragColor;

const int MAX_REFS = 1024;

uvec2 forbidden_hex_fetchPair(int index, int width) {
    uvec4 b = uvec4(texelFetch(Sampler0, ivec2(index % width, index / width), 0) * 255.0 + 0.5);
    return uvec2(b.r | (b.g << 8u), b.b | (b.a << 8u));
}

vec2 forbidden_hex_decodePoint(uvec2 u) {
    return vec2(u) / forbidden_hex_Fixed.y - forbidden_hex_Fixed.x;
}

float forbidden_hex_hash2(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float forbidden_hex_grain(vec2 p) {
    vec2 s = p * 2.8;
    vec2 i = floor(s);
    vec2 f = fract(s);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = forbidden_hex_hash2(i);
    float b = forbidden_hex_hash2(i + vec2(1.0, 0.0));
    float c = forbidden_hex_hash2(i + vec2(0.0, 1.0));
    float d = forbidden_hex_hash2(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float forbidden_hex_rowWinding(float py, float px, float boxWidth, int width, int segBase, int bands) {
    float bandHeight = forbidden_hex_ViewHeight / float(bands);
    int band = clamp(int(floor(py / bandHeight)), 0, bands - 1);
    uvec2 entry = forbidden_hex_fetchPair(layerBase + 1 + band, width);
    int refBase = layerBase + 1 + bands;
    int first = int(entry.x);
    int count = int(entry.y);
    float left = px - 0.5 * boxWidth;
    float winding = 0.0;
    for (int k = 0; k < MAX_REFS; k++) {
        if (k >= count) {
            break;
        }
        int r = first + k;
        uvec2 refPair = forbidden_hex_fetchPair(refBase + r / 2, width);
        int segment = segBase + 3 * int((r & 1) == 0 ? refPair.x : refPair.y);
        vec2 p0 = forbidden_hex_decodePoint(forbidden_hex_fetchPair(segment, width));
        vec2 c = forbidden_hex_decodePoint(forbidden_hex_fetchPair(segment + 1, width));
        vec2 p1 = forbidden_hex_decodePoint(forbidden_hex_fetchPair(segment + 2, width));
        if (max(max(p0.x, c.x), p1.x) < left) {
            break;
        }
        float yLo = min(p0.y, p1.y);
        float yHi = max(p0.y, p1.y);
        if (py < yLo || py >= yHi) {
            continue;
        }
        float a = p0.y - 2.0 * c.y + p1.y;
        float b = 2.0 * (c.y - p0.y);
        float d = p0.y - py;
        float t;
        if (abs(a) < 1e-6 * max(1.0, abs(b))) {
            t = -d / b;
        } else {
            float root = sqrt(max(b * b - 4.0 * a * d, 0.0));
            float q = -0.5 * (b + (b >= 0.0 ? root : -root));
            float t1 = q / a;
            float t2 = q != 0.0 ? d / q : t1;
            t = (t1 >= -1e-4 && t1 <= 1.0001) ? t1 : t2;
        }
        t = clamp(t, 0.0, 1.0);
        float x = mix(mix(p0.x, c.x, t), mix(c.x, p1.x, t), t);
        float direction = p1.y > p0.y ? 1.0 : -1.0;
        winding += direction * clamp((x - px) / boxWidth + 0.5, 0.0, 1.0);
    }
    return winding;
}

void main() {
    vec2 footprint = max(fwidth(artPos), vec2(1e-4));
    int width = textureSize(Sampler0, 0).x;
    uvec2 head = forbidden_hex_fetchPair(layerBase, width);
    int segBase = layerBase + int(head.x);
    int bands = max(int(forbidden_hex_Bands + 0.5), 1);

    float coverage;
    if (layerBlur <= 0.0) {
        // 4-row stratified analytical coverage keeps fine copperplate lines crisp under 3D page foreshortening.
        float w0 = forbidden_hex_rowWinding(artPos.y - 0.375 * footprint.y, artPos.x, footprint.x, width, segBase, bands);
        float w1 = forbidden_hex_rowWinding(artPos.y - 0.125 * footprint.y, artPos.x, footprint.x, width, segBase, bands);
        float w2 = forbidden_hex_rowWinding(artPos.y + 0.125 * footprint.y, artPos.x, footprint.x, width, segBase, bands);
        float w3 = forbidden_hex_rowWinding(artPos.y + 0.375 * footprint.y, artPos.x, footprint.x, width, segBase, bands);
        coverage = 0.25 * (min(abs(w0), 1.0) + min(abs(w1), 1.0) + min(abs(w2), 1.0) + min(abs(w3), 1.0));
    } else {
        float boxWidth = footprint.x + 2.0 * layerBlur;
        float span = footprint.y + 2.0 * layerBlur;
        const float weights[6] = float[6](0.10, 0.17, 0.23, 0.23, 0.17, 0.10);
        float sum = 0.0;
        for (int i = 0; i < 6; i++) {
            float py = artPos.y + ((float(i) + 0.5) / 6.0 - 0.5) * span;
            sum += weights[i] * min(abs(forbidden_hex_rowWinding(py, artPos.x, boxWidth, width, segBase, bands)), 1.0);
        }
        coverage = sum;
    }

    if (layerGrain > 0.0 && coverage > 0.004) {
        float n = forbidden_hex_grain(artPos);
        coverage *= 1.0 - layerGrain * 0.26 * n;
    }

    vec4 color = vec4(vertexColor.rgb, vertexColor.a * coverage) * ColorModulator;
    if (color.a < 0.004) {
        discard;
    }
    fragColor = color;
}
