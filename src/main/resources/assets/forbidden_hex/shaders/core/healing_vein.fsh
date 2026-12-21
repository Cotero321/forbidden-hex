#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord0;
    float t = uv.x;
    float side = abs(uv.y * 2.0 - 1.0);
    float profile = 0.94 * pow(max(sin(3.14159265 * t), 1.0e-4), 0.82);
    float outline = side - profile;
    float edgeWidth = clamp(fwidth(outline), 0.025, 0.21);
    float silhouette = 1.0 - smoothstep(-edgeWidth, edgeWidth, outline);
    if (silhouette < 0.005) discard;

    float veinCoord = t - side * 0.23;
    float branch = abs(fract(veinCoord * 4.0) - 0.5);
    float branchAa = min(fwidth(veinCoord * 4.0), 0.23);
    float veins = (1.0 - smoothstep(0.07, 0.13 + branchAa, branch))
            * (1.0 - smoothstep(0.20, 0.45, branchAa));
    float stem = 1.0 - smoothstep(0.01, 0.11 + min(fwidth(side), 0.11), side);
    float stream = pow(0.5 + 0.5 * cos(6.2831853 * (veinCoord - VisualTime * 0.83)), 6.0);
    float rim = smoothstep(-0.17, 0.0, outline) * 0.23;
    float light = clamp(stem * (0.14 + 0.40 * stream) + veins * (0.09 + 0.28 * stream) + rim, 0.0, 0.75);
    vec4 base = texture(Sampler0, uv) * vertexColor * ColorModulator;
    vec3 color = mix(base.rgb * (0.60 + 0.17 * (1.0 - uv.y)), vec3(0.95, 1.0, 0.75), light);
    float fog = 1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), vertexDistance);
    fragColor = vec4(color, base.a * silhouette * fog * (0.71 + 0.29 * light));
}
