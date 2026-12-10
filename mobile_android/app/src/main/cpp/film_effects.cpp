#include "film_effects.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <stdexcept>

namespace sony {
namespace {

inline float clampf(float x, float lo, float hi) {
    return std::max(lo, std::min(hi, x));
}

inline double clampd(double x, double lo, double hi) {
    return std::max(lo, std::min(hi, x));
}

inline double smoothstepd(double e0, double e1, double x) {
    if (e1 <= e0) return x >= e1 ? 1.0 : 0.0;
    const double t = clampd((x - e0) / (e1 - e0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

inline float srgbScalarToLinear(float v) {
    const float x = clampf(v, 0.0f, 1.0f);
    if (x <= 0.04045f) return x * (1.0f / 12.92f);
    static const std::array<float, 4096> lut = [] {
        std::array<float, 4096> t{};
        for (size_t i = 0; i < t.size(); ++i) {
            const double u = static_cast<double>(i) / static_cast<double>(t.size() - 1);
            t[i] = static_cast<float>(std::pow((u + 0.055) / 1.055, 2.4));
        }
        return t;
    }();
    const float pos = x * 4095.0f;
    const size_t idx = std::min<size_t>(static_cast<size_t>(pos), 4094);
    const float frac = pos - static_cast<float>(idx);
    return lut[idx] + (lut[idx + 1] - lut[idx]) * frac;
}

inline double linearScalarToSrgb(double v) {
    const double x = clampd(v, 0.0, 1.0);
    if (x <= 0.0031308) return 12.92 * x;
    static const std::array<double, 4096> lut = [] {
        std::array<double, 4096> t{};
        for (size_t i = 0; i < t.size(); ++i) {
            const double u = static_cast<double>(i) / static_cast<double>(t.size() - 1);
            t[i] = 1.055 * std::pow(u, 1.0 / 2.4) - 0.055;
        }
        return t;
    }();
    const double pos = x * 4095.0;
    const size_t idx = std::min<size_t>(static_cast<size_t>(pos), 4094);
    const double frac = pos - static_cast<double>(idx);
    return lut[idx] + (lut[idx + 1] - lut[idx]) * frac;
}

inline double grainBellEnvelope(double luma) {
    const double x = clampd(luma, 0.0, 1.0);
    static const std::array<double, 1024> lut = [] {
        std::array<double, 1024> t{};
        for (size_t i = 0; i < t.size(); ++i) {
            const double u = static_cast<double>(i) / static_cast<double>(t.size() - 1);
            t[i] = 4.0 * std::pow(u, 0.85) * std::pow(1.0 - u, 1.15);
        }
        return t;
    }();
    const double pos = x * 1023.0;
    const size_t idx = std::min<size_t>(static_cast<size_t>(pos), 1022);
    const double frac = pos - static_cast<double>(idx);
    return lut[idx] + (lut[idx + 1] - lut[idx]) * frac;
}

void checkGlowCancel(const std::atomic<bool>& cancelled) {
    if (cancelled.load()) throw std::runtime_error("Cancelled");
}

void sampleBufferBilinear(const std::vector<float>& rgb, int width, int height, float u, float v, float out[3]) {
    if (width <= 0 || height <= 0 || rgb.empty()) {
        out[0] = out[1] = out[2] = 0.0f;
        return;
    }
    const float fx = clampf(u, 0.0f, 1.0f) * static_cast<float>(width) - 0.5f;
    const float fy = clampf(v, 0.0f, 1.0f) * static_cast<float>(height) - 0.5f;
    const int x0 = std::clamp(static_cast<int>(std::floor(fx)), 0, width - 1);
    const int y0 = std::clamp(static_cast<int>(std::floor(fy)), 0, height - 1);
    const int x1 = std::min(x0 + 1, width - 1);
    const int y1 = std::min(y0 + 1, height - 1);
    const float wx = clampf(fx - static_cast<float>(x0), 0.0f, 1.0f);
    const float wy = clampf(fy - static_cast<float>(y0), 0.0f, 1.0f);
    const float w00 = (1.0f - wx) * (1.0f - wy);
    const float w10 = wx * (1.0f - wy);
    const float w01 = (1.0f - wx) * wy;
    const float w11 = wx * wy;
    const size_t i00 = (static_cast<size_t>(y0) * width + x0) * 3;
    const size_t i10 = (static_cast<size_t>(y0) * width + x1) * 3;
    const size_t i01 = (static_cast<size_t>(y1) * width + x0) * 3;
    const size_t i11 = (static_cast<size_t>(y1) * width + x1) * 3;
    for (int c = 0; c < 3; ++c) {
        out[c] = w00 * rgb[i00 + c] + w10 * rgb[i10 + c] + w01 * rgb[i01 + c] + w11 * rgb[i11 + c];
    }
}

struct LinearImage {
    int width = 0;
    int height = 0;
    std::vector<float> rgb;

    void sampleBilinear(float u, float v, float out[3]) const {
        sampleBufferBilinear(rgb, width, height, u, v, out);
    }
};

// 13-tap Jimenez downsample filter (prevents flickering/fireflies and preserves isotropic shape).
LinearImage downsampleJimenez(const LinearImage& src, const std::atomic<bool>& cancelled) {
    LinearImage dst;
    dst.width = std::max(1, (src.width + 1) / 2);
    dst.height = std::max(1, (src.height + 1) / 2);
    dst.rgb.resize(static_cast<size_t>(dst.width) * dst.height * 3, 0.0f);

    const float du = 1.0f / static_cast<float>(std::max(1, src.width));
    const float dv = 1.0f / static_cast<float>(std::max(1, src.height));

    for (int y = 0; y < dst.height; ++y) {
        if ((y & 15) == 0) checkGlowCancel(cancelled);
        const float v = (static_cast<float>(y) + 0.5f) / static_cast<float>(dst.height);
        for (int x = 0; x < dst.width; ++x) {
            const float u = (static_cast<float>(x) + 0.5f) / static_cast<float>(dst.width);
            float a[3], b[3], c[3], d[3], e[3], f[3], g[3], h[3], i[3], j[3], k[3], l[3], m[3];
            src.sampleBilinear(u - 2 * du, v - 2 * dv, a);
            src.sampleBilinear(u,          v - 2 * dv, b);
            src.sampleBilinear(u + 2 * du, v - 2 * dv, c);
            src.sampleBilinear(u - du,     v - dv,     d);
            src.sampleBilinear(u + du,     v - dv,     e);
            src.sampleBilinear(u - 2 * du, v,          f);
            src.sampleBilinear(u,          v,          g);
            src.sampleBilinear(u + 2 * du, v,          h);
            src.sampleBilinear(u - du,     v + dv,     i);
            src.sampleBilinear(u + du,     v + dv,     j);
            src.sampleBilinear(u - 2 * du, v + 2 * dv, k);
            src.sampleBilinear(u,          v + 2 * dv, l);
            src.sampleBilinear(u + 2 * du, v + 2 * dv, m);

            const size_t off = (static_cast<size_t>(y) * dst.width + x) * 3;
            for (int ch = 0; ch < 3; ++ch) {
                float val = 0.0f;
                val += 0.125f * (d[ch] + e[ch] + i[ch] + j[ch]);
                val += 0.03125f * (a[ch] + b[ch] + f[ch] + g[ch]);
                val += 0.03125f * (b[ch] + c[ch] + g[ch] + h[ch]);
                val += 0.03125f * (f[ch] + g[ch] + k[ch] + l[ch]);
                val += 0.03125f * (g[ch] + h[ch] + l[ch] + m[ch]);
                dst.rgb[off + ch] = std::max(0.0f, val);
            }
        }
    }
    return dst;
}

// 9-tap tent upsample (smooth isotropic spread, radius-modulated stride).
void upsampleTentAdd(
    const LinearImage& src,
    LinearImage& dst,
    float spreadStride,
    float weightR,
    float weightG,
    float weightB,
    const std::atomic<bool>& cancelled
) {
    const float du = spreadStride / static_cast<float>(std::max(1, src.width));
    const float dv = spreadStride / static_cast<float>(std::max(1, src.height));
    const float weights[3] = { weightR, weightG, weightB };

    for (int y = 0; y < dst.height; ++y) {
        if ((y & 15) == 0) checkGlowCancel(cancelled);
        const float v = (static_cast<float>(y) + 0.5f) / static_cast<float>(dst.height);
        for (int x = 0; x < dst.width; ++x) {
            const float u = (static_cast<float>(x) + 0.5f) / static_cast<float>(dst.width);
            float p00[3], p10[3], p20[3], p01[3], p11[3], p21[3], p02[3], p12[3], p22[3];
            src.sampleBilinear(u - du, v - dv, p00);
            src.sampleBilinear(u,      v - dv, p10);
            src.sampleBilinear(u + du, v - dv, p20);
            src.sampleBilinear(u - du, v,      p01);
            src.sampleBilinear(u,      v,      p11);
            src.sampleBilinear(u + du, v,      p21);
            src.sampleBilinear(u - du, v + dv, p02);
            src.sampleBilinear(u,      v + dv, p12);
            src.sampleBilinear(u + du, v + dv, p22);

            const size_t off = (static_cast<size_t>(y) * dst.width + x) * 3;
            for (int ch = 0; ch < 3; ++ch) {
                const float tent = (
                    1.0f * p00[ch] + 2.0f * p10[ch] + 1.0f * p20[ch] +
                    2.0f * p01[ch] + 4.0f * p11[ch] + 2.0f * p21[ch] +
                    1.0f * p02[ch] + 2.0f * p12[ch] + 1.0f * p22[ch]
                ) * (1.0f / 16.0f);
                dst.rgb[off + ch] += tent * weights[ch];
            }
        }
    }
}

void computeDiffusionWeights(DiffusionType type, float radius, float outW[5]) {
    const float t = clampf((radius - 0.2f) / 1.3f, 0.0f, 1.0f);
    // Interpolate between tight and wide PSF kernels smoothly as radius increases.
    if (type == DiffusionType::WhiteMist) {
        const float tight[5] = { 0.14f, 0.26f, 0.28f, 0.20f, 0.12f };
        const float wide[5]  = { 0.04f, 0.12f, 0.24f, 0.30f, 0.30f };
        for (int i = 0; i < 5; ++i) outW[i] = tight[i] + (wide[i] - tight[i]) * t;
    } else {
        const float tight[5] = { 0.22f, 0.32f, 0.26f, 0.14f, 0.06f };
        const float wide[5]  = { 0.06f, 0.18f, 0.30f, 0.26f, 0.20f };
        for (int i = 0; i < 5; ++i) outW[i] = tight[i] + (wide[i] - tight[i]) * t;
    }
}

// Deterministic PCG integer hash (exact match with GLSL uint shader).
inline uint32_t pcgHash(uint32_t v) {
    uint32_t state = v * 747796405u + 2891336453u;
    uint32_t word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
    return (word >> 22u) ^ word;
}

inline double hash2dUnit(int32_t ix, int32_t iy, uint32_t seed) {
    const uint32_t ux = static_cast<uint32_t>(ix);
    const uint32_t uy = static_cast<uint32_t>(iy);
    const uint32_t h = pcgHash(ux ^ pcgHash(uy ^ seed));
    return static_cast<double>(h & 0x00ffffffu) * (1.0 / 16777216.0);
}

double valueNoise2D(double x, double y, uint32_t seed) {
    const double fx = std::floor(x);
    const double fy = std::floor(y);
    const int32_t ix = static_cast<int32_t>(fx);
    const int32_t iy = static_cast<int32_t>(fy);
    const double tx = x - fx;
    const double ty = y - fy;
    const double sx = tx * tx * (3.0 - 2.0 * tx);
    const double sy = ty * ty * (3.0 - 2.0 * ty);

    const double n00 = hash2dUnit(ix,     iy,     seed);
    const double n10 = hash2dUnit(ix + 1, iy,     seed);
    const double n01 = hash2dUnit(ix,     iy + 1, seed);
    const double n11 = hash2dUnit(ix + 1, iy + 1, seed);
    const double nx0 = n00 + sx * (n10 - n00);
    const double nx1 = n01 + sx * (n11 - n01);
    return (nx0 + sy * (nx1 - nx0)) * 2.0 - 1.0; // [-1, 1]
}

// Triangular-shaped organic noise combining two octaves (approximates photographic silver-halide PDF).
double organicGrainSample(double gx, double gy, double roughness, uint32_t seed) {
    const double fine = 0.5 * (valueNoise2D(gx, gy, seed) + valueNoise2D(gx * 1.41 + 17.3, gy * 1.41 - 9.1, seed ^ 0x9e3779b9u));
    const double clump = valueNoise2D(gx * 0.42 - 5.7, gy * 0.42 + 11.4, seed ^ 0x85ebca6bu);
    const double clumpWeight = clampd(0.45 * roughness, 0.0, 0.45);
    return fine * (1.0 - clumpWeight) + clump * clumpWeight;
}

} // namespace

void validateFilmEffects(const FilmEffectsParameters& f) {
    const int dtype = static_cast<int>(f.diffusionType);
    if (dtype < 0 || dtype > 3) {
        throw std::invalid_argument("Invalid diffusion filter type");
    }
    if (!std::isfinite(f.diffusionStrength) || f.diffusionStrength < 0.0 || f.diffusionStrength > 1.0 ||
        !std::isfinite(f.diffusionRadius) || f.diffusionRadius < 0.2 || f.diffusionRadius > 1.5 ||
        !std::isfinite(f.diffusionThreshold) || f.diffusionThreshold < 0.0 || f.diffusionThreshold > 1.0 ||
        !std::isfinite(f.diffusionWarmth) || f.diffusionWarmth < 0.0 || f.diffusionWarmth > 1.0 ||
        !std::isfinite(f.halationStrength) || f.halationStrength < 0.0 || f.halationStrength > 1.0 ||
        !std::isfinite(f.halationRadius) || f.halationRadius < 0.2 || f.halationRadius > 1.5 ||
        !std::isfinite(f.grainAmount) || f.grainAmount < 0.0 || f.grainAmount > 1.0 ||
        !std::isfinite(f.grainSize) || f.grainSize < 0.5 || f.grainSize > 2.5 ||
        !std::isfinite(f.grainRoughness) || f.grainRoughness < 0.0 || f.grainRoughness > 1.0 ||
        !std::isfinite(f.grainColor) || f.grainColor < 0.0 || f.grainColor > 1.0) {
        throw std::invalid_argument("Invalid Stage D film effect parameters");
    }
}

OpticalGlowField buildOpticalGlowField(
    const std::vector<float>& gradedSrgb,
    int width,
    int height,
    const FilmEffectsParameters& params,
    const std::atomic<bool>& cancelled
) {
    validateFilmEffects(params);
    OpticalGlowField out;
    if (!params.hasGlowPass() || width <= 0 || height <= 0) return out;
    const size_t pxCount = static_cast<size_t>(width) * static_cast<size_t>(height);
    if (gradedSrgb.size() < pxCount * 3) {
        throw std::invalid_argument("Invalid glow input buffer size");
    }
    checkGlowCancel(cancelled);

    out.width = width;
    out.height = height;

    std::vector<float> linearBase(pxCount * 3);
    for (size_t i = 0; i < pxCount * 3; ++i) {
        linearBase[i] = srgbScalarToLinear(gradedSrgb[i]);
    }

    if (params.hasDiffusion()) {
        LinearImage l0{ width, height, std::vector<float>(pxCount * 3, 0.0f) };
        const float thresh = static_cast<float>(params.diffusionThreshold);
        const float knee = 0.25f;
        const bool isWhite = (params.diffusionType == DiffusionType::WhiteMist);
        const float veilRatio = isWhite ? (0.07f + 0.09f * (1.0f - thresh)) : 0.0f;

        for (size_t i = 0; i < pxCount; ++i) {
            const float r = linearBase[i * 3 + 0];
            const float g = linearBase[i * 3 + 1];
            const float b = linearBase[i * 3 + 2];
            const float y = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            const float p = std::max(r, std::max(g, b));
            const float sig = 0.65f * y + 0.35f * p;

            float excess = 0.0f;
            if (sig > thresh - knee) {
                if (sig >= thresh + knee) {
                    excess = sig - thresh;
                } else {
                    const float rq = (sig - (thresh - knee)) / (2.0f * knee);
                    excess = rq * rq * knee;
                }
            }
            const float scale = (sig > 1e-5f) ? (excess * 1.45f / sig) : 0.0f;
            const float totalScale = scale + veilRatio;
            l0.rgb[i * 3 + 0] = r * totalScale;
            l0.rgb[i * 3 + 1] = g * totalScale;
            l0.rgb[i * 3 + 2] = b * totalScale;
        }

        std::array<LinearImage, 5> pyr;
        pyr[0] = std::move(l0);
        for (int lvl = 1; lvl < 5; ++lvl) {
            pyr[lvl] = downsampleJimenez(pyr[lvl - 1], cancelled);
        }

        float levelW[5]{};
        computeDiffusionWeights(params.diffusionType, static_cast<float>(params.diffusionRadius), levelW);
        const float spreadStride = 1.0f + 0.45f * static_cast<float>(params.diffusionRadius - 0.75);

        const bool isWarm = (params.diffusionType == DiffusionType::WarmBlackMist);
        const float warmth = static_cast<float>(params.diffusionWarmth);
        const float warmR = isWarm ? (1.0f + 0.14f * warmth) : 1.0f;
        const float warmG = isWarm ? (1.0f - 0.06f * warmth) : 1.0f;
        const float warmB = isWarm ? (1.0f - 0.30f * warmth) : 1.0f;

        std::array<LinearImage, 5> accum;
        for (int lvl = 4; lvl >= 0; --lvl) {
            accum[lvl].width = pyr[lvl].width;
            accum[lvl].height = pyr[lvl].height;
            accum[lvl].rgb.resize(pyr[lvl].rgb.size(), 0.0f);

            const float tintR = (lvl >= 2) ? warmR : (1.0f + (warmR - 1.0f) * 0.4f);
            const float tintG = (lvl >= 2) ? warmG : (1.0f + (warmG - 1.0f) * 0.4f);
            const float tintB = (lvl >= 2) ? warmB : (1.0f + (warmB - 1.0f) * 0.4f);

            const size_t n = pyr[lvl].rgb.size() / 3;
            for (size_t i = 0; i < n; ++i) {
                accum[lvl].rgb[i * 3 + 0] = pyr[lvl].rgb[i * 3 + 0] * levelW[lvl] * tintR;
                accum[lvl].rgb[i * 3 + 1] = pyr[lvl].rgb[i * 3 + 1] * levelW[lvl] * tintG;
                accum[lvl].rgb[i * 3 + 2] = pyr[lvl].rgb[i * 3 + 2] * levelW[lvl] * tintB;
            }
            if (lvl < 4) {
                upsampleTentAdd(accum[lvl + 1], accum[lvl], spreadStride, 1.0f, 1.0f, 1.0f, cancelled);
            }
        }
        out.diffusionRgb = std::move(accum[0].rgb);
    }

    if (params.hasHalation()) {
        LinearImage h0{ width, height, std::vector<float>(pxCount * 3, 0.0f) };
        const float thresh = 0.72f;
        const float knee = 0.18f;
        for (size_t i = 0; i < pxCount; ++i) {
            const float r = linearBase[i * 3 + 0];
            const float g = linearBase[i * 3 + 1];
            const float b = linearBase[i * 3 + 2];
            const float sig = std::max(0.2126f * r + 0.7152f * g + 0.0722f * b, std::max(r, std::max(g, b)) * 0.85f);
            float excess = 0.0f;
            if (sig > thresh - knee) {
                if (sig >= thresh + knee) {
                    excess = sig - thresh;
                } else {
                    const float rq = (sig - (thresh - knee)) / (2.0f * knee);
                    excess = rq * rq * knee;
                }
            }
            const float energy = excess * 3.2f;
            h0.rgb[i * 3 + 0] = energy;
            h0.rgb[i * 3 + 1] = energy;
            h0.rgb[i * 3 + 2] = energy;
        }

        std::array<LinearImage, 4> hPyr;
        hPyr[0] = std::move(h0);
        for (int lvl = 1; lvl < 4; ++lvl) {
            hPyr[lvl] = downsampleJimenez(hPyr[lvl - 1], cancelled);
        }

        const float ht = clampf((static_cast<float>(params.halationRadius) - 0.2f) / 1.3f, 0.0f, 1.0f);
        const float hSpread = 1.0f + 0.45f * static_cast<float>(params.halationRadius - 0.65);

        // Inner ring: warm orange-red; outer rings: deep crimson halation.
        const float wLvl[4] = {
            0.12f * (1.0f - 0.4f * ht),
            0.48f,
            0.35f + 0.12f * ht,
            0.15f + 0.20f * ht
        };
        const float colR[4] = { 1.00f, 1.00f, 0.94f, 0.82f };
        const float colG[4] = { 0.34f, 0.24f, 0.10f, 0.04f };
        const float colB[4] = { 0.07f, 0.04f, 0.015f, 0.005f };

        std::array<LinearImage, 4> hAccum;
        for (int lvl = 3; lvl >= 0; --lvl) {
            hAccum[lvl].width = hPyr[lvl].width;
            hAccum[lvl].height = hPyr[lvl].height;
            hAccum[lvl].rgb.resize(hPyr[lvl].rgb.size(), 0.0f);
            const size_t n = hPyr[lvl].rgb.size() / 3;
            for (size_t i = 0; i < n; ++i) {
                const float e = hPyr[lvl].rgb[i * 3 + 0] * wLvl[lvl];
                hAccum[lvl].rgb[i * 3 + 0] = e * colR[lvl];
                hAccum[lvl].rgb[i * 3 + 1] = e * colG[lvl];
                hAccum[lvl].rgb[i * 3 + 2] = e * colB[lvl];
            }
            if (lvl < 3) {
                upsampleTentAdd(hAccum[lvl + 1], hAccum[lvl], hSpread, 1.0f, 1.0f, 1.0f, cancelled);
            }
        }
        out.halationRgb = std::move(hAccum[0].rgb);
    }

    return out;
}

Pixel applyFilmEffectsPixel(
    Pixel srgb,
    double u,
    double v,
    double aspectRatio,
    const OpticalGlowField& glow,
    const FilmEffectsParameters& params
) {
    if (params.isNeutral()) return srgb;

    Pixel out{ clampd(srgb[0], 0.0, 1.0), clampd(srgb[1], 0.0, 1.0), clampd(srgb[2], 0.0, 1.0) };

    if (params.hasGlowPass() && !glow.empty()) {
        double lin[3]{
            srgbScalarToLinear(static_cast<float>(out[0])),
            srgbScalarToLinear(static_cast<float>(out[1])),
            srgbScalarToLinear(static_cast<float>(out[2]))
        };
        const double origLuma = 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2];

        if (params.hasDiffusion() && !glow.diffusionRgb.empty()) {
            float haloF[3]{ 0.0f, 0.0f, 0.0f };
            sampleBufferBilinear(glow.diffusionRgb, glow.width, glow.height, static_cast<float>(u), static_cast<float>(v), haloF);
            const double strength = params.diffusionStrength;

            if (params.diffusionType == DiffusionType::WhiteMist) {
                const double lift = strength * 0.010 * (1.0 - origLuma);
                const double baseKeep = 1.0 - 0.14 * strength;
                for (int c = 0; c < 3; ++c) {
                    const double veil = static_cast<double>(haloF[c]) * (strength * 1.15);
                    const double b = lin[c] * baseKeep;
                    lin[c] = b + veil * (1.0 - 0.35 * clampd(b, 0.0, 1.0)) + lift;
                }
            } else {
                const float haloPeak = std::max(haloF[0], std::max(haloF[1], haloF[2]));
                const double blackGuard = smoothstepd(0.01, 0.16, origLuma);
                const double nearLightRelease = smoothstepd(0.002, 0.045, static_cast<double>(haloPeak));
                const double guard = 0.25 + 0.75 * std::max(blackGuard, nearLightRelease);
                const double scatter = clampd(strength * 0.26, 0.0, 0.32);
                const double hiFade = smoothstepd(0.35, 0.95, origLuma);

                for (int c = 0; c < 3; ++c) {
                    const double baseAtten = lin[c] * (1.0 - scatter * hiFade);
                    const double added = static_cast<double>(haloF[c]) * (strength * 1.85) * guard;
                    lin[c] = baseAtten + added * (1.0 - 0.50 * clampd(baseAtten, 0.0, 1.0));
                }
            }
        }

        if (params.hasHalation() && !glow.halationRgb.empty()) {
            float halF[3]{ 0.0f, 0.0f, 0.0f };
            sampleBufferBilinear(glow.halationRgb, glow.width, glow.height, static_cast<float>(u), static_cast<float>(v), halF);
            const double coreProtect = 1.0 - 0.85 * smoothstepd(0.75, 1.0, origLuma);
            const double hGain = params.halationStrength * 1.35 * coreProtect;
            for (int c = 0; c < 3; ++c) {
                lin[c] += static_cast<double>(halF[c]) * hGain * (1.0 - 0.45 * clampd(lin[c], 0.0, 1.0));
            }
        }

        // Gentle linear shoulder for values exceeding 0.92 so blooms stay creamy.
        for (int c = 0; c < 3; ++c) {
            double x = std::max(0.0, lin[c]);
            if (x > 0.92) {
                const double d = x - 0.92;
                x = 0.92 + 0.08 * (d / (d + 0.08));
            }
            out[c] = linearScalarToSrgb(x);
        }
    }

    if (params.hasGrain()) {
        const double ar = (std::isfinite(aspectRatio) && aspectRatio > 0.01) ? aspectRatio : 1.0;
        const double shortFreq = 900.0 / clampd(params.grainSize, 0.5, 2.5);
        const double gx = (ar >= 1.0) ? (u * shortFreq * ar) : (u * shortFreq);
        const double gy = (ar >= 1.0) ? (v * shortFreq) : (v * shortFreq / ar);

        const double nLuma = organicGrainSample(gx, gy, params.grainRoughness, 0x13572468u);
        const double luma = clampd(0.2126 * out[0] + 0.7152 * out[1] + 0.0722 * out[2], 0.0, 1.0);
        // Bell-shaped film density envelope: peaks in midtones, vanishes in pure black & pure white.
        const double env = grainBellEnvelope(luma);
        const double lumaDelta = nLuma * params.grainAmount * 0.115 * env;

        double dr = lumaDelta;
        double dg = lumaDelta;
        double db = lumaDelta;
        if (params.grainColor > 1e-4) {
            const double cr = organicGrainSample(gx + 31.7, gy - 19.4, params.grainRoughness, 0x24681357u);
            const double cg = organicGrainSample(gx - 23.1, gy + 41.9, params.grainRoughness, 0x369cf258u);
            const double cb = organicGrainSample(gx + 13.5, gy + 29.3, params.grainRoughness, 0x7f4a7c15u);
            const double cMean = (cr + cg + cb) * (1.0 / 3.0);
            const double cAmp = params.grainAmount * params.grainColor * 0.045 * env;
            dr += (cr - cMean) * cAmp;
            dg += (cg - cMean) * cAmp;
            db += (cb - cMean) * cAmp;
        }
        out[0] = clampd(out[0] + dr, 0.0, 1.0);
        out[1] = clampd(out[1] + dg, 0.0, 1.0);
        out[2] = clampd(out[2] + db, 0.0, 1.0);
    }

    return out;
}

} // namespace sony
