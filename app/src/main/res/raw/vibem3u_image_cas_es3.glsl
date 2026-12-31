#version 300 es
// Copyright (c) 2020 Advanced Micro Devices, Inc. All rights reserved.
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files (the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions:
//
// The above copyright notice and this permission notice shall be included in
// all copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
// THE SOFTWARE.
//
// CAS (Contrast Adaptive Sharpening), adaptado del shader de VibePlayer/AMD FidelityFX (MIT).
precision highp float;
uniform sampler2D uTexSampler;
uniform vec2 uTexel;
uniform float uSharpening;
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

void main() {
  vec4 center = texture(uTexSampler, vTexSamplingCoord);
  vec2 d = uTexel;
  vec3 a = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2(-d.x, -d.y)).rgb);
  vec3 b = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2( 0.0, -d.y)).rgb);
  vec3 c = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2( d.x, -d.y)).rgb);
  vec3 d0 = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2(-d.x,  0.0)).rgb);
  vec3 e0 = toGamma(center.rgb);
  vec3 f = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2( d.x,  0.0)).rgb);
  vec3 g = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2(-d.x,  d.y)).rgb);
  vec3 h = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2( 0.0,  d.y)).rgb);
  vec3 i = toGamma(texture(uTexSampler, vTexSamplingCoord + vec2( d.x,  d.y)).rgb);

  vec3 mn = min(min(min(d0, e0), min(f, b)), h);
  vec3 mn2 = min(mn, min(min(a, c), min(g, i)));
  mn += mn2;
  vec3 mx = max(max(max(d0, e0), max(f, b)), h);
  vec3 mx2 = max(mx, max(max(a, c), max(g, i)));
  mx += mx2;

  const float CONTRAST = 0.4;
  const float PEAK = -1.0 / (-3.0 * CONTRAST + 8.0);
  vec3 amp = clamp(min(mn, vec3(2.0) - mx) / max(mx, vec3(0.0001)), 0.0, 1.0);
  vec3 w = sqrt(amp) * PEAK;
  vec3 weight = 4.0 * w + 1.0;
  vec3 window = (b + d0) + (f + h);
  vec3 result = clamp((window * w + e0) / max(weight, vec3(0.0001)), 0.0, 1.0);
  vec3 mixed = mix(e0, result, clamp(uSharpening, 0.0, 1.0));
  outColor = vec4(toLinear(clamp(mixed, 0.0, 1.0)), center.a);
}
