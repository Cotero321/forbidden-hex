#version 150
uniform sampler2D Sampler0;
uniform vec2 forbidden_hex_Texel;
uniform vec2 forbidden_hex_Direction;
in vec2 texCoord0;
out vec4 fragColor;
void main() {
    vec2 stepUv = forbidden_hex_Texel * forbidden_hex_Direction;
    vec3 color = texture(Sampler0, texCoord0).rgb * 0.227027;
    color += (texture(Sampler0, texCoord0 + stepUv * 1.384615).rgb
            + texture(Sampler0, texCoord0 - stepUv * 1.384615).rgb) * 0.316216;
    color += (texture(Sampler0, texCoord0 + stepUv * 3.230769).rgb
            + texture(Sampler0, texCoord0 - stepUv * 3.230769).rgb) * 0.070270;
    fragColor = vec4(color, 1.0);
}
