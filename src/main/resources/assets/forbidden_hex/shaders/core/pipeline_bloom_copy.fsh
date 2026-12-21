#version 150
uniform sampler2D Sampler0;
in vec2 texCoord0;
out vec4 fragColor;

// Exact 1:1 host scene copy into the full-resolution before-effects probe target.
void main() {
    ivec2 edge = textureSize(Sampler0, 0) - 1;
    ivec2 pixel = clamp(ivec2(gl_FragCoord.xy), ivec2(0), edge);
    fragColor = vec4(texelFetch(Sampler0, pixel, 0).rgb, 0.0);
}
