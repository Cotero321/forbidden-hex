#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float forbidden_hex_FlameSoftness;
uniform float forbidden_hex_FlameExposure;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

vec4 forbidden_hex_flameSample(vec2 uv) {
    vec4 texel = textureLod(Sampler0, uv, 0.0);
    return vec4(texel.rgb * texel.a, texel.a);
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0, 0));
    // Subtexel coverage only: keep the moving pixel tongues and avoid fetching the next atlas sprite.
    vec2 radius = clamp(fwidth(texCoord0) * 0.64, texel * 0.16, texel * 0.48);
    vec4 center = forbidden_hex_flameSample(texCoord0);
    vec4 coverage = (forbidden_hex_flameSample(texCoord0 - radius)
        + forbidden_hex_flameSample(texCoord0 + radius)
        + forbidden_hex_flameSample(texCoord0 + vec2(radius.x, -radius.y))
        + forbidden_hex_flameSample(texCoord0 + vec2(-radius.x, radius.y))) * 0.25;
    vec4 sampleColor = mix(center, coverage, clamp(forbidden_hex_FlameSoftness, 0.0, 1.0));
    vec4 tint = vertexColor * ColorModulator;
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float alpha = sampleColor.a * tint.a * fog;
    if (alpha < 0.016) discard;

    vec3 rgb = sampleColor.rgb * tint.rgb / max(sampleColor.a, 0.001);
    float luminance = dot(rgb, vec3(0.213, 0.715, 0.072));
    // Soft highlight shoulder compresses hot near-white texels rather than making overlapping cards flare.
    float shoulder = 1.0 + 0.25 * smoothstep(0.54, 0.99, luminance);
    rgb *= clamp(forbidden_hex_FlameExposure, 0.3, 1.4) / shoulder;
    fragColor = vec4(rgb, alpha * 0.94);
}
