#version 150

uniform sampler2D uTexture;
uniform sampler2D uHistory;
uniform float uSaturation;
uniform float uContrast;
uniform float uVibrance;
uniform float uExposure;
uniform float uWarmth;
uniform float uGradeActive;
uniform float uMotionBlur;

in vec2 vTexCoord;
out vec4 FragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec3 color = texture(uTexture, vTexCoord).rgb;

    if (uGradeActive > 0.5) {
        color *= max(uExposure, 0.0);
        color = (color - 0.5) * uContrast + 0.5;
        float luma = dot(color, LUMA);
        color = mix(vec3(luma), color, uSaturation);
        float spread = max(color.r, max(color.g, color.b)) - min(color.r, min(color.g, color.b));
        color = mix(vec3(luma), color, 1.0 + uVibrance * (1.0 - clamp(spread, 0.0, 1.0)));
        color += vec3(uWarmth * 0.05, uWarmth * 0.012, -uWarmth * 0.05);
        color = clamp(color, 0.0, 1.0);
    }

    if (uMotionBlur > 0.001) {
        vec3 history = texture(uHistory, vTexCoord).rgb;
        color = mix(color, history, clamp(uMotionBlur, 0.0, 0.95));
    }

    FragColor = vec4(color, 1.0);
}
