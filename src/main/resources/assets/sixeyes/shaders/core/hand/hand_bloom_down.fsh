#version 150

uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform float uThreshold;

in vec2 vTexCoord;
out vec4 FragColor;

float handCoverage(vec4 c) {
    return max(c.a, step(0.004, max(max(c.r, c.g), c.b)));
}

void main() {
    vec2 h = uTexelSize;
    // 13-tap Dual Kawase box downsample
    vec4 s0 = texture(uTexture, clamp(vTexCoord + vec2(-h.x, -h.y), 0.0, 1.0));
    vec4 s1 = texture(uTexture, clamp(vTexCoord + vec2( h.x, -h.y), 0.0, 1.0));
    vec4 s2 = texture(uTexture, clamp(vTexCoord + vec2(-h.x,  h.y), 0.0, 1.0));
    vec4 s3 = texture(uTexture, clamp(vTexCoord + vec2( h.x,  h.y), 0.0, 1.0));
    vec4 sc = texture(uTexture, clamp(vTexCoord, 0.0, 1.0));

    vec4 avg = (s0 + s1 + s2 + s3) * 0.125 + sc * 0.5;

    float cov = handCoverage(avg);
    if (cov < 0.002) {
        FragColor = vec4(0.0);
        return;
    }

    vec3 col = avg.rgb;
    if (uThreshold > 0.001) {
        float luma = max(max(col.r, col.g), col.b);
        float knee = uThreshold * 0.5;
        float soft = clamp(luma - uThreshold + knee, 0.0, 2.0 * knee);
        soft = (soft * soft) / (4.0 * knee + 1e-4);
        float factor = max(soft, luma - uThreshold) / max(luma, 1e-4);
        col *= clamp(factor, 0.0, 1.0);
    }

    FragColor = vec4(col, cov);
}
