#version 150

uniform sampler2D uTexture;
uniform vec2 uTexelSize;
uniform float uRadius;

in vec2 vTexCoord;
out vec4 FragColor;

void main() {
    vec2 d = uTexelSize * max(uRadius, 0.5);

    // 9-tap Tent filter for smooth Kawase upsample
    vec4 sum = texture(uTexture, clamp(vTexCoord, 0.0, 1.0)) * 0.25;

    sum += texture(uTexture, clamp(vTexCoord + vec2(-d.x, 0.0), 0.0, 1.0)) * 0.125;
    sum += texture(uTexture, clamp(vTexCoord + vec2( d.x, 0.0), 0.0, 1.0)) * 0.125;
    sum += texture(uTexture, clamp(vTexCoord + vec2(0.0, -d.y), 0.0, 1.0)) * 0.125;
    sum += texture(uTexture, clamp(vTexCoord + vec2(0.0,  d.y), 0.0, 1.0)) * 0.125;

    sum += texture(uTexture, clamp(vTexCoord + vec2(-d.x, -d.y), 0.0, 1.0)) * 0.0625;
    sum += texture(uTexture, clamp(vTexCoord + vec2( d.x, -d.y), 0.0, 1.0)) * 0.0625;
    sum += texture(uTexture, clamp(vTexCoord + vec2(-d.x,  d.y), 0.0, 1.0)) * 0.0625;
    sum += texture(uTexture, clamp(vTexCoord + vec2( d.x,  d.y), 0.0, 1.0)) * 0.0625;

    FragColor = sum;
}
