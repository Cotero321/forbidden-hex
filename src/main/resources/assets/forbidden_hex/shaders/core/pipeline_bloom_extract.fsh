#version 150
uniform sampler2D Sampler0;
in vec2 texCoord0;
out vec4 fragColor;

vec3 downsample() {
    ivec2 edge = textureSize(Sampler0, 0) - 1;
    ivec2 pixel = ivec2(gl_FragCoord.xy) * 2;
    return 0.25 * (texelFetch(Sampler0, pixel, 0).rgb
            + texelFetch(Sampler0, min(edge, pixel + ivec2(1, 0)), 0).rgb
            + texelFetch(Sampler0, min(edge, pixel + ivec2(0, 1)), 0).rgb
            + texelFetch(Sampler0, min(edge, pixel + ivec2(1, 1)), 0).rgb);
}

uniform sampler2D Sampler1;
uniform float forbidden_hex_Threshold;
uniform float forbidden_hex_Knee;
void main() {
    vec3 previous = texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).rgb;
    vec3 color = max(downsample() - previous, vec3(0.0));
    float brightness = max(color.r, max(color.g, color.b));
    float soft = clamp(brightness - forbidden_hex_Threshold + forbidden_hex_Knee, 0.0, 2.0 * forbidden_hex_Knee);
    soft = soft * soft / max(4.0 * forbidden_hex_Knee, 0.0001);
    float contribution = max(brightness - forbidden_hex_Threshold, soft);
    fragColor = vec4(color * contribution / max(brightness, 0.0001), 1.0);
}
