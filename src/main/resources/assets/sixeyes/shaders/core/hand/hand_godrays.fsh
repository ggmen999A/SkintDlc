#version 150

uniform sampler2D uTexture;
uniform vec2 uHandCentroid;
uniform float uDensity;
uniform float uWeight;
uniform float uDecay;
uniform float uExposure;

in vec2 vTexCoord;
out vec4 FragColor;

const int NUM_SAMPLES = 14;

void main() {
    vec2 delta = (vTexCoord - uHandCentroid) * (uDensity / float(NUM_SAMPLES));
    vec2 curCoord = vTexCoord;
    float illuminationDecay = 1.0;
    vec4 colorSum = vec4(0.0);

    for (int i = 0; i < NUM_SAMPLES; i++) {
        curCoord -= delta;
        vec4 samp = texture(uTexture, clamp(curCoord, 0.0, 1.0));
        samp *= illuminationDecay * uWeight;
        colorSum += samp;
        illuminationDecay *= uDecay;
    }

    FragColor = colorSum * uExposure;
}
