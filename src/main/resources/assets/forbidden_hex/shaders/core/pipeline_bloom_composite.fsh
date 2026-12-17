#version 150
uniform sampler2D Sampler0;
uniform float forbidden_hex_Intensity;
in vec2 texCoord0;
out vec4 fragColor;
void main() {
    fragColor = vec4(texture(Sampler0, texCoord0).rgb * forbidden_hex_Intensity, 0.0);
}
