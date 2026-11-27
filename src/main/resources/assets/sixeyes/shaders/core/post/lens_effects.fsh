#version 150

uniform sampler2D uTexture;
uniform float uAberration;
uniform float uVignette;
uniform float uSpeedLines;
uniform float uHealthPulse;

in vec2 vTexCoord;
out vec4 FragColor;

void main() {
    vec2 uv = vTexCoord;
    vec2 center = uv - 0.5;
    float dist = length(center);

    // Chromatic Aberration
    vec3 color;
    if (uAberration > 0.001) {
        vec2 shift = center * (uAberration * 0.02 * dist);
        float r = texture(uTexture, uv - shift).r;
        float g = texture(uTexture, uv).g;
        float b = texture(uTexture, uv + shift).b;
        color = vec3(r, g, b);
    } else {
        color = texture(uTexture, uv).rgb;
    }

    // Dynamic Vignette with Low HP Pulse
    if (uVignette > 0.001 || uHealthPulse > 0.001) {
        float vig = smoothstep(0.8, 0.2, dist * (uVignette + uHealthPulse * 0.4));
        color *= vig;
        if (uHealthPulse > 0.001) {
            color = mix(color, vec3(0.8, 0.05, 0.05), (1.0 - vig) * uHealthPulse * 0.7);
        }
    }

    // Speed lines at borders
    if (uSpeedLines > 0.001) {
        float angle = atan(center.y, center.x);
        float lineNoise = sin(angle * 48.0) * 0.5 + 0.5;
        float edge = smoothstep(0.35, 0.65, dist);
        color += vec3(lineNoise * edge * uSpeedLines * 0.25);
    }

    FragColor = vec4(color, 1.0);
}
