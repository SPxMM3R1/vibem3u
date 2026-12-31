#version 300 es
// Luz suave/noche (curva sobre la luma, adaptada de VibePlayer).
precision highp float;
uniform sampler2D uTexSampler;
uniform int uLevel;
in vec2 vTexSamplingCoord;
out vec4 outColor;

vec3 toGamma(vec3 c) {
  c = clamp(c, 0.0, 1.0);
  vec3 low = c * 4.5;
  vec3 high = 1.099 * pow(c, vec3(0.45)) - 0.099;
  return mix(low, high, step(vec3(0.018), c));
}

vec3 toLinear(vec3 c) {
  c = clamp(c, 0.0, 1.0);
  vec3 low = c / 4.5;
  vec3 high = pow((c + 0.099) / 1.099, vec3(1.0 / 0.45));
  return mix(low, high, step(vec3(0.081), c));
}

void main() {
  vec4 source = texture(uTexSampler, vTexSamplingCoord);
  vec3 rgb = toGamma(source.rgb);
  float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  float power = uLevel == 2 ? 1.22 : 1.08;
  float lifted = 1.0 - pow(max(1.0 - luma, 0.0), power);
  vec3 result = rgb * (lifted / max(luma, 0.0001));
  outColor = vec4(toLinear(clamp(result, 0.0, 1.0)), source.a);
}
