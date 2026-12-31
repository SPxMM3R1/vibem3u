#version 300 es
// Deband SDR propio de VibeM3U: suaviza solo variaciones pequenas de luma (bandas),
// conservando bordes fuertes y la crominancia.
precision highp float;
uniform sampler2D uTexSampler;
uniform vec2 uTexel;
uniform float uThreshold;
uniform float uStrength;
uniform int uRadius;
in vec2 vTexSamplingCoord;
out vec4 outColor;

vec3 toGamma(vec3 c) {
  c = clamp(c, 0.0, 1.0);
  return mix(c * 4.5, 1.099 * pow(c, vec3(0.45)) - 0.099, step(vec3(0.018), c));
}
vec3 toLinear(vec3 c) {
  c = clamp(c, 0.0, 1.0);
  return mix(c / 4.5, pow((c + 0.099) / 1.099, vec3(1.0 / 0.45)), step(vec3(0.081), c));
}
float lumaAt(vec2 uv) {
  return dot(toGamma(texture(uTexSampler, uv).rgb), vec3(0.2126, 0.7152, 0.0722));
}

void main() {
  vec4 center = texture(uTexSampler, vTexSamplingCoord);
  vec3 g = toGamma(center.rgb);
  float base = dot(g, vec3(0.2126, 0.7152, 0.0722));
  float sum = base;
  float weights = 1.0;
  for (int dy = -2; dy <= 2; dy++) {
    for (int dx = -2; dx <= 2; dx++) {
      if (dx == 0 && dy == 0) continue;
      if (abs(dx) > uRadius || abs(dy) > uRadius) continue;
      float sampleLuma = lumaAt(vTexSamplingCoord + vec2(float(dx), float(dy)) * uTexel);
      float spatial = 1.0 / (1.0 + float(dx * dx + dy * dy));
      float range = max(0.0, 1.0 - abs(sampleLuma - base) / uThreshold);
      float weight = spatial * range;
      sum += sampleLuma * weight;
      weights += weight;
    }
  }
  float smoothed = mix(base, sum / weights, uStrength);
  vec3 rgb = g * (smoothed / max(base, 0.02));
  outColor = vec4(toLinear(clamp(rgb, 0.0, 1.0)), center.a);
}
