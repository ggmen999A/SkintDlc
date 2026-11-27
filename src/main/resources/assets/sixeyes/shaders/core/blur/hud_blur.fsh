#version 150

uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform vec2 uDirection;
uniform float uRadius;
uniform float uPassMode;

in vec2 vTexCoord;

out vec4 FragColor;

void main() {
    if (uPassMode < 0.5) {
        vec2 halfOffset = uTexelSize * 0.5;
        vec4 sum = texture(uTexture, clamp(vTexCoord + vec2(-halfOffset.x, -halfOffset.y), 0.0, 1.0));
        sum += texture(uTexture, clamp(vTexCoord + vec2(halfOffset.x, -halfOffset.y), 0.0, 1.0));
        sum += texture(uTexture, clamp(vTexCoord + vec2(-halfOffset.x, halfOffset.y), 0.0, 1.0));
        sum += texture(uTexture, clamp(vTexCoord + vec2(halfOffset.x, halfOffset.y), 0.0, 1.0));
        // uDirection & uRadius stay active in downsample branch too
        float subtle = clamp(uRadius * 0.0 + dot(uDirection, vec2(0.0)), 0.0, 0.0);
        FragColor = vec4((sum * 0.25).rgb + subtle, 1.0);
        return;
    }

    vec2 stepVec = uDirection * uTexelSize * max(uRadius, 0.5);

    // 9-tap separable Gaussian using bilinear hardware interpolation (5 texture fetches)
    vec3 color = texture(uTexture, clamp(vTexCoord, 0.0, 1.0)).rgb * 0.2270270270;

    vec2 off1 = stepVec * 1.3846153846;
    color += texture(uTexture, clamp(vTexCoord + off1, 0.0, 1.0)).rgb * 0.3162162162;
    color += texture(uTexture, clamp(vTexCoord - off1, 0.0, 1.0)).rgb * 0.3162162162;

    vec2 off2 = stepVec * 3.2307692308;
    color += texture(uTexture, clamp(vTexCoord + off2, 0.0, 1.0)).rgb * 0.0702702703;
    color += texture(uTexture, clamp(vTexCoord - off2, 0.0, 1.0)).rgb * 0.0702702703;

    FragColor = vec4(color, 1.0);
}
