#version 150

uniform sampler2D uPrevTrail;
uniform sampler2D uCurrentHand;
uniform vec2 uTexelSize;
uniform float uDecay;
uniform float uActive;

in vec2 vTexCoord;
out vec4 FragColor;

void main() {
    vec4 prev = texture(uPrevTrail, vTexCoord) * uDecay;

    if (uActive > 0.01) {
        vec2 shift = uTexelSize * 1.8;
        float r = texture(uCurrentHand, vTexCoord + shift).r;
        float g = texture(uCurrentHand, vTexCoord).g;
        float b = texture(uCurrentHand, vTexCoord - shift).b;
        float a = texture(uCurrentHand, vTexCoord).a;
        vec4 curr = vec4(r, g, b, a);
        FragColor = max(prev, curr);
    } else {
        FragColor = prev;
    }
}
