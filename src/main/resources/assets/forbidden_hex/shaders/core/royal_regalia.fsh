#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float forbidden_hex_RegaliaFlow;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord0;
    float cell = abs(fract(uv.x * 5.0 + 0.5) - 0.5);
    float engraved = cell + abs(uv.y - 0.5) * 0.74;
    float pixel = fwidth(engraved);
    float stroke = 1.0 - smoothstep(0.023, 0.065 + min(pixel, 0.06), abs(engraved - 0.27));
    stroke *= 1.0 - smoothstep(0.09, 0.30, pixel);
    float wave = 0.5 + 0.5 * cos(6.2831853 * (uv.x * 1.35 - uv.y * 0.48 - VisualTime * forbidden_hex_RegaliaFlow));
    float highlight = (0.18 * pow(wave, 3.0) + 0.52 * stroke * (0.45 + 0.55 * wave));
    vec4 color = texture(Sampler0, uv) * vertexColor * ColorModulator;
    color.rgb = mix(color.rgb * (0.74 + 0.26 * wave), vec3(0.95, 0.87, 1.0), highlight);
    color.a *= 1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), vertexDistance);
    if (color.a < 0.003) discard;
    fragColor = color;
}