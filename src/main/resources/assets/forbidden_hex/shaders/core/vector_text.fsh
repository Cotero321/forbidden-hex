#version 150

// Exact-coverage vector glyphs (UVG1) and anti-aliased rectangles. A glyph is a list of y-monotonic quadratic segments
// stored as 16-bit fixed point in an RGBA8 data texture and indexed by horizontal bands. Coverage comes from a
// horizontal ray: each segment whose half-open y range [min, max) holds the sample row adds its direction, weighted by
// how much of a horizontal sampling box lies left of its crossing. Two rows per pixel; nonzero fill, so overlapping
// contours union. A blurred glyph widens the box by its blur radius and samples BLUR_ROWS rows across the same radius
// (a box blur). Rectangles carry their own 0..1 coordinates in glyphPos and need no data texture.
// Texel layout per glyph, offsets relative to the glyph base texel:
//   0: (segment offset, segment count)
//   1 .. bands: (first band reference, reference count)
//   then references, two u16 segment indices per texel, then 3 texels per segment: (x0, y0) (cx, cy) (x1, y1).
uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
// Band area in font units (y0, y1), band count, and fixed-point decode (offset, scale): v = u / scale - offset.
uniform vec2 forbidden_hex_BandRange;
uniform float forbidden_hex_Bands;
uniform vec2 forbidden_hex_Fixed;
// 1 when each band's references are sorted by segment max x, descending (format version 2): the loop stops at the
// first segment wholly left of the sampling box, because it and every later one add nothing.
uniform float forbidden_hex_Sorted;

in vec4 vertexColor;
in vec2 glyphPos;
flat in int glyphBase;
flat in int glyphRect;
flat in float glyphBlur;

out vec4 fragColor;

// Upper bound on references read per band; the data format allows more, the packer reports the real maximum.
const int MAX_REFS = 1024;
const int BLUR_ROWS = 4;

uvec2 fetchPair(int index, int width) {
    uvec4 b = uvec4(texelFetch(Sampler0, ivec2(index % width, index / width), 0) * 255.0 + 0.5);
    return uvec2(b.r | (b.g << 8u), b.b | (b.a << 8u));
}

vec2 decodePoint(uvec2 u) {
    return vec2(u) / forbidden_hex_Fixed.y - forbidden_hex_Fixed.x;
}

float rowWinding(float py, float px, float boxWidth, int width, int segBase, int bands, bool sorted) {
    float bandHeight = (forbidden_hex_BandRange.y - forbidden_hex_BandRange.x) / float(bands);
    int band = clamp(int(floor((py - forbidden_hex_BandRange.x) / bandHeight)), 0, bands - 1);
    uvec2 entry = fetchPair(glyphBase + 1 + band, width);
    int refBase = glyphBase + 1 + bands;
    int first = int(entry.x);
    int count = int(entry.y);
    float left = px - 0.5 * boxWidth;
    float winding = 0.0;
    for (int k = 0; k < MAX_REFS; k++) {
        if (k >= count) {
            break;
        }
        int r = first + k;
        uvec2 refPair = fetchPair(refBase + r / 2, width);
        int segment = segBase + 3 * int((r & 1) == 0 ? refPair.x : refPair.y);
        vec2 p0 = decodePoint(fetchPair(segment, width));
        vec2 c = decodePoint(fetchPair(segment + 1, width));
        vec2 p1 = decodePoint(fetchPair(segment + 2, width));
        // A crossing lies within the segment's x extent; left of the box it contributes 0, and so does every later one.
        if (sorted && max(max(p0.x, c.x), p1.x) < left) {
            break;
        }
        if (py < min(p0.y, p1.y) || py >= max(p0.y, p1.y)) {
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
        // Share of the sampling box lying left of the crossing: 1 when the crossing is right of it, 0 when left.
        winding += direction * clamp((x - px) / boxWidth + 0.5, 0.0, 1.0);
    }
    return winding;
}

void main() {
    vec2 footprint = max(fwidth(glyphPos), vec2(1e-4));
    float coverage;
    if (glyphRect != 0) {
        vec2 edge = clamp(min(glyphPos, 1.0 - glyphPos) / footprint + 0.5, 0.0, 1.0);
        coverage = edge.x * edge.y;
    } else {
        int width = textureSize(Sampler0, 0).x;
        uvec2 head = fetchPair(glyphBase, width);
        int segBase = glyphBase + int(head.x);
        int bands = max(int(forbidden_hex_Bands + 0.5), 1);
        bool sorted = forbidden_hex_Sorted > 0.5;
        if (glyphBlur <= 0.0) {
            float rowOffset = 0.25 * footprint.y;
            float w0 = rowWinding(glyphPos.y - rowOffset, glyphPos.x, footprint.x, width, segBase, bands, sorted);
            float w1 = rowWinding(glyphPos.y + rowOffset, glyphPos.x, footprint.x, width, segBase, bands, sorted);
            coverage = 0.5 * (min(abs(w0), 1.0) + min(abs(w1), 1.0));
        } else {
            float boxWidth = footprint.x + 2.0 * glyphBlur;
            float span = footprint.y + 2.0 * glyphBlur;
            float sum = 0.0;
            for (int i = 0; i < BLUR_ROWS; i++) {
                float py = glyphPos.y + ((float(i) + 0.5) / float(BLUR_ROWS) - 0.5) * span;
                sum += min(abs(rowWinding(py, glyphPos.x, boxWidth, width, segBase, bands, sorted)), 1.0);
            }
            coverage = sum / float(BLUR_ROWS);
        }
    }
    vec4 color = vec4(vertexColor.rgb, vertexColor.a * coverage) * ColorModulator;
    if (color.a < 0.004) {
        discard;
    }
    fragColor = color;
}
