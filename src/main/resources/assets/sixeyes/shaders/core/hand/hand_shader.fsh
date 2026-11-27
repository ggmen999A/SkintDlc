#version 150

uniform sampler2D uTexture;
uniform sampler2D uGlowTexture;
uniform sampler2D uTrailTexture;
uniform sampler2D uGodraysTexture;
uniform vec2 uTexelSize;

uniform vec4 uColor1;
uniform vec4 uColor2;
uniform vec4 uOffColor1;
uniform vec4 uOffColor2;
uniform vec4 uGlintColor;

// x = time, y = styleId (0..9), z = originalMix, w = alpha
uniform vec4 uParams0;
// x = outlineStrength (rim), y = glowStrength, z = shineStrength, w = speed
uniform vec4 uParams1;
// x = renderMode (0..3), y = swingIntensity (0..1), z = damagePulse (0..1), w = fresnelPower
uniform vec4 uParams2;
// x = smartSegmentation (1/0), y = independentHands (1/0), z = offhandStyleId, w = isLeftHandDominant (1/0)
uniform vec4 uParams3;
// x = trailStrength, y = godraysStrength, z = glintMode (-1=off, 0=liquid, 1=runes, 2=plasma), w = glintSpeed
uniform vec4 uParams4;
// x = comboHeat (0..1), y = critProgress (0..1, 1=idle), z = isShieldBlocking (1/0), w = unused
uniform vec4 uCombat;

in vec2 vTexCoord;
out vec4 FragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

vec3 chromaPalette(float t) {
    return 0.52 + 0.48 * cos(6.2831853 * (t + vec3(0.0, 0.33, 0.67)));
}

float handCoverage(vec4 c) {
    return max(c.a, step(0.004, max(max(c.r, c.g), c.b)));
}

void main() {
    vec4 hand = texture(uTexture, vTexCoord);
    float glowEnabled = step(0.005, uParams1.y);
    vec4 halo = glowEnabled > 0.5 ? texture(uGlowTexture, vTexCoord) : vec4(0.0);
    vec4 trail = uParams4.x > 0.01 ? texture(uTrailTexture, vTexCoord) : vec4(0.0);
    vec4 godrays = uParams4.y > 0.01 ? texture(uGodraysTexture, vTexCoord) : vec4(0.0);

    float handCov = handCoverage(hand);
    if (handCov < 0.004 && halo.a < 0.004 && trail.a < 0.004 && godrays.a < 0.004) {
        discard;
    }

    // Determine whether this pixel belongs to offhand side (left vs right)
    bool isOffhandSide = (uParams3.w > 0.5) ? (vTexCoord.x > 0.5) : (vTexCoord.x < 0.5);
    bool useOffhandStyle = (uParams3.y > 0.5) && isOffhandSide;

    float style = useOffhandStyle ? uParams3.z : uParams0.y;
    vec3 c1 = useOffhandStyle ? uOffColor1.rgb : uColor1.rgb;
    vec3 c2 = useOffhandStyle ? uOffColor2.rgb : uColor2.rgb;

    float swing = uParams2.y;
    float dmg = uParams2.z;
    float t = (uParams0.x + swing * 0.40) * max(uParams1.w + swing * 0.80, 0.05);
    float renderMode = uParams2.x;

    // Boost vibrance slightly
    vec3 g1 = vec3(dot(c1, vec3(0.299, 0.587, 0.114)));
    vec3 g2 = vec3(dot(c2, vec3(0.299, 0.587, 0.114)));
    vec3 s1 = clamp(mix(g1, c1, 1.45) * 1.12, 0.0, 1.0);
    vec3 s2 = clamp(mix(g2, c2, 1.45) * 1.12, 0.0, 1.0);

    float aspect = uTexelSize.y / max(uTexelSize.x, 1e-6);
    vec2 uvA = vec2(vTexCoord.x * aspect, vTexCoord.y);
    float diagPhase = uvA.x * 1.75 - uvA.y * 1.35;
    float grad = 0.5 + 0.5 * sin(diagPhase * 3.8 - t * 2.1);
    vec3 baseTheme = mix(s1, s2, grad);

    vec3 rimColor = mix(s2, vec3(1.0), 0.35);
    vec3 glowTint = mix(s1, s2, 0.5 + 0.5 * sin(diagPhase * 2.5 - t * 1.6));
    float covScale = 1.0;

    vec3 shaded = vec3(0.0);

    if (handCov >= 0.004) {
        float origLuma = dot(hand.rgb, vec3(0.299, 0.587, 0.114));
        float dLx = dFdx(origLuma);
        float dLy = dFdy(origLuma);
        float dAx = dFdx(handCov);
        float dAy = dFdy(handCov);
        vec3 normal = normalize(vec3(-(dLx * 3.2 + dAx * 2.2), -(dLy * 3.2 + dAy * 2.2), 1.0));

        // 3D Fresnel factor
        float NdotV = clamp(dot(normal, vec3(0.0, 0.0, 1.0)), 0.0, 1.0);
        float fresnel = pow(1.0 - NdotV, max(uParams2.w, 1.0));

        // Parallax coordinate anchoring
        vec2 parallax = normal.xy * 0.038;
        vec2 uvP = uvA + parallax;

        // 4-tap edge detection
        vec2 eStep = uTexelSize * 1.45;
        vec4 n0 = texture(uTexture, vTexCoord + vec2(-eStep.x,  eStep.y));
        vec4 n1 = texture(uTexture, vTexCoord + vec2( eStep.x,  eStep.y));
        vec4 n2 = texture(uTexture, vTexCoord + vec2(-eStep.x, -eStep.y));
        vec4 n3 = texture(uTexture, vTexCoord + vec2( eStep.x, -eStep.y));

        float aGrad = abs(n0.a - n3.a) + abs(n1.a - n2.a);
        float aMin = min(min(n0.a, n1.a), min(n2.a, n3.a));
        float silhouette = max(aGrad * 0.90, clamp(hand.a - aMin, 0.0, 1.0));

        float l0 = dot(n0.rgb, vec3(0.299, 0.587, 0.114));
        float l1 = dot(n1.rgb, vec3(0.299, 0.587, 0.114));
        float l2 = dot(n2.rgb, vec3(0.299, 0.587, 0.114));
        float l3 = dot(n3.rgb, vec3(0.299, 0.587, 0.114));
        float detailEdge = clamp((abs(l0 - l3) + abs(l1 - l2)) * 1.85 * aMin, 0.0, 1.0);
        float edgeMask = clamp(silhouette * 1.40 + detailEdge * 0.55 + fresnel * 0.75, 0.0, 1.0);

        vec3 effectColor = baseTheme;

        if (style < 0.5) {
            // 0: Neon Surge (High-Voltage Emissive Wireframe & Circuit Laser Edge)
            vec3 darkCore = hand.rgb * 0.08 + s1 * (0.05 + 0.12 * origLuma);
            vec2 np = uvP * 10.5;

            // Dual laser circuit tracks with sharp high-contrast core
            float bandA = exp(-abs(sin(np.x * 0.70 - np.y * 0.55 - t * 2.5)) * 12.0);
            float bandB = exp(-abs(sin(np.x * 0.40 + np.y * 0.85 + t * 1.9)) * 14.0);
            float circuitNode = step(0.92, hash21(floor(np))) * exp(-fract(t * 3.0) * 3.0);

            // Running energy pulses along the 3D silhouette & Fresnel ridges
            float edgePulse = exp(-abs(fract(edgeMask * 3.5 - t * 2.2) - 0.5) * 16.0);
            vec3 wireTone = mix(s1, s2, grad);
            vec3 neonWire = wireTone * (edgeMask * 1.85 + edgePulse * 0.95) + vec3(1.0) * (pow(edgeMask, 3.2) * 1.10);
            vec3 laserArc = wireTone * (bandA * 0.85 + bandB * 0.65) + vec3(1.0) * (bandA * bandB * 0.90 + circuitNode * 0.75);

            effectColor = darkCore + laserArc + neonWire;
            rimColor = mix(wireTone, vec3(1.0), 0.55 + 0.35 * edgePulse);
            glowTint = wireTone;
        } else if (style < 1.5) {
            // 1: Liquid Quicksilver
            vec2 lp = uvP * 7.8;
            vec2 q = vec2(sin(lp.y * 1.45 + t * 1.95 + cos(lp.x * 1.15 - t * 1.35)), cos(lp.x * 1.55 - t * 1.75 + sin(lp.y * 1.25 + t * 1.45)));
            vec2 r = vec2(sin((lp.x + q.x * 1.30) * 1.85 - t * 2.10), cos((lp.y + q.y * 1.30) * 1.95 + t * 1.65));
            float fluid = clamp(0.5 + 0.5 * sin(r.x * 2.15 + r.y * 1.75), 0.0, 1.0);
            float chromeSpec = pow(clamp(1.0 - abs(r.x - r.y) * 0.55, 0.0001, 1.0), 6.5);
            float crestSpec = pow(max(smoothstep(0.60, 1.0, fluid), 0.0001), 3.5);
            vec3 metalBody = mix(s1 * 0.14, mix(s1, s2, 0.75), smoothstep(0.12, 0.88, fluid));
            effectColor = metalBody * (0.42 + 0.90 * origLuma) + mix(s2, vec3(1.0), 0.82) * (chromeSpec * 0.85 + crestSpec * 0.60);
            rimColor = mix(s2, vec3(1.0), 0.65);
        } else if (style < 2.5) {
            // 2: Amethyst Gem
            vec2 cp = uvP * 10.5;
            vec2 ci = floor(cp);
            vec2 cf = fract(cp);
            float d1 = 8.0;
            float d2 = 8.0;
            vec2 bestCell = vec2(0.0);
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 g = vec2(float(x), float(y));
                    vec2 o = vec2(hash21(ci + g), hash21(ci + g + vec2(37.2, 91.7)));
                    o = 0.5 + 0.40 * sin(t * 0.85 + 6.2831853 * o);
                    vec2 diff = g + o - cf;
                    float dist = dot(diff, diff);
                    if (dist < d1) {
                        d2 = d1;
                        d1 = dist;
                        bestCell = ci + g;
                    } else if (dist < d2) {
                        d2 = dist;
                    }
                }
            }
            float facetEdge = 1.0 - smoothstep(0.0, 0.14, sqrt(d2) - sqrt(d1));
            float cellRnd = hash21(bestCell + 19.3);
            float glint = pow(max(0.5 + 0.5 * sin(t * 2.8 + cellRnd * 21.0), 0.0001), 6.0);
            vec3 iceTone = mix(vec3(0.42, 0.88, 1.0), s1, 0.42);
            vec3 diamondTone = mix(iceTone, mix(s2, vec3(0.95, 0.90, 1.0), 0.40), cellRnd);
            effectColor = diamondTone * (0.30 + 0.68 * cellRnd) * (0.50 + 0.72 * origLuma) + vec3(0.92, 0.98, 1.0) * (facetEdge * 0.82 + glint * 0.62);
            rimColor = mix(vec3(0.75, 0.96, 1.0), s2, 0.30);
            glowTint = mix(vec3(0.45, 0.88, 1.0), s1, 0.45);
        } else if (style < 3.5) {
            // 3: Cyber Holo
            float sliceId = floor(vTexCoord.y * 44.0);
            float glitchRand = hash21(vec2(sliceId, floor(t * 11.0)));
            float glitchShift = (glitchRand - 0.90) * 0.22 * step(0.90, glitchRand);
            float scanFine = step(0.30, fract(vTexCoord.y * 105.0 - t * 2.4));
            float scanBar = exp(-abs(fract(vTexCoord.y * 1.35 - t * 0.42) - 0.5) * 18.0);
            float gridX = smoothstep(0.90, 1.0, abs(sin((uvP.x + glitchShift) * 46.0)));
            float gridY = smoothstep(0.90, 1.0, abs(sin(uvP.y * 46.0)));
            float holoGrid = max(gridX, gridY);
            vec3 holoHue = mix(vec3(0.08, 0.92, 1.0), s2, 0.42);
            effectColor = holoHue * (0.24 + 0.56 * origLuma) * (0.42 + 0.58 * scanFine) + mix(holoHue, vec3(1.0), 0.60) * (scanBar * 0.95 + holoGrid * 0.35 + edgeMask * 1.15);
            covScale = (renderMode < 1.5) ? 1.0 : clamp(0.46 + 0.36 * scanFine + scanBar * 0.42 + edgeMask * 0.78, 0.35, 1.0);
            rimColor = mix(vec3(0.20, 0.95, 1.0), s2, 0.35);
            glowTint = holoHue;
        } else if (style < 4.5) {
            // 4: Cosmic Void (Deep Stellar Cosmos, Parallax Starfield & Meteor Streaks)
            vec2 gp = uvP * 8.2 + vec2(t * 0.14, -t * 0.10);
            float n1 = valueNoise(gp);
            float n2 = valueNoise(gp * 2.35 + vec2(n1 * 2.3 - t * 0.18, t * 0.12));
            float n3 = valueNoise(gp * 4.6 + vec2(-t * 0.22, n2 * 1.8));
            float cloud = smoothstep(0.26, 0.88, n1 * 0.45 + n2 * 0.38 + n3 * 0.17);
            vec3 voidBg = vec3(0.012, 0.008, 0.045);
            vec3 cosmicA = mix(vec3(0.48, 0.14, 0.95), s1, 0.45);
            vec3 cosmicB = mix(vec3(0.12, 0.78, 1.0), s2, 0.45);
            vec3 nebulaCol = mix(cosmicA, cosmicB, n2);
            vec3 spaceBase = voidBg + nebulaCol * (cloud * (0.70 + 0.55 * origLuma)) + mix(cosmicB, vec3(1.0, 0.70, 1.0), 0.55) * smoothstep(0.60, 0.95, n3) * 0.85;

            // Two-tier Parallax Starfield (distant micro-stars + prominent twinkling stars with 4-point cross flares)
            vec2 sg1 = uvP * 36.0 + vec2(t * 0.08, -t * 0.04);
            vec2 sc1 = floor(sg1);
            vec2 sl1 = fract(sg1) - 0.5;
            float sr1 = hash21(sc1);
            float stars = 0.0;
            vec3 starColor = vec3(0.90, 0.95, 1.0);
            if (sr1 > 0.68) {
                vec2 sj = (vec2(hash21(sc1 + 11.3), hash21(sc1 + 47.9)) - 0.5) * 0.55;
                vec2 dv = sl1 - sj;
                float d = length(dv);
                float tw = 0.40 + 0.60 * sin(t * 4.5 + sr1 * 50.0);
                float core = smoothstep(0.18, 0.012, d);
                float crossFlare = (exp(-abs(dv.x) * 32.0) * exp(-abs(dv.y) * 5.0) + exp(-abs(dv.y) * 32.0) * exp(-abs(dv.x) * 5.0)) * step(0.82, sr1);
                stars += (core + crossFlare * 1.10) * tw;
                starColor = (sr1 > 0.88) ? mix(vec3(1.0, 0.82, 0.45), cosmicB, 0.40) : vec3(0.90, 0.96, 1.0);
            }

            // Distant faint micro-stars
            vec2 sg2 = uvP * 72.0 + vec2(-t * 0.03, t * 0.02);
            float sr2 = hash21(floor(sg2));
            float microStars = step(0.965, sr2) * (0.35 + 0.35 * sin(t * 3.0 + sr2 * 30.0));

            // Shooting Star / Meteor Streak
            float meteorCycle = fract(t * 0.28);
            vec2 meteorPos = uvP * 2.2 + vec2(meteorCycle * 4.5, -meteorCycle * 3.0) - vec2(1.5, -0.5);
            float meteorLine = exp(-abs(meteorPos.y + meteorPos.x * 0.65) * 65.0) * smoothstep(0.0, 0.25, meteorCycle) * smoothstep(0.75, 0.30, meteorCycle);
            vec3 meteorCol = mix(vec3(1.0, 0.95, 0.80), cosmicB, 0.35) * (meteorLine * 1.6);

            effectColor = spaceBase + starColor * (stars * 1.35) + vec3(0.85, 0.95, 1.0) * microStars + meteorCol;
            rimColor = mix(cosmicA, vec3(0.85, 0.72, 1.0), 0.55);
            glowTint = mix(cosmicA, cosmicB, 0.5 + 0.5 * sin(diagPhase * 2.0 - t));
        } else if (style < 5.5) {
            // 5: Prismatic Chroma (True Thin-Film Iridescent Pearl & Opal Interference)
            // Optical Path Difference (OPD) calculated from 3D surface angle and wave phase
            float viewCos = clamp(normal.z, 0.15, 1.0);
            float filmThickness = 0.55 + 0.45 * sin(diagPhase * 1.8 + uvP.y * 6.0 - t * 0.8);
            float opd = 2.0 * 1.40 * filmThickness * viewCos;

            // Multi-wavelength spectral interference (Red ~650nm, Green ~530nm, Blue ~440nm)
            vec3 lambdaRatios = vec3(1.0, 1.23, 1.48);
            vec3 interference = 0.52 + 0.48 * cos(6.2831853 * (lambdaRatios * opd - t * 0.45));

            // Pearlescent specular highlights on ridges and curves
            float pearlSpec = pow(clamp(fresnel * 1.30, 0.0, 1.0), 3.5);
            float silkWave = diagPhase * 0.45 + 0.14 * sin(uvP.y * 8.0 + t * 1.8) - t * 0.34;
            vec3 prism = chromaPalette(silkWave);
            vec3 pearlBase = mix(prism, interference, 0.65);

            effectColor = pearlBase * (0.50 + 0.75 * origLuma) + vec3(0.95, 0.98, 1.0) * (pearlSpec * 0.95);
            rimColor = chromaPalette(silkWave + 0.20) + vec3(1.0) * (pearlSpec * 0.50);
            glowTint = chromaPalette(diagPhase * 0.38 - t * 0.30);
        } else if (style < 6.5) {
            // 6: Thunderstorm
            vec2 tp = uvP * 12.0;
            float arc1 = abs(sin(tp.x * 0.85 + sin(tp.y * 1.25 + t * 5.0) * 1.4 - t * 3.5));
            float arc2 = abs(cos(tp.y * 0.95 + cos(tp.x * 1.15 - t * 4.2) * 1.4 + t * 2.8));
            float bolt = exp(-min(arc1, arc2) * 16.0);
            float spark = step(0.92, hash21(floor(tp * 2.0 + t * 4.0))) * exp(-abs(sin(t * 8.0)) * 4.0);
            vec3 plasma = mix(vec3(0.35, 0.75, 1.0), s1, 0.4);
            effectColor = s1 * 0.15 + plasma * (bolt * 1.85 + spark * 1.2) + vec3(1.0) * (bolt * bolt * 0.9);
            rimColor = mix(plasma, vec3(1.0), 0.65);
            glowTint = plasma;
        } else if (style < 7.5) {
            // 7: Inferno
            vec2 fp = uvP * 8.5 + vec2(0.0, -t * 1.8);
            float f1 = valueNoise(fp);
            float f2 = valueNoise(fp * 2.1 + vec2(-t * 0.5, t * 1.2));
            float flame = clamp((f1 * 0.6 + f2 * 0.4) * (1.3 - uvA.y * 0.4), 0.0, 1.0);
            vec3 fireCol = mix(vec3(0.15, 0.02, 0.0), vec3(1.0, 0.35, 0.05), smoothstep(0.15, 0.65, flame));
            fireCol = mix(fireCol, vec3(1.0, 0.95, 0.4), smoothstep(0.65, 0.95, flame));
            vec2 ep = uvP * 24.0 + vec2(sin(t * 2.0 + uvP.y * 4.0) * 0.5, -t * 3.0);
            float ember = step(0.95, hash21(floor(ep))) * exp(-fract(ep.y) * 3.0);
            effectColor = fireCol * (0.6 + 0.6 * origLuma) + vec3(1.0, 0.8, 0.2) * (ember * 1.6);
            rimColor = vec3(1.0, 0.55, 0.1);
            glowTint = vec3(1.0, 0.40, 0.05);
        } else if (style < 8.5) {
            // 8: Cyberpunk Glitch (High-End Datamosh Blocks, RGB Channel Aberration & CRT Scanlines)
            float lineTick = floor(uvA.y * 38.0);
            float gRand = hash21(vec2(lineTick, floor(t * 15.0)));
            float gShift = (gRand - 0.86) * 0.24 * step(0.86, gRand);

            // Block-based datamosh artifacts
            vec2 blockCoord = floor(vTexCoord * vec2(28.0, 56.0));
            float blockRand = hash21(blockCoord + floor(t * 12.0));
            float blockShift = (blockRand - 0.92) * 0.15 * step(0.92, blockRand);
            float totalShift = gShift * 0.06 + blockShift * 0.04;

            // Chromatic aberration sample
            vec4 colR = texture(uTexture, vTexCoord + vec2(totalShift * 1.3, 0.0));
            vec4 colG = texture(uTexture, vTexCoord);
            vec4 colB = texture(uTexture, vTexCoord - vec2(totalShift * 1.3, 0.0));
            vec3 splitCol = vec3(colR.r, colG.g, colB.b);

            // CRT scanlines and digital matrix sub-pixel noise
            float scanline = 0.88 + 0.12 * sin(vTexCoord.y * 360.0 + t * 18.0);
            float gridPattern = step(0.35, fract(uvA.x * 42.0)) * step(0.35, fract(uvA.y * 42.0));
            float bitNoise = step(0.96, hash21(floor(uvA * 64.0 + t * 20.0)));

            vec3 cyberCyan = vec3(0.0, 1.0, 0.92);
            vec3 cyberPink = vec3(1.0, 0.08, 0.55);
            vec3 cyberHue = mix(cyberPink, cyberCyan, gRand);

            vec3 glitchCore = mix(splitCol * scanline, cyberHue, 0.45 * step(0.75, gRand));
            effectColor = glitchCore + cyberCyan * (gridPattern * 0.20) + vec3(1.0) * (bitNoise * 0.85);
            rimColor = mix(cyberPink, cyberCyan, gRand) + vec3(1.0) * (step(0.90, gRand) * 0.5);
            glowTint = rimColor;
        } else {
            // 9: Sub-Zero Frost
            vec2 ip = uvP * 11.0;
            float nIce = valueNoise(ip);
            float frostSpikes = abs(sin(ip.x * 2.5 + nIce * 4.0) * cos(ip.y * 2.5 + nIce * 4.0));
            frostSpikes = pow(frostSpikes, 3.5);
            float mist = valueNoise(ip * 0.4 + vec2(t * 0.2, t * 0.15));
            vec3 frostTone = mix(vec3(0.65, 0.90, 1.0), vec3(0.92, 0.98, 1.0), frostSpikes);
            effectColor = s1 * 0.18 + frostTone * (0.45 + 0.55 * origLuma) * (0.8 + 0.4 * mist) + vec3(1.0) * (frostSpikes * 0.9);
            rimColor = vec3(0.70, 0.95, 1.0);
            glowTint = vec3(0.50, 0.85, 1.0);
        }

        // Smart Material Segmentation: Blade gets 100% full effect, handle/skin balances natural detail with rich shader overlay
        float bladeFactor = 1.0;
        if (uParams3.x > 0.5) {
            float maxC = max(hand.r, max(hand.g, hand.b));
            float minC = min(hand.r, min(hand.g, hand.b));
            float delta = maxC - minC;
            float sat = maxC > 0.001 ? delta / maxC : 0.0;
            float isWarm = step(hand.b, hand.g) * step(hand.g, hand.r);
            float woodSkin = isWarm * smoothstep(0.12, 0.45, sat) * (1.0 - smoothstep(0.85, 1.0, origLuma));
            bladeFactor = clamp(1.0 - woodSkin * 0.35, 0.65, 1.0);
        }

        // Render Mode Handling
        if (renderMode < 0.5) {
            shaded = effectColor;
        } else if (renderMode < 1.5) {
            shaded = mix(effectColor, hand.rgb * (0.60 + 0.50 * baseTheme), clamp(uParams0.z, 0.0, 1.0));
        } else if (renderMode < 2.5) {
            shaded = s1 * 0.06 + rimColor * (edgeMask * 1.65 + fresnel * 1.10);
            covScale = clamp(edgeMask * 1.35 + fresnel * 0.75 + 0.12, 0.0, 1.0);
        } else {
            shaded = mix(s1 * 0.22, s2 * 0.40, fresnel) + vec3(1.0) * pow(fresnel, 3.0);
            covScale = clamp(0.28 + 0.72 * fresnel, 0.0, 1.0);
        }

        // Apply Smart Segmentation: blade gets effect, hilt/skin keeps natural detail
        if (uParams3.x > 0.5) {
            vec3 naturalDetail = hand.rgb * (0.70 + 0.30 * origLuma);
            shaded = mix(naturalDetail, shaded, bladeFactor);
        }

        // Custom Enchantment Glint 2.0
        if (uParams4.z >= -0.5) {
            float gSpeed = uParams4.w;
            if (uParams4.z < 0.5) {
                // Mode 0: Liquid Metal
                float glintWave = sin((uvP.x * 2.2 - uvP.y * 1.8) * 8.0 + t * gSpeed * 3.5);
                float glintBand = pow(max(0.5 + 0.5 * glintWave, 0.0001), 4.5);
                shaded += uGlintColor.rgb * (glintBand * 1.5 * bladeFactor);
            } else if (uParams4.z < 1.5) {
                // Mode 1: Runic Glyphs
                vec2 rp = uvP * 16.0;
                float runeGrid = step(0.65, hash21(floor(rp))) * step(0.3, fract(rp.x * 2.0)) * step(0.3, fract(rp.y * 2.0));
                float runePulse = 0.5 + 0.5 * sin(t * gSpeed * 4.0 + hash21(floor(rp)) * 12.0);
                shaded += uGlintColor.rgb * (runeGrid * runePulse * 1.6 * bladeFactor);
            } else {
                // Mode 2: Plasma Discharge
                float spark = exp(-abs(sin(uvP.x * 18.0 + t * gSpeed * 6.0) - cos(uvP.y * 18.0 - t * gSpeed * 5.0)) * 14.0);
                shaded += uGlintColor.rgb * (spark * 1.8 * bladeFactor);
            }
        }

        // Combat Kinetics: Crit Shockwave
        if (uCombat.y < 0.98) {
            float critDist = length(uvP - vec2(0.72, 0.35));
            float critRing = exp(-abs(critDist - uCombat.y * 0.75) * 22.0);
            shaded += vec3(1.0, 0.95, 0.55) * (critRing * 2.4 * (1.0 - uCombat.y));
        }

        // Combat Kinetics: Combo Overheat
        if (uCombat.x > 0.02) {
            vec3 heatCol = mix(vec3(1.0, 0.35, 0.05), vec3(1.0, 0.98, 0.85), smoothstep(0.5, 1.0, uCombat.x));
            shaded = mix(shaded, heatCol, uCombat.x * 0.65 * (0.6 + 0.4 * origLuma));
            rimColor = mix(rimColor, heatCol, uCombat.x * 0.85);
        }

        // Combat Kinetics: Shield Forcefield (Hexagonal energy grid on offhand)
        if (uCombat.z > 0.5 && isOffhandSide) {
            vec2 hp = uvP * 24.0;
            float hex = abs(sin(hp.x * 0.866 + hp.y * 0.5)) + abs(sin(hp.y));
            float hexWire = smoothstep(0.85, 1.0, hex * 0.5);
            shaded += s2 * (hexWire * 1.7);
        }

        // Sweeping glossy sheen
        float shinePos = fract(t * 0.32) * 2.6 - 0.8;
        float shineDist = (uvP.x - uvP.y * 0.65 - shinePos) * 5.2;
        float shineBand = exp(-(shineDist * shineDist));
        shaded += mix(rimColor, vec3(1.0), 0.70) * (shineBand * uParams1.z * 0.55);

        // 3D Fresnel rim outline
        shaded += rimColor * (edgeMask * max(uParams1.x, 0.45) * 0.95);

        // Dynamic reactions
        if (swing > 0.01) {
            shaded += mix(rimColor, vec3(1.0), 0.5) * (swing * 0.85);
        }
        if (dmg > 0.01) {
            vec3 redPulse = vec3(1.0, 0.12, 0.12);
            shaded = mix(shaded, redPulse, dmg * 0.60);
            rimColor = mix(rimColor, redPulse, dmg * 0.80);
        }
    } else {
        if (style >= 5.5 && style < 6.5) {
            glowTint = vec3(0.35, 0.75, 1.0);
        } else if (style >= 6.5 && style < 7.5) {
            glowTint = vec3(1.0, 0.40, 0.05);
        } else if (style >= 7.5 && style < 8.5) {
            glowTint = mix(vec3(1.0, 0.1, 0.5), vec3(0.0, 1.0, 0.9), 0.5);
        } else if (style >= 8.5) {
            glowTint = vec3(0.50, 0.85, 1.0);
        } else if (style >= 4.5 && style < 5.5) {
            glowTint = chromaPalette(diagPhase * 0.38 - t * 0.30);
        } else if (style >= 1.5 && style < 2.5) {
            glowTint = mix(vec3(0.45, 0.88, 1.0), s1, 0.45);
        } else if (style >= 2.5 && style < 3.5) {
            glowTint = mix(vec3(0.08, 0.92, 1.0), s2, 0.42);
        } else if (style >= 3.5 && style < 4.5) {
            glowTint = mix(mix(vec3(0.48, 0.14, 0.95), s1, 0.45), mix(vec3(0.12, 0.78, 1.0), s2, 0.45), 0.5 + 0.5 * sin(diagPhase * 2.0 - t));
        }
    }

    // Blend Weapon Trails
    if (uParams4.x > 0.01 && trail.a > 0.004) {
        shaded += trail.rgb * (uParams4.x * 0.95);
        covScale = max(covScale, trail.a * 0.85);
    }

    // Blend Godrays (Radial Light Shafts)
    if (uParams4.y > 0.01 && godrays.a > 0.004) {
        shaded += godrays.rgb * (uParams4.y * 1.25);
    }

    vec3 outerGlow = mix(glowTint, halo.rgb / max(halo.a, 0.001), 0.25) * (halo.a * uParams1.y * 1.25);

    float cov = clamp(handCov * uParams0.w * covScale, 0.0, 1.0);
    vec3 premulRgb = shaded * cov + outerGlow * (1.0 - cov);
    FragColor = vec4(premulRgb, cov);
}
