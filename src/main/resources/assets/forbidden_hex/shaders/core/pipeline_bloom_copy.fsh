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

void main() {
    fragColor = vec4(downsample(), 1.0);
}
