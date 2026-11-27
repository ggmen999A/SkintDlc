#version 150

uniform sampler2D uTexture;
uniform sampler2D uBloomTight;
uniform sampler2D uBloomWide;
uniform float uStrength;
uniform float uHalo;
uniform float uSaturation;

in vec2 vTexCoord;
out vec4 FragColor;

vec3 adjustSaturation(vec3 color, float sat) {
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    return max(mix(vec3(luma), color, sat), vec3(0.0));
}

void main() {
    vec4 base = texture(uTexture, vTexCoord);
    vec3 tight = texture(uBloomTight, vTexCoord).rgb;
    vec3 wide = texture(uBloomWide, vTexCoord).rgb;

    tight = adjustSaturation(tight, uSaturation);
    wide = adjustSaturation(wide, uSaturation);

    vec3 bloom = (tight * 0.85 + wide * 0.7 * max(uHalo, 0.0)) * max(uStrength, 0.0);

    // Additive highlight bloom preserving base scene fidelity
    vec3 combined = base.rgb + bloom;
    FragColor = vec4(clamp(combined, 0.0, 1.0), base.a);
}
