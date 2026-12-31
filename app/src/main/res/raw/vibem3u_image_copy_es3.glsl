#version 300 es
precision highp float;
uniform sampler2D uTexSampler;
in vec2 vTexSamplingCoord;
out vec4 outColor;
void main() {
  outColor = texture(uTexSampler, vTexSamplingCoord);
}
