#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float forbidden_hex_Threshold;
uniform float forbidden_hex_Knee;
uniform float forbidden_hex_MaxLuminance;

in vec2 texCoord0;
out vec4 fragColor;

vec3 forbidden_hex_extractSample(ivec2 pixel, ivec2 hdrEdge, ivec2 beforeEdge) {
    vec3 hdr = max(texelFetch(Sampler0, min(hdrEdge, pixel), 0).rgb, vec3(0.0));
    vec3 before = max(texelFetch(Sampler1, min(beforeEdge, pixel), 0).rgb, vec3(0.0));
    // Measure only positive VFX emissive energy added on top of the untouched host scene.
    vec3 delta = max(hdr - before, vec3(0.0));
    float brightness = max(delta.r, max(delta.g, delta.b));
    float knee = max(forbidden_hex_Knee, 0.0001);
    float soft = clamp(brightness - forbidden_hex_Threshold + knee, 0.0, 2.0 * knee);
    soft = (soft * soft) / (4.0 * knee);
    float contribution = max(brightness - forbidden_hex_Threshold, soft);
    vec3 extracted = delta * (contribution / max(brightness, 0.0001));
    float peak = max(extracted.r, max(extracted.g, extracted.b));
    if (peak > forbidden_hex_MaxLuminance) {
        extracted *= forbidden_hex_MaxLuminance / peak;
    }
    return extracted;
}

float forbidden_hex_karisWeight(vec3 c) {
    return 1.0 / (1.0 + dot(c, vec3(0.2126, 0.7152, 0.0722)));
}

void main() {
    ivec2 hdrEdge = textureSize(Sampler0, 0) - 1;
    ivec2 beforeEdge = textureSize(Sampler1, 0) - 1;
    ivec2 base = ivec2(gl_FragCoord.xy) * 2;
    vec3 c0 = forbidden_hex_extractSample(base, hdrEdge, beforeEdge);
    vec3 c1 = forbidden_hex_extractSample(base + ivec2(1, 0), hdrEdge, beforeEdge);
    vec3 c2 = forbidden_hex_extractSample(base + ivec2(0, 1), hdrEdge, beforeEdge);
    vec3 c3 = forbidden_hex_extractSample(base + ivec2(1, 1), hdrEdge, beforeEdge);

    float w0 = forbidden_hex_karisWeight(c0);
    float w1 = forbidden_hex_karisWeight(c1);
    float w2 = forbidden_hex_karisWeight(c2);
    float w3 = forbidden_hex_karisWeight(c3);
    vec3 color = (c0 * w0 + c1 * w1 + c2 * w2 + c3 * w3) / max(w0 + w1 + w2 + w3, 0.0001);
    fragColor = vec4(color, 1.0);
}
