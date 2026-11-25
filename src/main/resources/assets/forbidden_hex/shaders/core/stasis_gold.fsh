#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;

in vec3 forbidden_hex_ViewPosition;
in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord0;
    vec3 p = forbidden_hex_ViewPosition;
    vec3 n = cross(dFdx(p), dFdy(p));
    n *= inversesqrt(max(dot(n, n), 1e-17));
    float grazing = 1.0 - clamp(abs(dot(n, -p)) / max(length(p), 0.001), 0.0, 1.0);

    float phase = uv.y - uv.x * 0.53 - VisualTime * FlowSpeed;
    float streak = pow(0.5 + 0.5 * cos(6.2831853 * phase), 11.0);
    float bevel = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float edge = 1.0 - smoothstep(0.019, 0.052 + min(fwidth(bevel), 0.06), bevel);
    float engraving = abs(uv.x - 0.5) + abs(uv.y - 0.57) * 0.49;
    float aa = fwidth(engraving);
    float etch = (1.0 - smoothstep(0.012, 0.032 + min(aa, 0.05), abs(engraving - 0.19)))
            * (1.0 - smoothstep(0.07, 0.20, aa));

    vec4 color = texture(Sampler0, uv) * vertexColor * ColorModulator;
    float accents = (0.31 * streak + 0.24 * edge + 0.13 * etch + 0.19 * grazing * grazing) * GlowStrength;
    color.rgb = mix(color.rgb * (0.81 + 0.17 * uv.y), vec3(1.0, 0.89, 0.61), clamp(accents, 0.0, 0.76));
    color.a *= (0.81 + 0.27 * streak + 0.24 * edge + 0.10 * etch + 0.17 * grazing)
            * (1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), vertexDistance));
    if (color.a < 0.003) discard;
    fragColor = color;
}
