package studio.sonylut.android.gpu

internal object GpuShaders {
    const val VERTEX_SHADER: String = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aTex;
out vec2 vScreenUv;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vScreenUv = aTex;
}
"""

    const val OFFSCREEN_VERTEX_SHADER: String = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vUv = aPos * 0.5 + 0.5;
}
"""

    const val CUBE_GLSL: String = """
ivec3 axisStep(int axis) {
    return ivec3(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
}

vec3 applyCube3D(vec3 rgb) {
    if (uHasLut == 0 || uLutSize < 2) return clamp(rgb, 0.0, 1.0);
    vec3 x = clamp((rgb - uLutMin) / max(uLutMax - uLutMin, vec3(1e-6)), 0.0, 1.0) * float(uLutSize - 1);
    ivec3 low = min(ivec3(floor(x)), ivec3(uLutSize - 2));
    vec3 frac = x - vec3(low);

    int o0 = 0, o1 = 1, o2 = 2;
    float f0 = frac.x, f1 = frac.y, f2 = frac.z;
    if (f1 > f0) { int ti = o0; o0 = o1; o1 = ti; float tf = f0; f0 = f1; f1 = tf; }
    if (f2 > f1) { int ti = o1; o1 = o2; o2 = ti; float tf = f1; f1 = f2; f2 = tf; }
    if (f1 > f0) { int ti = o0; o0 = o1; o1 = ti; float tf = f0; f0 = f1; f1 = tf; }

    vec3 res = texelFetch(uLutTex, low, 0).rgb;
    vec3 prev = res;

    low += axisStep(o0);
    vec3 cur = texelFetch(uLutTex, low, 0).rgb;
    res += f0 * (cur - prev);
    prev = cur;

    low += axisStep(o1);
    cur = texelFetch(uLutTex, low, 0).rgb;
    res += f1 * (cur - prev);
    prev = cur;

    low += axisStep(o2);
    cur = texelFetch(uLutTex, low, 0).rgb;
    res += f2 * (cur - prev);
    return res;
}
"""

    /**
     * Slim single-pass video grading GLSL subset (no photo masks, guided filter textures,
     * detail tiles, or film glow/grain) to keep mobile GPU register pressure minimal.
     */
    const val VIDEO_COLOR_GLSL: String = """
const float PI = 3.14159265358979323846;
const float INV_LN10 = 0.4342944819032518;

float safeCbrt(float x) {
    return x > 0.0 ? pow(x, 1.0 / 3.0) : 0.0;
}

float signedCbrt(float x) {
    return x >= 0.0 ? pow(x, 1.0 / 3.0) : -pow(-x, 1.0 / 3.0);
}

float log10Safe(float x) {
    return log(max(x, 1e-12)) * INV_LN10;
}

float wrapAngleDiff(float a, float b) {
    float d = mod(a - b + PI, 2.0 * PI);
    if (d < 0.0) d += 2.0 * PI;
    return d - PI;
}

float smoothstepUnit(float edge0, float edge1, float x) {
    if (edge1 <= edge0) return x >= edge1 ? 1.0 : 0.0;
    float t = clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

float srgbToLinearScalar(float v) {
    float x = clamp(v, 0.0, 1.0);
    return x <= 0.04045 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4);
}

float linearToSrgbScalar(float v) {
    float x = clamp(v, 0.0, 1.0);
    return x <= 0.0031308 ? 12.92 * x : 1.055 * pow(x, 1.0 / 2.4) - 0.055;
}

vec3 mulRowMat(vec3 r0, vec3 r1, vec3 r2, vec3 v) {
    return vec3(dot(r0, v), dot(r1, v), dot(r2, v));
}

vec3 xyzToSrgbLinear(vec3 xyz) {
    return mulRowMat(
        vec3( 3.240625477320053, -1.537207972210319, -0.498628598698248),
        vec3(-0.968930714729319,  1.875756060885241,  0.041517523842954),
        vec3( 0.055710120445511, -0.204021050598487,  1.056995942254388),
        xyz
    );
}

vec3 srgbLinearToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.4124, 0.3576, 0.1805),
        vec3(0.2126, 0.7152, 0.0722),
        vec3(0.0193, 0.1192, 0.9505),
        rgb
    );
}

vec3 xyzToSlog3Rgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.8467789693, -0.525986123, -0.210545211),
        vec3(-0.4441532629,  1.2594429028, 0.1493999729),
        vec3( 0.0408554212,  0.0156408893, 0.8682072487),
        xyz
    );
}

vec3 slog3RgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.599083920758,  0.248925516115,  0.102446490179),
        vec3( 0.215075820116,  0.885068501744, -0.10014432186),
        vec3(-0.032065849545, -0.027658390679,  1.14878199098),
        rgb
    );
}

vec3 xyzToRec709Linear(vec3 xyz) {
    return mulRowMat(
        vec3( 3.2409699419045226, -1.537383177570094, -0.49861076029300344),
        vec3(-0.9692436362808798,  1.8759675015077206, 0.04155505740717563),
        vec3( 0.05563007969699364, -0.20397695888897655, 1.0569715142428786),
        xyz
    );
}

vec3 rec709LinearToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.41239079926595934, 0.35758433938387796, 0.1804807884018343),
        vec3(0.2126390058715103,  0.7151686787677559,  0.07219231536073371),
        vec3(0.019330818715591825, 0.11919477979462595, 0.9505321522496606),
        rgb
    );
}

vec3 xyzToRec2020Rgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.716651187971268, -0.355670783776392, -0.253366281373660),
        vec3(-0.666684351832489,  1.616481236634939,  0.015768545813911),
        vec3( 0.017639857445311, -0.042770613257809,  0.942103121235474),
        xyz
    );
}

vec3 rec2020RgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.636958048301291, 0.144616903586208, 0.168880975164172),
        vec3(0.262700212011267, 0.677998071518871, 0.059301716469862),
        vec3(0.0,               0.028072693049087, 1.060985057710791),
        rgb
    );
}

vec3 xyzToCanonCinemaRgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.489818274932184, -0.260895902183742, -0.142426521777401),
        vec3(-0.458166574469273,  1.261627783050228,  0.159623631629965),
        vec3(-0.070349667722502,  0.221557667225638,  0.776181603627104),
        xyz
    );
}

vec3 canonCinemaRgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.716049646551520,  0.129683477875740,  0.104722802624412),
        vec3( 0.261261357525555,  0.869642145754960, -0.130903503280514),
        vec3(-0.009676346575021, -0.236481636126349,  1.335215733461248),
        rgb
    );
}

vec3 xyzToVGamutRgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.589011773872393, -0.313204484460220, -0.180964851528006),
        vec3(-0.534052910449158,  1.396011433350184,  0.102457671016582),
        vec3( 0.011179448842978,  0.003194128240851,  0.905535356281219),
        xyz
    );
}

vec3 vGamutRgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.679644469878474,  0.152211412439755,  0.118600044733443),
        vec3( 0.260685550090374,  0.774894463329659, -0.035580013420033),
        vec3(-0.009310198217513, -0.004612467043629,  1.102980416021021),
        rgb
    );
}

vec3 xyzToWorkingRgb(vec3 xyz, int space) {
    if (space == 1) return xyzToSlog3Rgb(xyz);
    if (space == 2) return xyzToRec709Linear(xyz);
    if (space == 3 || space == 4) return xyzToCanonCinemaRgb(xyz);
    if (space == 5 || space == 6 || space == 7 || space == 9) return xyzToRec2020Rgb(xyz);
    if (space == 8) return xyzToVGamutRgb(xyz);
    return xyzToSrgbLinear(xyz);
}

vec3 workingRgbToXyz(vec3 rgb, int space) {
    if (space == 1) return slog3RgbToXyz(rgb);
    if (space == 2) return rec709LinearToXyz(rgb);
    if (space == 3 || space == 4) return canonCinemaRgbToXyz(rgb);
    if (space == 5 || space == 6 || space == 7 || space == 9) return rec2020RgbToXyz(rgb);
    if (space == 8) return vGamutRgbToXyz(rgb);
    return srgbLinearToXyz(rgb);
}

float encodeChannelSpace(float v, int space) {
    if (space == 1) {
        return v >= 0.01125
            ? (420.0 + log10Safe((v + 0.01) / 0.19) * 261.5) / 1023.0
            : (v * (171.2102946929 - 95.0) / 0.01125 + 95.0) / 1023.0;
    }
    if (space == 2) return pow(max(v, 0.0), 1.0 / 2.4);
    if (space == 3) {
        float x = v / 0.9;
        return x < 0.0
            ? -(0.24136077 * log10Safe(-x * 87.09937546 + 1.0) - 0.092864125)
            : 0.24136077 * log10Safe(x * 87.09937546 + 1.0) + 0.092864125;
    }
    if (space == 4) {
        float x = v / 0.9;
        if (x < -0.014) return -0.36726845 * log10Safe(-x * 14.98325 + 1.0) + 0.12783901;
        if (x <= 0.014) return 1.9754798 * x + 0.12512219;
        return 0.36726845 * log10Safe(x * 14.98325 + 1.0) + 0.12240537;
    }
    if (space == 5) {
        return v < 0.328
            ? 0.635386119257087 * signedCbrt(v + 0.0075)
            : 0.1466275659824047 * log(max(v, 1e-12)) + 0.6050830889540567;
    }
    if (space == 6) {
        return v < 0.00089
            ? 8.735631 * v + 0.092864
            : 0.344676 * log10Safe(0.555556 * v + 0.009468) + 0.790453;
    }
    if (space == 7) {
        return v < 0.000889
            ? 8.799461 * v + 0.092864
            : 0.245281 * log10Safe(5.555556 * v + 0.064829) + 0.384316;
    }
    if (space == 8) {
        return v < 0.01
            ? 5.6 * v + 0.125
            : 0.241514 * log10Safe(v + 0.00873) + 0.598206;
    }
    if (space == 9) {
        const float R_0 = -0.05641088;
        const float R_t = 0.01;
        const float sigma = 47.28711236;
        const float beta = 0.00964052;
        const float gamma = 0.08550479;
        const float delta = 0.69336945;
        if (v >= R_t) return gamma * log2(max(v + beta, 1e-12)) + delta;
        if (v >= R_0) { float d = v - R_0; return sigma * d * d; }
        return 0.0;
    }
    return v <= 0.0031308 ? 12.92 * v : 1.055 * pow(max(v, 0.0), 1.0 / 2.4) - 0.055;
}

float decodeChannelSpace(float v, int space) {
    if (space == 1) {
        return v >= 171.2102946929 / 1023.0
            ? pow(10.0, (v * 1023.0 - 420.0) / 261.5) * 0.19 - 0.01
            : (v * 1023.0 - 95.0) * 0.01125 / (171.2102946929 - 95.0);
    }
    if (space == 2) return pow(max(v, 0.0), 2.4);
    if (space == 3) {
        float x = v < 0.092864125
            ? -(pow(10.0, (0.092864125 - v) / 0.24136077) - 1.0) / 87.09937546
            : (pow(10.0, (v - 0.092864125) / 0.24136077) - 1.0) / 87.09937546;
        return x * 0.9;
    }
    if (space == 4) {
        float x;
        if (v < 0.097465473) x = -(pow(10.0, (0.12783901 - v) / 0.36726845) - 1.0) / 14.98325;
        else if (v <= 0.15277891) x = (v - 0.12512219) / 1.9754798;
        else x = (pow(10.0, (v - 0.12240537) / 0.36726845) - 1.0) / 14.98325;
        return x * 0.9;
    }
    if (space == 5) {
        if (v < 0.4418377321603128) {
            float t = v / 0.635386119257087;
            return t * t * t - 0.0075;
        }
        return exp((v - 0.6050830889540567) / 0.1466275659824047);
    }
    if (space == 6) {
        return v < 0.100537775223865
            ? (v - 0.092864) / 8.735631
            : (pow(10.0, (v - 0.790453) / 0.344676) - 0.009468) / 0.555556;
    }
    if (space == 7) {
        return v < 0.100686685370811
            ? (v - 0.092864) / 8.799461
            : (pow(10.0, (v - 0.384316) / 0.245281) - 0.064829) / 5.555556;
    }
    if (space == 8) {
        return v < 0.181
            ? (v - 0.125) / 5.6
            : pow(10.0, (v - 0.598206) / 0.241514) - 0.00873;
    }
    if (space == 9) {
        const float R_0 = -0.05641088;
        const float R_t = 0.01;
        const float sigma = 47.28711236;
        const float beta = 0.00964052;
        const float gamma = 0.08550479;
        const float delta = 0.69336945;
        const float P_t = sigma * (R_t - R_0) * (R_t - R_0);
        if (v >= P_t) return pow(2.0, (v - delta) / gamma) - beta;
        if (v >= 0.0) return sqrt(v / sigma) + R_0;
        return R_0;
    }
    return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4);
}

vec3 encodeSpace(vec3 xyz, int space) {
    vec3 rgb = xyzToWorkingRgb(xyz, space);
    return vec3(
        encodeChannelSpace(rgb.r, space),
        encodeChannelSpace(rgb.g, space),
        encodeChannelSpace(rgb.b, space)
    );
}

vec3 decodeSpace(vec3 rgb, int space) {
    vec3 lin = vec3(
        decodeChannelSpace(rgb.r, space),
        decodeChannelSpace(rgb.g, space),
        decodeChannelSpace(rgb.b, space)
    );
    return workingRgbToXyz(lin, space);
}
""" + CUBE_GLSL + """
vec3 compressGamutLinear(vec3 xyz, int space, float strength) {
    if (strength <= 1e-6) return xyz;
    vec3 rgb = xyzToWorkingRgb(xyz, space);
    float ach = max(rgb.r, max(rgb.g, rgb.b));
    if (ach <= 1e-9) return vec3(0.0);
    float threshold = 1.0 - 0.08 * strength;
    float span = 1.0 - threshold;
    bool changed = false;
    for (int c = 0; c < 3; ++c) {
        float dist = (ach - rgb[c]) / ach;
        if (dist > threshold) {
            float excess = (dist - threshold) / span;
            float compressed = threshold + span * (excess / (1.0 + excess));
            rgb[c] = ach * (1.0 - compressed);
            changed = true;
        }
    }
    if (!changed) return xyz;
    return workingRgbToXyz(rgb, space);
}

vec3 applyHighlightRolloff(vec3 lin, float strength) {
    if (strength <= 1e-6) return clamp(lin, 0.0, 1.0);
    float t = min(1.0, 4.0 * strength);
    float head = 0.28 * strength + 0.12 * t * (2.0 - t);
    float knee = 1.0 - head;
    float peak = max(0.0, max(lin.r, max(lin.g, lin.b)));
    if (peak > knee) {
        float luma = max(0.0, 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b);
        float over = (peak - knee) / ((peak - knee) + head);
        float desat = clamp(0.55 * strength * over, 0.0, 0.75);
        lin = mix(lin, vec3(luma), desat);
    }
    vec3 outLin;
    for (int c = 0; c < 3; ++c) {
        float x = max(0.0, lin[c]);
        if (x <= knee) outLin[c] = x;
        else {
            float d = x - knee;
            outLin[c] = clamp(knee + head * (d / (d + head)), 0.0, 1.0);
        }
    }
    return outLin;
}

vec3 srgbToOklab(vec3 rgb) {
    float lr = srgbToLinearScalar(rgb.r);
    float lg = srgbToLinearScalar(rgb.g);
    float lb = srgbToLinearScalar(rgb.b);
    float l_ = safeCbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb);
    float m_ = safeCbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb);
    float s_ = safeCbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb);
    return vec3(
        clamp(0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_, 0.0, 1.0),
        1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
        0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086758033 * s_
    );
}

vec3 linearAtChroma(float L, vec3 d, float t) {
    vec3 v = vec3(L) + t * d;
    return mulRowMat(
        vec3(4.0767416621, -3.3077115913, 0.2309699292),
        vec3(-1.2684380046, 2.6097574011, -0.3413193965),
        vec3(-0.0041960863, -0.7034186147, 1.7076147010), v * v * v);
}

float gamutMargin(vec3 c, float relief) {
    return min(min(c.r + relief * c.g, min(c.g, c.b)), 1.0 - max(c.r, max(c.g, c.b)));
}

vec3 oklabToSrgbGamutSafe(float lightness, float a, float b) {
    float L = clamp(lightness, 0.0, 1.0);
    if (L == 0.0 || L == 1.0) return vec3(L);
    vec3 d = vec3(0.3963377774 * a + 0.2158037573 * b, -0.1055613458 * a - 0.0638541728 * b,
                  -0.0894841775 * a - 1.2914855480 * b);
    vec3 rgb = linearAtChroma(L, d, 1.0);
    if (gamutMargin(rgb, 0.0) < -1e-7) {
        float relief = b < 0.0 ? 0.10 * smoothstep(-0.120, -0.104, a / -b) : 0.0;
        if (gamutMargin(rgb, relief) < 0.0) {
            float lo = 0.0, hi = 1.0;
            vec3 inside = vec3(L * L * L), outside = rgb;
            for (int i = 0; i < 10; ++i) {
                float mid = 0.5 * (lo + hi);
                vec3 candidate = linearAtChroma(L, d, mid);
                if (gamutMargin(candidate, relief) >= 0.0) { lo = mid; inside = candidate; }
                else { hi = mid; outside = candidate; }
            }
            float fraction = 1.0;
            for (int c = 0; c < 3; ++c) {
                float x = inside[c] + (c == 0 ? relief * inside.g : 0.0);
                float y = outside[c] + (c == 0 ? relief * outside.g : 0.0);
                if (y < 0.0) fraction = min(fraction, x / (x - y));
                if (outside[c] > 1.0) fraction = min(fraction, (1.0 - inside[c]) / (outside[c] - inside[c]));
            }
            rgb = linearAtChroma(L, d, lo + (hi - lo) * fraction);
        }
    }
    return vec3(linearToSrgbScalar(rgb.r), linearToSrgbScalar(rgb.g), linearToSrgbScalar(rgb.b));
}

vec3 applyLocalHighlightsShadows(vec3 srgb, float baseLuma, float highlights, float shadows) {
    if (abs(highlights) <= 1e-6 && abs(shadows) <= 1e-6) return srgb;
    vec3 lab = srgbToOklab(srgb);
    float lRef = clamp(baseLuma, 0.0, 1.0);
    float hiWeight = pow(smoothstepUnit(0.42, 0.95, lRef), 1.2);
    float shWeight = pow(1.0 - smoothstepUnit(0.04, 0.56, lRef), 1.2);
    float deltaL = highlights * 0.24 * hiWeight * (1.0 - lab.x * 0.35) +
                   shadows * 0.28 * shWeight * (1.0 - lab.x * 0.50);
    float newL = clamp(lab.x + deltaL, 0.0, 1.0);
    float chromaScale = clamp(1.0 + 0.12 * deltaL, 0.75, 1.25);
    return oklabToSrgbGamutSafe(newL, lab.y * chromaScale, lab.z * chromaScale);
}

vec3 adjustToneV2(vec3 rgb, float contrast, float saturation, float vibrance, float colorDensity) {
    if (contrast == 1.0 && saturation == 1.0 && vibrance == 0.0 && colorDensity == 0.0) return rgb;
    if (contrast > 1.0) {
        float k = (contrast - 1.0) * 9.6;
        if (k > 1e-6) {
            float s0 = 1.0 / (1.0 + exp(0.5 * k));
            float span = 1.0 - 2.0 * s0;
            vec3 x = clamp(rgb, 0.0, 1.0);
            vec3 sx = 1.0 / (1.0 + exp(-k * (x - 0.5)));
            rgb = clamp((sx - s0) / span, 0.0, 1.0);
        }
    } else if (contrast < 1.0) {
        float a = (1.0 - contrast) * 0.14;
        vec3 x = clamp(rgb, 0.0, 1.0);
        rgb = clamp(x + a * sin((2.0 * PI) * x), 0.0, 1.0);
    }
    if (saturation == 1.0 && vibrance == 0.0 && colorDensity == 0.0) return rgb;
    vec3 lab = srgbToOklab(rgb);
    float L = lab.x, a = lab.y, b = lab.z;
    if (saturation == 0.0) {
        float mono = linearToSrgbScalar(L * L * L);
        return vec3(mono);
    }
    float chroma = length(vec2(a, b));
    if (chroma > 1e-8) {
        float vibScale = 1.0;
        if (vibrance != 0.0) {
            float lowChromaWeight = 1.0 - clamp(chroma / 0.32, 0.0, 1.0);
            float skinProtect = 1.0;
            if (vibrance > 0.0) {
                float dHue = wrapAngleDiff(atan(b, a), 0.85);
                skinProtect = 1.0 - 0.65 * exp(-(dHue * dHue) / (2.0 * 0.35 * 0.35));
            }
            vibScale = 1.0 + vibrance * (0.35 + 0.65 * lowChromaWeight) * skinProtect;
        }
        float chromaScale = max(0.0, saturation * vibScale);
        a *= chromaScale;
        b *= chromaScale;
    }
    return oklabToSrgbGamutSafe(L, a, b);
}
"""

    private const val HDR_CODEC_GLSL: String = """
vec3 encodeGlowHdr(vec3 c, int hdrEncode) {
    vec3 safe = max(c, vec3(0.0));
    if (hdrEncode == 0) return safe;
    return safe / (vec3(1.0) + safe);
}

vec3 decodeGlowHdr(vec3 c, int hdrEncode) {
    vec3 safe = max(c, vec3(0.0));
    if (hdrEncode == 0) return safe;
    vec3 clamped = min(safe, vec3(0.9995));
    return clamped / max(vec3(1.0) - clamped, vec3(1e-4));
}
"""

    private const val COMMON_COLOR_UNIFORMS_AND_FUNCTIONS: String = """
uniform sampler2D uBaseTex;
uniform sampler2D uDetailTileTex;
uniform sampler3D uLutTex;
uniform sampler2D uGuidedTex;
uniform sampler2DArray uMaskGuideTex;

uniform int uHasBase;
uniform int uIsRaw;
uniform int uHasDetailTile;
uniform vec4 uDetailTileRect; // u0, v0, u1, v1
uniform vec2 uBaseTexelSize;
uniform int uBaseDownsample2x2;

uniform int uHasLut;
uniform int uLutSize;
uniform vec3 uLutMin;
uniform vec3 uLutMax;

uniform int uHasGuided;
uniform int uHasMaskGuide;
uniform float uMaskLowCut[6];
uniform float uMaskHighCut[6];

uniform int uInputSpace;   // 0=sRGB, 1=S-Log3, 3=C-Log2, 4=C-Log3, 5=N-Log, 6=F-Log, 7=F-Log2, 8=V-Log, 9=Apple Log
uniform int uOutputSpace;  // 0=sRGB, 2=Gamma2.4
uniform int uPipelineVersion; // 1 or 2

uniform float uStrength;
uniform float uExposure;
uniform float uContrast;
uniform float uSaturation;
uniform float uVibrance;
uniform float uColorDensity;
uniform float uHighlightRolloff;
uniform float uGamutCompression;
uniform float uHighlights;
uniform float uShadows;

uniform int uApplyWb;
uniform mat3 uWbMatrix;

uniform int uHslNeutral;
uniform vec3 uHslSkin;
uniform vec3 uHslSky;
uniform vec3 uHslFoliage;

uniform int uMaskCount;
uniform int uOverlayMaskIndex;
uniform vec4 uMaskMeta[8];  // x=kind, y=enabled, z=inverted, w=opacity
uniform vec4 uMaskGeo[8];   // x0, y0, x1, y1
uniform vec4 uMaskToneA[8]; // feather, exposure, contrast, saturation
uniform vec4 uMaskToneB[8]; // highlights, shadows, hasWb, unused
uniform mat3 uMaskWb[8];

const float PI = 3.14159265358979323846;
const float INV_LN10 = 0.4342944819032518;

float safeCbrt(float x) {
    return x > 0.0 ? pow(x, 1.0 / 3.0) : 0.0;
}

float wrapAngleDiff(float a, float b) {
    float d = mod(a - b + PI, 2.0 * PI);
    if (d < 0.0) d += 2.0 * PI;
    return d - PI;
}

float smoothstepUnit(float edge0, float edge1, float x) {
    if (edge1 <= edge0) return x >= edge1 ? 1.0 : 0.0;
    float t = clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

float srgbToLinearScalar(float v) {
    float x = clamp(v, 0.0, 1.0);
    return x <= 0.04045 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4);
}

float srgbToLinearUnclamped(float v) {
    float x = max(v, 0.0);
    return x <= 0.04045 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4);
}

float linearToSrgbScalar(float v) {
    float x = clamp(v, 0.0, 1.0);
    return x <= 0.0031308 ? 12.92 * x : 1.055 * pow(x, 1.0 / 2.4) - 0.055;
}

vec3 mulRowMat(vec3 r0, vec3 r1, vec3 r2, vec3 v) {
    return vec3(dot(r0, v), dot(r1, v), dot(r2, v));
}

vec3 xyzToSrgbLinear(vec3 xyz) {
    return mulRowMat(
        vec3( 3.240625477320053, -1.537207972210319, -0.498628598698248),
        vec3(-0.968930714729319,  1.875756060885241,  0.041517523842954),
        vec3( 0.055710120445511, -0.204021050598487,  1.056995942254388),
        xyz
    );
}

vec3 srgbLinearToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.4124, 0.3576, 0.1805),
        vec3(0.2126, 0.7152, 0.0722),
        vec3(0.0193, 0.1192, 0.9505),
        rgb
    );
}

vec3 xyzToSlog3Rgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.8467789693, -0.525986123, -0.210545211),
        vec3(-0.4441532629,  1.2594429028, 0.1493999729),
        vec3( 0.0408554212,  0.0156408893, 0.8682072487),
        xyz
    );
}

vec3 slog3RgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.599083920758,  0.248925516115,  0.102446490179),
        vec3( 0.215075820116,  0.885068501744, -0.10014432186),
        vec3(-0.032065849545, -0.027658390679,  1.14878199098),
        rgb
    );
}

vec3 xyzToRec709Linear(vec3 xyz) {
    return mulRowMat(
        vec3( 3.2409699419045226, -1.537383177570094, -0.49861076029300344),
        vec3(-0.9692436362808798,  1.8759675015077206, 0.04155505740717563),
        vec3( 0.05563007969699364, -0.20397695888897655, 1.0569715142428786),
        xyz
    );
}

vec3 rec709LinearToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.41239079926595934, 0.35758433938387796, 0.1804807884018343),
        vec3(0.2126390058715103,  0.7151686787677559,  0.07219231536073371),
        vec3(0.019330818715591825, 0.11919477979462595, 0.9505321522496606),
        rgb
    );
}

vec3 xyzToRec2020Rgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.716651187971268, -0.355670783776392, -0.253366281373660),
        vec3(-0.666684351832489,  1.616481236634939,  0.015768545813911),
        vec3( 0.017639857445311, -0.042770613257809,  0.942103121235474),
        xyz
    );
}

vec3 rec2020RgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3(0.636958048301291, 0.144616903586208, 0.168880975164172),
        vec3(0.262700212011267, 0.677998071518871, 0.059301716469862),
        vec3(0.0,               0.028072693049087, 1.060985057710791),
        rgb
    );
}

vec3 xyzToCanonCinemaRgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.489818274932184, -0.260895902183742, -0.142426521777401),
        vec3(-0.458166574469273,  1.261627783050228,  0.159623631629965),
        vec3(-0.070349667722502,  0.221557667225638,  0.776181603627104),
        xyz
    );
}

vec3 canonCinemaRgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.716049646551520,  0.129683477875740,  0.104722802624412),
        vec3( 0.261261357525555,  0.869642145754960, -0.130903503280514),
        vec3(-0.009676346575021, -0.236481636126349,  1.335215733461248),
        rgb
    );
}

vec3 xyzToVGamutRgb(vec3 xyz) {
    return mulRowMat(
        vec3( 1.589011773872393, -0.313204484460220, -0.180964851528006),
        vec3(-0.534052910449158,  1.396011433350184,  0.102457671016582),
        vec3( 0.011179448842978,  0.003194128240851,  0.905535356281219),
        xyz
    );
}

vec3 vGamutRgbToXyz(vec3 rgb) {
    return mulRowMat(
        vec3( 0.679644469878474,  0.152211412439755,  0.118600044733443),
        vec3( 0.260685550090374,  0.774894463329659, -0.035580013420033),
        vec3(-0.009310198217513, -0.004612467043629,  1.102980416021021),
        rgb
    );
}

float signedCbrt(float x) {
    return x >= 0.0 ? pow(x, 1.0 / 3.0) : -pow(-x, 1.0 / 3.0);
}

float log10Safe(float x) {
    return log(max(x, 1e-12)) * INV_LN10;
}

vec3 xyzToWorkingRgb(vec3 xyz, int space) {
    if (space == 1) return xyzToSlog3Rgb(xyz);
    if (space == 2) return xyzToRec709Linear(xyz);
    if (space == 3 || space == 4) return xyzToCanonCinemaRgb(xyz);
    if (space == 5 || space == 6 || space == 7 || space == 9) return xyzToRec2020Rgb(xyz);
    if (space == 8) return xyzToVGamutRgb(xyz);
    return xyzToSrgbLinear(xyz);
}

vec3 workingRgbToXyz(vec3 rgb, int space) {
    if (space == 1) return slog3RgbToXyz(rgb);
    if (space == 2) return rec709LinearToXyz(rgb);
    if (space == 3 || space == 4) return canonCinemaRgbToXyz(rgb);
    if (space == 5 || space == 6 || space == 7 || space == 9) return rec2020RgbToXyz(rgb);
    if (space == 8) return vGamutRgbToXyz(rgb);
    return srgbLinearToXyz(rgb);
}

float encodeChannelSpace(float v, int space) {
    if (space == 1) {
        return v >= 0.01125
            ? (420.0 + log10Safe((v + 0.01) / 0.19) * 261.5) / 1023.0
            : (v * (171.2102946929 - 95.0) / 0.01125 + 95.0) / 1023.0;
    }
    if (space == 2) {
        return pow(max(v, 0.0), 1.0 / 2.4);
    }
    if (space == 3) {
        float x = v / 0.9;
        return x < 0.0
            ? -(0.24136077 * log10Safe(-x * 87.09937546 + 1.0) - 0.092864125)
            : 0.24136077 * log10Safe(x * 87.09937546 + 1.0) + 0.092864125;
    }
    if (space == 4) {
        float x = v / 0.9;
        if (x < -0.014) return -0.36726845 * log10Safe(-x * 14.98325 + 1.0) + 0.12783901;
        if (x <= 0.014) return 1.9754798 * x + 0.12512219;
        return 0.36726845 * log10Safe(x * 14.98325 + 1.0) + 0.12240537;
    }
    if (space == 5) {
        return v < 0.328
            ? 0.635386119257087 * signedCbrt(v + 0.0075)
            : 0.1466275659824047 * log(max(v, 1e-12)) + 0.6050830889540567;
    }
    if (space == 6) {
        return v < 0.00089
            ? 8.735631 * v + 0.092864
            : 0.344676 * log10Safe(0.555556 * v + 0.009468) + 0.790453;
    }
    if (space == 7) {
        return v < 0.000889
            ? 8.799461 * v + 0.092864
            : 0.245281 * log10Safe(5.555556 * v + 0.064829) + 0.384316;
    }
    if (space == 8) {
        return v < 0.01
            ? 5.6 * v + 0.125
            : 0.241514 * log10Safe(v + 0.00873) + 0.598206;
    }
    if (space == 9) {
        const float R_0 = -0.05641088;
        const float R_t = 0.01;
        const float sigma = 47.28711236;
        const float beta = 0.00964052;
        const float gamma = 0.08550479;
        const float delta = 0.69336945;
        if (v >= R_t) return gamma * log2(max(v + beta, 1e-12)) + delta;
        if (v >= R_0) { float d = v - R_0; return sigma * d * d; }
        return 0.0;
    }
    return v <= 0.0031308 ? 12.92 * v : 1.055 * pow(max(v, 0.0), 1.0 / 2.4) - 0.055;
}

float decodeChannelSpace(float v, int space) {
    if (space == 1) {
        return v >= 171.2102946929 / 1023.0
            ? pow(10.0, (v * 1023.0 - 420.0) / 261.5) * 0.19 - 0.01
            : (v * 1023.0 - 95.0) * 0.01125 / (171.2102946929 - 95.0);
    }
    if (space == 2) {
        return pow(max(v, 0.0), 2.4);
    }
    if (space == 3) {
        float x = v < 0.092864125
            ? -(pow(10.0, (0.092864125 - v) / 0.24136077) - 1.0) / 87.09937546
            : (pow(10.0, (v - 0.092864125) / 0.24136077) - 1.0) / 87.09937546;
        return x * 0.9;
    }
    if (space == 4) {
        float x;
        if (v < 0.097465473) x = -(pow(10.0, (0.12783901 - v) / 0.36726845) - 1.0) / 14.98325;
        else if (v <= 0.15277891) x = (v - 0.12512219) / 1.9754798;
        else x = (pow(10.0, (v - 0.12240537) / 0.36726845) - 1.0) / 14.98325;
        return x * 0.9;
    }
    if (space == 5) {
        if (v < 0.4418377321603128) {
            float t = v / 0.635386119257087;
            return t * t * t - 0.0075;
        }
        return exp((v - 0.6050830889540567) / 0.1466275659824047);
    }
    if (space == 6) {
        return v < 0.100537775223865
            ? (v - 0.092864) / 8.735631
            : (pow(10.0, (v - 0.790453) / 0.344676) - 0.009468) / 0.555556;
    }
    if (space == 7) {
        return v < 0.100686685370811
            ? (v - 0.092864) / 8.799461
            : (pow(10.0, (v - 0.384316) / 0.245281) - 0.064829) / 5.555556;
    }
    if (space == 8) {
        return v < 0.181
            ? (v - 0.125) / 5.6
            : pow(10.0, (v - 0.598206) / 0.241514) - 0.00873;
    }
    if (space == 9) {
        const float R_0 = -0.05641088;
        const float R_t = 0.01;
        const float sigma = 47.28711236;
        const float beta = 0.00964052;
        const float gamma = 0.08550479;
        const float delta = 0.69336945;
        const float P_t = sigma * (R_t - R_0) * (R_t - R_0);
        if (v >= P_t) return pow(2.0, (v - delta) / gamma) - beta;
        if (v >= 0.0) return sqrt(v / sigma) + R_0;
        return R_0;
    }
    return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4);
}

vec3 encodeSpace(vec3 xyz, int space) {
    vec3 rgb = xyzToWorkingRgb(xyz, space);
    return vec3(
        encodeChannelSpace(rgb.r, space),
        encodeChannelSpace(rgb.g, space),
        encodeChannelSpace(rgb.b, space)
    );
}

vec3 decodeSpace(vec3 rgb, int space) {
    vec3 lin = vec3(
        decodeChannelSpace(rgb.r, space),
        decodeChannelSpace(rgb.g, space),
        decodeChannelSpace(rgb.b, space)
    );
    return workingRgbToXyz(lin, space);
}

""" + CUBE_GLSL + """

vec3 compressGamutLinear(vec3 xyz, int space, float strength) {
    if (strength <= 1e-6) return xyz;
    vec3 rgb = xyzToWorkingRgb(xyz, space);
    float ach = max(rgb.r, max(rgb.g, rgb.b));
    if (ach <= 1e-9) return vec3(0.0);
    float threshold = 1.0 - 0.08 * strength;
    float span = 1.0 - threshold;
    bool changed = false;
    for (int c = 0; c < 3; ++c) {
        float dist = (ach - rgb[c]) / ach;
        if (dist > threshold) {
            float excess = (dist - threshold) / span;
            float compressed = threshold + span * (excess / (1.0 + excess));
            rgb[c] = ach * (1.0 - compressed);
            changed = true;
        }
    }
    if (!changed) return xyz;
    return workingRgbToXyz(rgb, space);
}

vec3 applyHighlightRolloff(vec3 lin, float strength) {
    if (strength <= 1e-6) return clamp(lin, 0.0, 1.0);
    float t = min(1.0, 4.0 * strength);
    float head = 0.28 * strength + 0.12 * t * (2.0 - t);
    float knee = 1.0 - head;
    float peak = max(0.0, max(lin.r, max(lin.g, lin.b)));
    if (peak > knee) {
        float luma = max(0.0, 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b);
        float over = (peak - knee) / ((peak - knee) + head);
        float desat = clamp(0.55 * strength * over, 0.0, 0.75);
        lin = mix(lin, vec3(luma), desat);
    }
    vec3 outLin;
    for (int c = 0; c < 3; ++c) {
        float x = max(0.0, lin[c]);
        if (x <= knee) outLin[c] = x;
        else {
            float d = x - knee;
            outLin[c] = clamp(knee + head * (d / (d + head)), 0.0, 1.0);
        }
    }
    return outLin;
}

vec3 srgbToOklab(vec3 rgb) {
    float lr = srgbToLinearScalar(rgb.r);
    float lg = srgbToLinearScalar(rgb.g);
    float lb = srgbToLinearScalar(rgb.b);
    float l_ = safeCbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb);
    float m_ = safeCbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb);
    float s_ = safeCbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb);
    return vec3(
        clamp(0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_, 0.0, 1.0),
        1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
        0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086758033 * s_
    );
}

// Keep this projection in sync with color_core.cpp, including the blue cusp.
vec3 linearAtChroma(float L, vec3 d, float t) {
    vec3 v = vec3(L) + t * d;
    return mulRowMat(
        vec3(4.0767416621, -3.3077115913, 0.2309699292),
        vec3(-1.2684380046, 2.6097574011, -0.3413193965),
        vec3(-0.0041960863, -0.7034186147, 1.7076147010), v * v * v);
}

float gamutMargin(vec3 c, float relief) {
    return min(min(c.r + relief * c.g, min(c.g, c.b)), 1.0 - max(c.r, max(c.g, c.b)));
}

vec3 oklabToSrgbGamutSafe(float lightness, float a, float b) {
    float L = clamp(lightness, 0.0, 1.0);
    if (L == 0.0 || L == 1.0) return vec3(L);
    vec3 d = vec3(0.3963377774 * a + 0.2158037573 * b, -0.1055613458 * a - 0.0638541728 * b,
                  -0.0894841775 * a - 1.2914855480 * b);
    vec3 rgb = linearAtChroma(L, d, 1.0);
    if (gamutMargin(rgb, 0.0) < -1e-7) {
        float relief = b < 0.0 ? 0.10 * smoothstep(-0.120, -0.104, a / -b) : 0.0;
        if (gamutMargin(rgb, relief) < 0.0) {
            float lo = 0.0, hi = 1.0;
            vec3 inside = vec3(L * L * L), outside = rgb;
            for (int i = 0; i < 10; ++i) {
                float mid = 0.5 * (lo + hi);
                vec3 candidate = linearAtChroma(L, d, mid);
                if (gamutMargin(candidate, relief) >= 0.0) { lo = mid; inside = candidate; }
                else { hi = mid; outside = candidate; }
            }
            float fraction = 1.0;
            for (int c = 0; c < 3; ++c) {
                float x = inside[c] + (c == 0 ? relief * inside.g : 0.0);
                float y = outside[c] + (c == 0 ? relief * outside.g : 0.0);
                if (y < 0.0) fraction = min(fraction, x / (x - y));
                if (outside[c] > 1.0) fraction = min(fraction, (1.0 - inside[c]) / (outside[c] - inside[c]));
            }
            rgb = linearAtChroma(L, d, lo + (hi - lo) * fraction);
        }
    }
    return vec3(linearToSrgbScalar(rgb.r), linearToSrgbScalar(rgb.g), linearToSrgbScalar(rgb.b));
}

vec3 adjustToneV1(vec3 rgb, float contrast, float saturation) {
    if (contrast == 1.0 && saturation == 1.0) return rgb;
    rgb = (rgb - 0.5) * contrast + 0.5;
    float luma = 0.2126 * rgb.r + 0.7152 * rgb.g + 0.0722 * rgb.b;
    return clamp(vec3(luma) + (rgb - vec3(luma)) * saturation, 0.0, 1.0);
}

vec3 adjustToneV2(vec3 rgb, float contrast, float saturation, float vibrance, float colorDensity) {
    if (contrast == 1.0 && saturation == 1.0 && vibrance == 0.0 && colorDensity == 0.0) return rgb;
    if (contrast > 1.0) {
        float k = (contrast - 1.0) * 9.6;
        if (k > 1e-6) {
            float s0 = 1.0 / (1.0 + exp(0.5 * k));
            float span = 1.0 - 2.0 * s0;
            vec3 x = clamp(rgb, 0.0, 1.0);
            vec3 sx = 1.0 / (1.0 + exp(-k * (x - 0.5)));
            rgb = clamp((sx - s0) / span, 0.0, 1.0);
        }
    } else if (contrast < 1.0) {
        float a = (1.0 - contrast) * 0.14;
        vec3 x = clamp(rgb, 0.0, 1.0);
        rgb = clamp(x + a * sin((2.0 * PI) * x), 0.0, 1.0);
    }
    if (saturation == 1.0 && vibrance == 0.0 && colorDensity == 0.0) return rgb;
    vec3 lab = srgbToOklab(rgb);
    float L = lab.x, a = lab.y, b = lab.z;
    if (saturation == 0.0) {
        float mono = linearToSrgbScalar(L * L * L);
        return vec3(mono);
    }
    float chroma = length(vec2(a, b));
    if (chroma > 1e-8) {
        float vibScale = 1.0;
        if (vibrance != 0.0) {
            float lowChromaWeight = 1.0 - clamp(chroma / 0.32, 0.0, 1.0);
            float skinProtect = 1.0;
            if (vibrance > 0.0) {
                float dHue = wrapAngleDiff(atan(b, a), 0.85);
                skinProtect = 1.0 - 0.65 * exp(-(dHue * dHue) / (2.0 * 0.35 * 0.35));
            }
            vibScale = 1.0 + vibrance * (0.35 + 0.65 * lowChromaWeight) * skinProtect;
        }
        float chromaScale = max(0.0, saturation * vibScale);
        a *= chromaScale;
        b *= chromaScale;
        if (colorDensity > 0.0) {
            float newChroma = chroma * chromaScale;
            float densityWeight = min(1.0, newChroma / 0.22);
            L = clamp(L * (1.0 - colorDensity * 0.55 * densityWeight * (1.0 - 0.30 * L)), 0.0, 1.0);
        }
    }
    return oklabToSrgbGamutSafe(L, a, b);
}

vec3 applyMemoryHsl(vec3 srgb) {
    if (uHslNeutral != 0) return srgb;
    vec3 lab = srgbToOklab(srgb);
    float L = lab.x, a = lab.y, b = lab.z;
    float chroma = length(vec2(a, b));
    float chromaGuard = smoothstepUnit(0.015, 0.055, chroma);
    if (chromaGuard <= 1e-6) return srgb;
    float hue = atan(b, a);
    float dSkin = abs(wrapAngleDiff(hue, 0.84));
    float wSkin = dSkin >= 0.56 ? 0.0 : 0.5 * (1.0 + cos(PI * dSkin / 0.56));
    float dFol = abs(wrapAngleDiff(hue, 2.40));
    float wFol = dFol >= 0.70 ? 0.0 : 0.5 * (1.0 + cos(PI * dFol / 0.70));
    float dSky = abs(wrapAngleDiff(hue, -1.95));
    float wSky = dSky >= 0.72 ? 0.0 : 0.5 * (1.0 + cos(PI * dSky / 0.72));
    float totalW = wSkin + wFol + wSky;
    if (totalW <= 1e-6) return srgb;
    float norm = totalW > 1.0 ? (1.0 / totalW) : 1.0;
    float dHueRad = (wSkin * uHslSkin.x + wFol * uHslFoliage.x + wSky * uHslSky.x) * norm * 0.436332 * chromaGuard;
    float satShift = (wSkin * uHslSkin.y + wFol * uHslFoliage.y + wSky * uHslSky.y) * norm * 0.65 * chromaGuard;
    float lumShift = (wSkin * uHslSkin.z + wFol * uHslFoliage.z + wSky * uHslSky.z) * norm * 0.18 * chromaGuard;
    float cosH = cos(dHueRad), sinH = sin(dHueRad);
    float satMul = max(0.0, 1.0 + satShift);
    float ra = (a * cosH - b * sinH) * satMul;
    float rb = (a * sinH + b * cosH) * satMul;
    L = clamp(L + lumShift * (1.0 - 0.30 * abs(L - 0.5)), 0.0, 1.0);
    return oklabToSrgbGamutSafe(L, ra, rb);
}

vec3 applyLocalHighlightsShadows(vec3 srgb, float baseLuma, float highlights, float shadows) {
    if (abs(highlights) <= 1e-6 && abs(shadows) <= 1e-6) return srgb;
    vec3 lab = srgbToOklab(srgb);
    float lRef = clamp(baseLuma, 0.0, 1.0);
    float hiWeight = pow(smoothstepUnit(0.42, 0.95, lRef), 1.2);
    float shWeight = pow(1.0 - smoothstepUnit(0.04, 0.56, lRef), 1.2);
    float deltaL = highlights * 0.24 * hiWeight * (1.0 - lab.x * 0.35) +
                   shadows * 0.28 * shWeight * (1.0 - lab.x * 0.50);
    float newL = clamp(lab.x + deltaL, 0.0, 1.0);
    float chromaScale = clamp(1.0 + 0.12 * deltaL, 0.75, 1.25);
    return oklabToSrgbGamutSafe(newL, lab.y * chromaScale, lab.z * chromaScale);
}

float evalGeometricMask(int kind, vec4 geo, float feather, float u, float v) {
    float weight = 0.0;
    if (kind == 6) {
        float dx = geo.z - geo.x;
        float dy = geo.w - geo.y;
        float lenSq = dx * dx + dy * dy;
        if (lenSq < 1e-9) {
            weight = (v <= geo.y) ? 1.0 : 0.0;
        } else {
            float t = ((u - geo.x) * dx + (v - geo.y) * dy) / lenSq;
            float halfFeather = clamp(feather, 0.02, 1.0) * 0.5;
            weight = 1.0 - smoothstepUnit(0.5 - halfFeather, 0.5 + halfFeather, t);
        }
    } else if (kind == 7) {
        float rx = max(0.05, abs(geo.z - geo.x));
        float ry = max(0.05, abs(geo.w - geo.y));
        float dist = length(vec2((u - geo.x) / rx, (v - geo.y) / ry));
        float f = clamp(feather, 0.05, 1.0);
        float inner = max(0.0, 1.0 - f);
        weight = 1.0 - smoothstepUnit(inner, 1.0 + f * 0.35, dist);
    }
    return clamp(weight, 0.0, 1.0);
}

float sampleMaskColorGuidedGpu(int kind, vec2 uv, vec3 origGuide, float feather) {
    if (uHasMaskGuide == 0 || kind < 0 || kind > 5) return 0.0;
    vec4 coeff = texture(uMaskGuideTex, vec3(uv, float(kind)));
    float rawW = clamp(dot(coeff.rgb, origGuide) + coeff.a, 0.0, 1.0);
    float lowCut = uMaskLowCut[kind];
    float highCut = uMaskHighCut[kind];
    float f = clamp(feather, 0.05, 1.0);
    if (f < 0.35) {
        float sharpness = (0.35 - f) / 0.30;
        float mid = 0.5 * (lowCut + highCut);
        float halfSpan = 0.5 * (highCut - lowCut) * (1.0 - 0.85 * sharpness);
        return smoothstepUnit(mid - halfSpan, mid + halfSpan, rawW);
    }
    if (f > 0.35) {
        float soft = (f - 0.35) / 0.65;
        float low = lowCut * (1.0 - 0.80 * soft);
        float high = highCut + (1.0 - highCut) * (0.80 * soft);
        float guidedSoft = smoothstepUnit(low, high, rawW);
        float coarse = texture(uMaskGuideTex, vec3(uv, float(kind + 6))).r;
        return clamp(mix(guidedSoft, coarse, 0.45 * soft), 0.0, 1.0);
    }
    return smoothstepUnit(lowCut, highCut, rawW);
}

vec3 applyMaskLayer(vec3 srgb, float baseLuma, float maskWeight, int idx) {
    float opacity = clamp(uMaskMeta[idx].w, 0.0, 1.0);
    float alpha = clamp(maskWeight * opacity, 0.0, 1.0);
    if (alpha <= 1e-6) return srgb;

    float exposure = uMaskToneA[idx].y;
    float contrast = uMaskToneA[idx].z;
    float saturation = uMaskToneA[idx].w;
    float highlights = uMaskToneB[idx].x;
    float shadows = uMaskToneB[idx].y;
    bool hasWb = uMaskToneB[idx].z > 0.5;
    bool hasExp = abs(exposure) > 1e-6;

    vec3 graded = srgb;
    if (hasExp || hasWb) {
        vec3 xyz = decodeSpace(graded, 0);
        if (hasWb) xyz = uMaskWb[idx] * xyz;
        if (hasExp) xyz *= exp2(clamp(exposure, -4.0, 4.0));
        vec3 lin = xyzToSrgbLinear(xyz);
        if (exposure > 0.0) {
            float rollStrength = clamp(exposure * 0.22, 0.0, 0.40);
            lin = applyHighlightRolloff(lin, rollStrength);
        }
        graded = vec3(linearToSrgbScalar(lin.r), linearToSrgbScalar(lin.g), linearToSrgbScalar(lin.b));
    }
    if (abs(highlights) > 1e-6 || abs(shadows) > 1e-6) {
        vec3 lab = srgbToOklab(graded);
        float lRef = clamp(baseLuma, 0.0, 1.0);
        float hiW = pow(smoothstepUnit(0.42, 0.95, lRef), 1.25);
        float shW = pow(1.0 - smoothstepUnit(0.04, 0.55, lRef), 1.25);
        float deltaL = highlights * 0.24 * hiW * (1.0 - lab.x * 0.35) +
                       shadows * 0.28 * shW * (1.0 - lab.x * 0.55);
        graded = oklabToSrgbGamutSafe(clamp(lab.x + deltaL, 0.0, 1.0), lab.y, lab.z);
    }
    if (abs(contrast - 1.0) > 1e-6 || abs(saturation - 1.0) > 1e-6) {
        graded = adjustToneV2(graded, clamp(contrast, 0.5, 1.5), clamp(saturation, 0.0, 2.0), 0.0, 0.0);
    }
    return clamp(mix(srgb, graded, alpha), 0.0, 1.0);
}

vec3 evalV2ColorAt(vec2 imgUv, bool allowDetailTile, bool trackOverlay, out float overlayWeightOut) {
    overlayWeightOut = 0.0;
    vec3 sampleVal;
    if (allowDetailTile && uHasDetailTile != 0 &&
        imgUv.x >= uDetailTileRect.x && imgUv.x <= uDetailTileRect.z &&
        imgUv.y >= uDetailTileRect.y && imgUv.y <= uDetailTileRect.w) {
        vec2 tileUv = (imgUv - uDetailTileRect.xy) / max(uDetailTileRect.zw - uDetailTileRect.xy, vec2(1e-5));
        sampleVal = texture(uDetailTileTex, tileUv).rgb;
    } else if (!allowDetailTile && uBaseDownsample2x2 != 0) {
        vec2 h = uBaseTexelSize * 0.5;
        vec3 s0 = texture(uBaseTex, clamp(imgUv + vec2(-h.x, -h.y), vec2(0.0), vec2(1.0))).rgb;
        vec3 s1 = texture(uBaseTex, clamp(imgUv + vec2( h.x, -h.y), vec2(0.0), vec2(1.0))).rgb;
        vec3 s2 = texture(uBaseTex, clamp(imgUv + vec2(-h.x,  h.y), vec2(0.0), vec2(1.0))).rgb;
        vec3 s3 = texture(uBaseTex, clamp(imgUv + vec2( h.x,  h.y), vec2(0.0), vec2(1.0))).rgb;
        if (uIsRaw != 0) {
            sampleVal = (s0 + s1 + s2 + s3) * 0.25;
        } else {
            vec3 avgLin = (
                vec3(srgbToLinearScalar(s0.r), srgbToLinearScalar(s0.g), srgbToLinearScalar(s0.b)) +
                vec3(srgbToLinearScalar(s1.r), srgbToLinearScalar(s1.g), srgbToLinearScalar(s1.b)) +
                vec3(srgbToLinearScalar(s2.r), srgbToLinearScalar(s2.g), srgbToLinearScalar(s2.b)) +
                vec3(srgbToLinearScalar(s3.r), srgbToLinearScalar(s3.g), srgbToLinearScalar(s3.b))
            ) * 0.25;
            sampleVal = vec3(linearToSrgbScalar(avgLin.r), linearToSrgbScalar(avgLin.g), linearToSrgbScalar(avgLin.b));
        }
    } else {
        sampleVal = texture(uBaseTex, imgUv).rgb;
    }

    vec3 origGuide = sampleVal;
    vec3 xyz;
    if (uIsRaw != 0) {
        xyz = sampleVal;
        vec3 rawLin = applyHighlightRolloff(xyzToSrgbLinear(xyz), 0.35);
        origGuide = vec3(linearToSrgbScalar(rawLin.r), linearToSrgbScalar(rawLin.g), linearToSrgbScalar(rawLin.b));
    } else {
        xyz = decodeSpace(sampleVal, 0);
    }

    if (uApplyWb != 0) xyz = uWbMatrix * xyz;
    vec3 expXyz = xyz * exp2(uExposure);
    if (uGamutCompression > 0.0) {
        expXyz = compressGamutLinear(expXyz, uInputSpace, uGamutCompression);
    }
    vec3 baseLin = applyHighlightRolloff(xyzToSrgbLinear(expXyz), uHighlightRolloff);
    vec3 base = vec3(linearToSrgbScalar(baseLin.r), linearToSrgbScalar(baseLin.g), linearToSrgbScalar(baseLin.b));
    vec3 pixel;
    if (uStrength == 0.0) {
        pixel = base;
    } else if (uInputSpace == 0) {
        vec3 look = applyCube3D(base);
        if (uOutputSpace != 0) look = encodeSpace(decodeSpace(look, uOutputSpace), 0);
        pixel = mix(base, clamp(look, 0.0, 1.0), uStrength);
    } else {
        vec3 look = applyCube3D(encodeSpace(expXyz, uInputSpace));
        if (uHighlightRolloff > 0.0) {
            vec3 lookLin = (uOutputSpace != 0)
                ? xyzToSrgbLinear(decodeSpace(look, uOutputSpace))
                : vec3(srgbToLinearUnclamped(look.r), srgbToLinearUnclamped(look.g), srgbToLinearUnclamped(look.b));
            vec3 rolled = applyHighlightRolloff(lookLin, uHighlightRolloff);
            look = vec3(linearToSrgbScalar(rolled.r), linearToSrgbScalar(rolled.g), linearToSrgbScalar(rolled.b));
        } else if (uOutputSpace != 0) {
            look = encodeSpace(decodeSpace(look, uOutputSpace), 0);
        }
        pixel = mix(base, clamp(look, 0.0, 1.0), uStrength);
    }

    float pixelLuma = clamp(0.2126 * pixel.r + 0.7152 * pixel.g + 0.0722 * pixel.b, 0.0, 1.0);
    float baseLuma = pixelLuma;
    if (uHasGuided != 0) {
        vec2 ab = texture(uGuidedTex, imgUv).rg;
        baseLuma = clamp(ab.x * pixelLuma + ab.y, 0.0, 1.0);
    }
    if (abs(uHighlights) > 1e-6 || abs(uShadows) > 1e-6) {
        pixel = applyLocalHighlightsShadows(pixel, baseLuma, uHighlights, uShadows);
    }
    pixel = adjustToneV2(pixel, uContrast, uSaturation, uVibrance, uColorDensity);
    pixel = applyMemoryHsl(pixel);

    int count = min(uMaskCount, 8);
    for (int mi = 0; mi < count; ++mi) {
        bool isOv = trackOverlay && (mi == uOverlayMaskIndex);
        bool enabled = uMaskMeta[mi].y > 0.5;
        if (!isOv && !enabled) continue;
        int kind = int(floor(uMaskMeta[mi].x + 0.5));
        bool inverted = uMaskMeta[mi].z > 0.5;
        float feather = uMaskToneA[mi].x;
        float w = (kind <= 5)
            ? sampleMaskColorGuidedGpu(kind, imgUv, origGuide, feather)
            : evalGeometricMask(kind, uMaskGeo[mi], feather, imgUv.x, imgUv.y);
        if (inverted) w = 1.0 - w;
        if (isOv) overlayWeightOut = w;
        if (enabled) pixel = applyMaskLayer(pixel, baseLuma, w, mi);
    }
    return clamp(pixel, 0.0, 1.0);
}
"""

    val GLOW_GRADED_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler3D;
precision highp sampler2DArray;

in vec2 vUv;
out vec4 fragColor;

uniform int uGlowHdrEncode;
""" + HDR_CODEC_GLSL + COMMON_COLOR_UNIFORMS_AND_FUNCTIONS + """
void main() {
    if (uHasBase == 0) {
        fragColor = vec4(0.0);
        return;
    }
    float unusedOv = 0.0;
    vec3 srgb = evalV2ColorAt(vUv, false, false, unusedOv);
    vec3 lin = vec3(srgbToLinearScalar(srgb.r), srgbToLinearScalar(srgb.g), srgbToLinearScalar(srgb.b));
    fragColor = vec4(encodeGlowHdr(lin, uGlowHdrEncode), 1.0);
}
"""

    val GLOW_EXTRACT_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp int;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSrcTex;
uniform int uGlowHdrEncode;
uniform int uExtractKind;       // 0=diffusion, 1=halation
uniform int uDiffusionType;     // 0=none, 1=black, 2=white, 3=warmBlack
uniform float uDiffusionThresh; // 0..1
""" + HDR_CODEC_GLSL + """
void main() {
    vec3 lin = decodeGlowHdr(texture(uSrcTex, vUv).rgb, uGlowHdrEncode);
    if (uExtractKind == 0) {
        float y = 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b;
        float p = max(lin.r, max(lin.g, lin.b));
        float sig = 0.65 * y + 0.35 * p;
        float thresh = uDiffusionThresh;
        float knee = 0.25;
        float excess = 0.0;
        if (sig > thresh - knee) {
            if (sig >= thresh + knee) {
                excess = sig - thresh;
            } else {
                float rq = (sig - (thresh - knee)) / (2.0 * knee);
                excess = rq * rq * knee;
            }
        }
        float scale = (sig > 1e-5) ? (excess * 1.45 / sig) : 0.0;
        float veilRatio = (uDiffusionType == 2) ? (0.07 + 0.09 * (1.0 - thresh)) : 0.0;
        vec3 extracted = lin * (scale + veilRatio);
        fragColor = vec4(encodeGlowHdr(extracted, uGlowHdrEncode), 1.0);
    } else {
        float thresh = 0.72;
        float knee = 0.18;
        float y = 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b;
        float p = max(lin.r, max(lin.g, lin.b));
        float sig = max(y, p * 0.85);
        float excess = 0.0;
        if (sig > thresh - knee) {
            if (sig >= thresh + knee) {
                excess = sig - thresh;
            } else {
                float rq = (sig - (thresh - knee)) / (2.0 * knee);
                excess = rq * rq * knee;
            }
        }
        vec3 extracted = vec3(excess * 3.2);
        fragColor = vec4(encodeGlowHdr(extracted, uGlowHdrEncode), 1.0);
    }
}
"""

    val PYRAMID_DOWNSAMPLE_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp int;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSrcTex;
uniform vec2 uTexelSize;
uniform int uGlowHdrEncode;
""" + HDR_CODEC_GLSL + """
vec3 sampleSrc(vec2 uv) {
    return decodeGlowHdr(texture(uSrcTex, clamp(uv, vec2(0.0), vec2(1.0))).rgb, uGlowHdrEncode);
}

void main() {
    float du = uTexelSize.x;
    float dv = uTexelSize.y;
    vec3 a = sampleSrc(vUv + vec2(-2.0 * du, -2.0 * dv));
    vec3 b = sampleSrc(vUv + vec2( 0.0,      -2.0 * dv));
    vec3 c = sampleSrc(vUv + vec2( 2.0 * du, -2.0 * dv));
    vec3 d = sampleSrc(vUv + vec2(-du,       -dv));
    vec3 e = sampleSrc(vUv + vec2( du,       -dv));
    vec3 f = sampleSrc(vUv + vec2(-2.0 * du,  0.0));
    vec3 g = sampleSrc(vUv);
    vec3 h = sampleSrc(vUv + vec2( 2.0 * du,  0.0));
    vec3 i = sampleSrc(vUv + vec2(-du,        dv));
    vec3 j = sampleSrc(vUv + vec2( du,        dv));
    vec3 k = sampleSrc(vUv + vec2(-2.0 * du,  2.0 * dv));
    vec3 l = sampleSrc(vUv + vec2( 0.0,       2.0 * dv));
    vec3 m = sampleSrc(vUv + vec2( 2.0 * du,  2.0 * dv));

    vec3 outCol = 0.125 * (d + e + i + j);
    outCol += 0.03125 * (a + b + f + g);
    outCol += 0.03125 * (b + c + g + h);
    outCol += 0.03125 * (f + g + k + l);
    outCol += 0.03125 * (g + h + l + m);
    fragColor = vec4(encodeGlowHdr(max(outCol, vec3(0.0)), uGlowHdrEncode), 1.0);
}
"""

    val PYRAMID_UPSAMPLE_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp int;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uCurrTex;
uniform sampler2D uLowTex;
uniform vec2 uLowTexelSize;
uniform float uSpreadStride;
uniform vec3 uCurrTint;
uniform vec3 uLowTint;
uniform int uGlowHdrEncode;
""" + HDR_CODEC_GLSL + """
vec3 sampleLow(vec2 uv) {
    return decodeGlowHdr(texture(uLowTex, clamp(uv, vec2(0.0), vec2(1.0))).rgb, uGlowHdrEncode);
}

void main() {
    float du = uLowTexelSize.x * uSpreadStride;
    float dv = uLowTexelSize.y * uSpreadStride;

    vec3 tent =
        1.0 * sampleLow(vUv + vec2(-du, -dv)) + 2.0 * sampleLow(vUv + vec2(0.0, -dv)) + 1.0 * sampleLow(vUv + vec2(du, -dv)) +
        2.0 * sampleLow(vUv + vec2(-du, 0.0)) + 4.0 * sampleLow(vUv)                    + 2.0 * sampleLow(vUv + vec2(du, 0.0)) +
        1.0 * sampleLow(vUv + vec2(-du,  dv)) + 2.0 * sampleLow(vUv + vec2(0.0,  dv)) + 1.0 * sampleLow(vUv + vec2(du,  dv));
    tent *= (1.0 / 16.0);

    vec3 curr = decodeGlowHdr(texture(uCurrTex, vUv).rgb, uGlowHdrEncode);
    vec3 res = curr * uCurrTint + tent * uLowTint;
    fragColor = vec4(encodeGlowHdr(max(res, vec3(0.0)), uGlowHdrEncode), 1.0);
}
"""

    val FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler3D;
precision highp sampler2DArray;

in vec2 vScreenUv;
out vec4 fragColor;

uniform sampler2D uDiffusionTex;
uniform sampler2D uHalationTex;

uniform int uShowOriginal;
uniform int uSplitEnabled;
uniform float uSplitFraction;

// Viewport mapping: uViewportMap = (fitHalfW/viewW, fitHalfH/viewH, offsetX/viewW, offsetY/viewH)
uniform vec4 uViewportMap;

uniform int uHasDiffusion;
uniform int uHasHalation;
uniform int uGlowHdrEncode;
uniform int uDiffusionType;
uniform float uDiffusionStrength;
uniform float uHalationStrength;

uniform float uGrainAmount;
uniform float uGrainSize;
uniform float uGrainRoughness;
uniform float uGrainColor;
uniform float uImageAspect;
""" + HDR_CODEC_GLSL + COMMON_COLOR_UNIFORMS_AND_FUNCTIONS + """
uint pcgHash(uint v) {
    uint state = v * 747796405u + 2891336453u;
    uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return (word >> 22u) ^ word;
}

float hash2dUnit(int ix, int iy, uint seed) {
    uint ux = uint(ix);
    uint uy = uint(iy);
    uint h = pcgHash(ux ^ pcgHash(uy ^ seed));
    return float(h & 0x00ffffffu) * (1.0 / 16777216.0);
}

float valueNoise2D(float x, float y, uint seed) {
    float fx = floor(x);
    float fy = floor(y);
    int ix = int(fx);
    int iy = int(fy);
    float tx = x - fx;
    float ty = y - fy;
    float sx = tx * tx * (3.0 - 2.0 * tx);
    float sy = ty * ty * (3.0 - 2.0 * ty);

    float n00 = hash2dUnit(ix,     iy,     seed);
    float n10 = hash2dUnit(ix + 1, iy,     seed);
    float n01 = hash2dUnit(ix,     iy + 1, seed);
    float n11 = hash2dUnit(ix + 1, iy + 1, seed);
    float nx0 = n00 + sx * (n10 - n00);
    float nx1 = n01 + sx * (n11 - n01);
    return (nx0 + sy * (nx1 - nx0)) * 2.0 - 1.0;
}

float organicGrainSample(float gx, float gy, float roughness, uint seed) {
    float fine = 0.5 * (valueNoise2D(gx, gy, seed) + valueNoise2D(gx * 1.41 + 17.3, gy * 1.41 - 9.1, seed ^ 0x9e3779b9u));
    float clump = valueNoise2D(gx * 0.42 - 5.7, gy * 0.42 + 11.4, seed ^ 0x85ebca6bu);
    float clumpWeight = clamp(0.45 * roughness, 0.0, 0.45);
    return fine * (1.0 - clumpWeight) + clump * clumpWeight;
}

vec3 applyFilmEffectsGpu(vec3 srgb, vec2 imgUv) {
    vec3 outCol = clamp(srgb, 0.0, 1.0);
    if (uHasDiffusion != 0 || uHasHalation != 0) {
        vec3 lin = vec3(srgbToLinearScalar(outCol.r), srgbToLinearScalar(outCol.g), srgbToLinearScalar(outCol.b));
        float origLuma = 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b;

        if (uHasDiffusion != 0 && uDiffusionStrength > 1e-6) {
            vec3 halo = decodeGlowHdr(texture(uDiffusionTex, imgUv).rgb, uGlowHdrEncode);
            if (uDiffusionType == 2) {
                float lift = uDiffusionStrength * 0.010 * (1.0 - origLuma);
                float baseKeep = 1.0 - 0.14 * uDiffusionStrength;
                vec3 b = lin * baseKeep;
                vec3 veil = halo * (uDiffusionStrength * 1.15);
                lin = b + veil * (1.0 - 0.35 * clamp(b, 0.0, 1.0)) + vec3(lift);
            } else {
                float haloPeak = max(halo.r, max(halo.g, halo.b));
                float blackGuard = smoothstepUnit(0.01, 0.16, origLuma);
                float nearLightRelease = smoothstepUnit(0.002, 0.045, haloPeak);
                float guard = 0.25 + 0.75 * max(blackGuard, nearLightRelease);
                float scatter = clamp(uDiffusionStrength * 0.26, 0.0, 0.32);
                float hiFade = smoothstepUnit(0.35, 0.95, origLuma);
                vec3 baseAtten = lin * (1.0 - scatter * hiFade);
                vec3 added = halo * (uDiffusionStrength * 1.85) * guard;
                lin = baseAtten + added * (1.0 - 0.50 * clamp(baseAtten, 0.0, 1.0));
            }
        }

        if (uHasHalation != 0 && uHalationStrength > 1e-6) {
            vec3 hal = decodeGlowHdr(texture(uHalationTex, imgUv).rgb, uGlowHdrEncode);
            float coreProtect = 1.0 - 0.85 * smoothstepUnit(0.75, 1.0, origLuma);
            float hGain = uHalationStrength * 1.35 * coreProtect;
            lin += hal * hGain * (1.0 - 0.45 * clamp(lin, 0.0, 1.0));
        }

        for (int c = 0; c < 3; ++c) {
            float x = max(0.0, lin[c]);
            if (x > 0.92) {
                float d = x - 0.92;
                x = 0.92 + 0.08 * (d / (d + 0.08));
            }
            outCol[c] = linearToSrgbScalar(x);
        }
    }

    if (uGrainAmount > 1e-6) {
        float ar = max(0.05, uImageAspect);
        float shortFreq = 900.0 / clamp(uGrainSize, 0.5, 2.5);
        float gx = (ar >= 1.0) ? (imgUv.x * shortFreq * ar) : (imgUv.x * shortFreq);
        float gy = (ar >= 1.0) ? (imgUv.y * shortFreq) : (imgUv.y * shortFreq / ar);

        float nLuma = organicGrainSample(gx, gy, uGrainRoughness, 0x13572468u);
        float luma = clamp(0.2126 * outCol.r + 0.7152 * outCol.g + 0.0722 * outCol.b, 0.0, 1.0);
        float env = 4.0 * pow(max(luma, 1e-6), 0.85) * pow(max(1.0 - luma, 1e-6), 1.15);
        float lumaDelta = nLuma * uGrainAmount * 0.115 * env;
        vec3 delta = vec3(lumaDelta);

        if (uGrainColor > 1e-4) {
            float cr = organicGrainSample(gx + 31.7, gy - 19.4, uGrainRoughness, 0x24681357u);
            float cg = organicGrainSample(gx - 23.1, gy + 41.9, uGrainRoughness, 0x369cf258u);
            float cb = organicGrainSample(gx + 13.5, gy + 29.3, uGrainRoughness, 0x7f4a7c15u);
            float cMean = (cr + cg + cb) * (1.0 / 3.0);
            float cAmp = uGrainAmount * uGrainColor * 0.045 * env;
            delta += vec3(cr - cMean, cg - cMean, cb - cMean) * cAmp;
        }
        outCol = clamp(outCol + delta, 0.0, 1.0);
    }

    return outCol;
}

void main() {
    if (uHasBase == 0) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 imgUv = vec2(
        (vScreenUv.x - 0.5 - uViewportMap.z) / max(2.0 * uViewportMap.x, 1e-5) + 0.5,
        (vScreenUv.y - 0.5 - uViewportMap.w) / max(2.0 * uViewportMap.y, 1e-5) + 0.5
    );
    if (imgUv.x < 0.0 || imgUv.x > 1.0 || imgUv.y < 0.0 || imgUv.y > 1.0) {
        fragColor = vec4(0.0);
        return;
    }

    bool showBaseOnly = (uShowOriginal != 0) || (uSplitEnabled != 0 && vScreenUv.x < uSplitFraction);
    if (showBaseOnly) {
        vec3 sampleVal;
        if (uHasDetailTile != 0 &&
            imgUv.x >= uDetailTileRect.x && imgUv.x <= uDetailTileRect.z &&
            imgUv.y >= uDetailTileRect.y && imgUv.y <= uDetailTileRect.w) {
            vec2 tileUv = (imgUv - uDetailTileRect.xy) / max(uDetailTileRect.zw - uDetailTileRect.xy, vec2(1e-5));
            sampleVal = texture(uDetailTileTex, tileUv).rgb;
        } else {
            sampleVal = texture(uBaseTex, imgUv).rgb;
        }
        vec3 xyz = (uIsRaw != 0) ? sampleVal : decodeSpace(sampleVal, 0);
        fragColor = vec4(clamp(encodeSpace(xyz, 0), 0.0, 1.0), 1.0);
        return;
    }

    vec3 pixel;
    if (uPipelineVersion == 1) {
        vec3 sampleVal;
        if (uHasDetailTile != 0 &&
            imgUv.x >= uDetailTileRect.x && imgUv.x <= uDetailTileRect.z &&
            imgUv.y >= uDetailTileRect.y && imgUv.y <= uDetailTileRect.w) {
            vec2 tileUv = (imgUv - uDetailTileRect.xy) / max(uDetailTileRect.zw - uDetailTileRect.xy, vec2(1e-5));
            sampleVal = texture(uDetailTileTex, tileUv).rgb;
        } else {
            sampleVal = texture(uBaseTex, imgUv).rgb;
        }
        vec3 xyz = (uIsRaw != 0) ? sampleVal : decodeSpace(sampleVal, 0);
        vec3 expXyz = xyz * exp2(uExposure);
        vec3 base = clamp(encodeSpace(expXyz, 0), 0.0, 1.0);
        if (uStrength == 0.0) {
            pixel = base;
        } else {
            vec3 lutIn = (uInputSpace == 0) ? base : encodeSpace(expXyz, uInputSpace);
            vec3 look = applyCube3D(lutIn);
            if (uOutputSpace != 0) look = encodeSpace(decodeSpace(look, uOutputSpace), 0);
            pixel = mix(base, clamp(look, 0.0, 1.0), uStrength);
        }
        pixel = adjustToneV1(pixel, uContrast, uSaturation);
    } else {
        float overlayWeight = 0.0;
        pixel = evalV2ColorAt(imgUv, true, true, overlayWeight);
        if (uHasDiffusion != 0 || uHasHalation != 0 || uGrainAmount > 1e-6) {
            pixel = applyFilmEffectsGpu(pixel, imgUv);
        }
        if (uOverlayMaskIndex >= 0 && overlayWeight > 0.01) {
            float a = clamp(overlayWeight * 0.45, 0.0, 0.45);
            pixel = mix(pixel, vec3(0.851, 0.388, 0.169), a);
        }
    }

    fragColor = vec4(clamp(pixel, 0.0, 1.0), 1.0);
}
"""
}
