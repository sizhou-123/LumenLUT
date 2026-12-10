#include "scene_masks.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <functional>
#include <limits>
#include <queue>
#include <stdexcept>

namespace sony {
namespace {

double smoothstep(double edge0, double edge1, double x) {
    if (edge1 <= edge0) return x >= edge1 ? 1.0 : 0.0;
    const double t = std::clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

double wrapAngle(double a, double b) {
    constexpr double pi = 3.14159265358979323846;
    double d = std::fmod(a - b + pi, 2.0 * pi);
    if (d < 0.0) d += 2.0 * pi;
    return d - pi;
}

struct LabPixel {
    double L = 0.0, a = 0.0, b = 0.0;
};

LabPixel srgbToOklab(double r, double g, double b) {
    auto toLin = [](double v) {
        v = std::clamp(v, 0.0, 1.0);
        return v <= 0.04045 ? v / 12.92 : std::pow((v + 0.055) / 1.055, 2.4);
    };
    const double lr = toLin(r), lg = toLin(g), lb = toLin(b);
    const double l_ = std::cbrt(std::max(0.0, 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb));
    const double m_ = std::cbrt(std::max(0.0, 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb));
    const double s_ = std::cbrt(std::max(0.0, 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb));
    return {
        std::clamp(0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_, 0.0, 1.0),
        1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
        0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086758033 * s_
    };
}

Pixel oklabToSrgb(double L, double a, double b) {
    auto toSrgb = [](double v) {
        v = std::clamp(v, 0.0, 1.0);
        return v <= 0.0031308 ? 12.92 * v : 1.055 * std::pow(v, 1.0 / 2.4) - 0.055;
    };
    const double ol = L + 0.3963377774 * a + 0.2158037573 * b;
    const double om = L - 0.1055613458 * a - 0.0638541728 * b;
    const double os = L - 0.0894841775 * a - 1.2914855480 * b;
    const double l3 = ol * ol * ol, m3 = om * om * om, s3 = os * os * os;
    double r = +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3;
    double g = -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3;
    double bl = -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3;
    const double neutral = std::clamp(L * L * L, 0.0, 1.0);
    double t = 1.0;
    for (double ch : {r, g, bl}) {
        if (ch < 0.0 && neutral > ch) t = std::min(t, neutral / (neutral - ch));
        else if (ch > 1.0 && ch > neutral) t = std::min(t, (1.0 - neutral) / (ch - neutral));
    }
    r = std::clamp(neutral + t * (r - neutral), 0.0, 1.0);
    g = std::clamp(neutral + t * (g - neutral), 0.0, 1.0);
    bl = std::clamp(neutral + t * (bl - neutral), 0.0, 1.0);
    return {toSrgb(r), toSrgb(g), toSrgb(bl)};
}

double labDistSq(const LabPixel& x, const LabPixel& y) {
    const double dL = x.L - y.L;
    const double da = x.a - y.a;
    const double db = x.b - y.b;
    return dL * dL + 1.45 * da * da + 1.45 * db * db;
}

std::vector<float> smoothBox(const float* src, int w, int h, int radius) {
    const size_t n = static_cast<size_t>(w) * static_cast<size_t>(h);
    std::vector<float> tmp(n), dst(n);
    if (radius <= 0) {
        std::copy_n(src, n, dst.data());
        return dst;
    }
    const double inv = 1.0 / static_cast<double>(2 * radius + 1);
    for (int y = 0; y < h; ++y) {
        const float* row = src + static_cast<size_t>(y) * w;
        float* out = tmp.data() + static_cast<size_t>(y) * w;
        double sum = static_cast<double>(row[0]) * (radius + 1);
        for (int dx = 1; dx <= radius; ++dx) sum += row[std::min(dx, w - 1)];
        out[0] = static_cast<float>(sum * inv);
        for (int x = 1; x < w; ++x) {
            sum += static_cast<double>(row[std::min(x + radius, w - 1)]) -
                   static_cast<double>(row[std::max(x - radius - 1, 0)]);
            out[x] = static_cast<float>(sum * inv);
        }
    }
    std::vector<double> col(w, 0.0);
    for (int x = 0; x < w; ++x) col[x] = static_cast<double>(tmp[x]) * (radius + 1);
    for (int dy = 1; dy <= radius; ++dy) {
        const float* row = tmp.data() + static_cast<size_t>(std::min(dy, h - 1)) * w;
        for (int x = 0; x < w; ++x) col[x] += row[x];
    }
    for (int x = 0; x < w; ++x) dst[x] = static_cast<float>(col[x] * inv);
    for (int y = 1; y < h; ++y) {
        const float* addR = tmp.data() + static_cast<size_t>(std::min(y + radius, h - 1)) * w;
        const float* subR = tmp.data() + static_cast<size_t>(std::max(y - radius - 1, 0)) * w;
        float* out = dst.data() + static_cast<size_t>(y) * w;
        for (int x = 0; x < w; ++x) {
            col[x] += static_cast<double>(addR[x]) - static_cast<double>(subR[x]);
            out[x] = static_cast<float>(col[x] * inv);
        }
    }
    return dst;
}

std::vector<LabPixel> clusterLabWeighted(
    const std::vector<LabPixel>& samples,
    const std::vector<double>& weights,
    int k,
    int iters
) {
    std::vector<LabPixel> centers;
    if (samples.empty() || k <= 0) return centers;
    k = std::min(k, static_cast<int>(samples.size()));

    // Deterministic farthest-point seeding weighted by sample importance.
    size_t bestIdx = 0;
    double bestW = -1.0;
    for (size_t i = 0; i < samples.size(); ++i) {
        if (weights[i] > bestW) {
            bestW = weights[i];
            bestIdx = i;
        }
    }
    centers.push_back(samples[bestIdx]);
    std::vector<double> minD(samples.size(), std::numeric_limits<double>::max());
    for (int c = 1; c < k; ++c) {
        size_t farIdx = 0;
        double farScore = -1.0;
        for (size_t i = 0; i < samples.size(); ++i) {
            minD[i] = std::min(minD[i], labDistSq(samples[i], centers.back()));
            const double score = minD[i] * weights[i];
            if (score > farScore) {
                farScore = score;
                farIdx = i;
            }
        }
        centers.push_back(samples[farIdx]);
    }

    for (int it = 0; it < iters; ++it) {
        std::vector<LabPixel> sum(k);
        std::vector<double> wSum(k, 0.0);
        for (size_t i = 0; i < samples.size(); ++i) {
            const double w = weights[i];
            if (w <= 1e-8) continue;
            int bestC = 0;
            double bestDist = labDistSq(samples[i], centers[0]);
            for (int c = 1; c < k; ++c) {
                const double d = labDistSq(samples[i], centers[c]);
                if (d < bestDist) {
                    bestDist = d;
                    bestC = c;
                }
            }
            sum[bestC].L += w * samples[i].L;
            sum[bestC].a += w * samples[i].a;
            sum[bestC].b += w * samples[i].b;
            wSum[bestC] += w;
        }
        for (int c = 0; c < k; ++c) {
            if (wSum[c] > 1e-8) {
                centers[c].L = sum[c].L / wSum[c];
                centers[c].a = sum[c].a / wSum[c];
                centers[c].b = sum[c].b / wSum[c];
            }
        }
    }
    return centers;
}

void removeTinyIslands(std::vector<float>& mask, int w, int h, float thresh, size_t minPixels) {
    const size_t n = static_cast<size_t>(w) * static_cast<size_t>(h);
    std::vector<unsigned char> visited(n, 0);
    std::vector<int> component;
    std::queue<int> q;
    const int dx[4] = {-1, 1, 0, 0};
    const int dy[4] = {0, 0, -1, 1};

    for (size_t i = 0; i < n; ++i) {
        if (visited[i] || mask[i] < thresh) continue;
        visited[i] = 1;
        component.clear();
        q.push(static_cast<int>(i));
        while (!q.empty()) {
            const int cur = q.front();
            q.pop();
            component.push_back(cur);
            const int cx = cur % w, cy = cur / w;
            for (int dir = 0; dir < 4; ++dir) {
                const int nx = cx + dx[dir], ny = cy + dy[dir];
                if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                const size_t ni = static_cast<size_t>(ny) * w + nx;
                if (!visited[ni] && mask[ni] >= thresh) {
                    visited[ni] = 1;
                    q.push(static_cast<int>(ni));
                }
            }
        }
        if (component.size() < minPixels) {
            for (int idx : component) mask[idx] *= 0.15f;
        }
    }
}

double histogramQuantile(const std::vector<float>& values, double quantile) {
    if (values.empty()) return 0.5;
    std::array<size_t, 256> hist{};
    for (float v : values) {
        const int bin = std::clamp(static_cast<int>(std::lround(v * 255.0f)), 0, 255);
        ++hist[bin];
    }
    const size_t target = static_cast<size_t>(std::clamp(quantile, 0.0, 1.0) * values.size());
    size_t acc = 0;
    for (int i = 0; i < 256; ++i) {
        acc += hist[i];
        if (acc >= target) return static_cast<double>(i) / 255.0;
    }
    return 1.0;
}

}  // namespace

SceneAnalysisBundle analyzeSceneRgb8(const unsigned char* srgb, int width, int height) {
    if (!srgb || width <= 0 || height <= 0) {
        throw std::invalid_argument("Invalid image dimensions for scene analysis");
    }

    const int maxDim = std::max(width, height);
    const double scale = maxDim > 320 ? 320.0 / static_cast<double>(maxDim) : 1.0;
    const int aw = std::max(8, static_cast<int>(std::round(width * scale)));
    const int ah = std::max(8, static_cast<int>(std::round(height * scale)));
    const size_t n = static_cast<size_t>(aw) * static_cast<size_t>(ah);

    std::vector<float> guideR(n), guideG(n), guideB(n);
    std::vector<float> luma(n);
    std::vector<LabPixel> lab(n);
    std::vector<float> grad(n, 0.0f);
    std::vector<float> lap(n, 0.0f);

    const double sxStep = static_cast<double>(width) / aw;
    const double syStep = static_cast<double>(height) / ah;

    for (int y = 0; y < ah; ++y) {
        const int y0 = std::clamp(static_cast<int>(std::floor(y * syStep)), 0, height - 1);
        const int y1 = std::clamp(static_cast<int>(std::ceil((y + 1) * syStep)) - 1, y0, height - 1);
        for (int x = 0; x < aw; ++x) {
            const int x0 = std::clamp(static_cast<int>(std::floor(x * sxStep)), 0, width - 1);
            const int x1 = std::clamp(static_cast<int>(std::ceil((x + 1) * sxStep)) - 1, x0, width - 1);
            double acc[3]{0.0, 0.0, 0.0};
            int cnt = 0;
            for (int sy = y0; sy <= y1; ++sy) {
                for (int sx = x0; sx <= x1; ++sx) {
                    const size_t off = (static_cast<size_t>(sy) * width + sx) * 3;
                    acc[0] += srgb[off];
                    acc[1] += srgb[off + 1];
                    acc[2] += srgb[off + 2];
                    ++cnt;
                }
            }
            const double inv = 1.0 / (255.0 * std::max(1, cnt));
            const double r = acc[0] * inv, g = acc[1] * inv, b = acc[2] * inv;
            const size_t idx = static_cast<size_t>(y) * aw + x;
            guideR[idx] = static_cast<float>(r);
            guideG[idx] = static_cast<float>(g);
            guideB[idx] = static_cast<float>(b);
            lab[idx] = srgbToOklab(r, g, b);
            luma[idx] = static_cast<float>(std::clamp(0.2126 * r + 0.7152 * g + 0.0722 * b, 0.0, 1.0));
        }
    }

    for (int y = 0; y < ah; ++y) {
        const int ym = std::max(0, y - 1), yp = std::min(ah - 1, y + 1);
        for (int x = 0; x < aw; ++x) {
            const int xm = std::max(0, x - 1), xp = std::min(aw - 1, x + 1);
            const size_t idx = static_cast<size_t>(y) * aw + x;
            const float cL = luma[idx];
            const float lx = luma[static_cast<size_t>(y) * aw + xm];
            const float rx = luma[static_cast<size_t>(y) * aw + xp];
            const float uy = luma[static_cast<size_t>(ym) * aw + x];
            const float dy = luma[static_cast<size_t>(yp) * aw + x];
            const float gx = 0.5f * (rx - lx);
            const float gy = 0.5f * (dy - uy);
            grad[idx] = std::hypot(gx, gy);
            lap[idx] = std::abs(4.0f * cL - lx - rx - uy - dy);
        }
    }

    const int texRadius = std::max(2, std::max(aw, ah) / 48);
    const std::vector<float> localTexture = smoothBox(lap.data(), aw, ah, texRadius);
    const std::vector<float> localGrad = smoothBox(grad.data(), aw, ah, texRadius);
    const int baseRadius = std::max(3, std::max(aw, ah) / 24);
    const GuidedField lumaField = buildGuidedField(luma.data(), aw, ah, baseRadius, 0.015f);

    std::vector<float> baseLumaMap(n);
    for (size_t i = 0; i < n; ++i) {
        baseLumaMap[i] = std::clamp(lumaField.a[i] * luma[i] + lumaField.b[i], 0.0f, 1.0f);
    }

    // Estimate subtle scene color cast from bright neutral candidates for skin constancy under warm/cool lighting.
    double castA = 0.0, castB = 0.0, castW = 0.0;
    for (size_t i = 0; i < n; ++i) {
        const double ch = std::hypot(lab[i].a, lab[i].b);
        if (lab[i].L > 0.50 && ch < 0.09) {
            const double w = lab[i].L * (0.09 - ch);
            castA += w * lab[i].a;
            castB += w * lab[i].b;
            castW += w;
        }
    }
    if (castW > 1e-5) {
        castA = std::clamp((castA / castW) * 0.45, -0.025, 0.025);
        castB = std::clamp((castB / castW) * 0.45, -0.025, 0.025);
    }

    // 1. Pixel-level priors: Sky, Skin, Foliage, Highlights, Shadows.
    std::vector<float> skyPrior(n, 0.0f);
    std::vector<float> rawSkin(n, 0.0f);
    std::vector<float> rawFoliage(n, 0.0f);
    std::vector<float> rawHighlights(n, 0.0f);
    std::vector<float> rawShadows(n, 0.0f);

    const double q15 = histogramQuantile(baseLumaMap, 0.15);
    const double q85 = histogramQuantile(baseLumaMap, 0.85);
    const double q97 = histogramQuantile(luma, 0.97);
    const double q995 = histogramQuantile(luma, 0.995);
    const double hiPeak = std::max(q85, 0.55 * q97 + 0.45 * q995);
    const double lowKeyBlend = 1.0 - smoothstep(0.45, 0.80, hiPeak);
    const double adaptiveHiHigh = std::clamp(hiPeak * 0.96, 0.32, 0.92);
    const double adaptiveHiLow = std::clamp(std::max(q85 + 0.08, hiPeak * 0.48), 0.16, adaptiveHiHigh - 0.14);
    const double normalHiLow = 0.5 * 0.56 + 0.5 * std::clamp(q85 * 0.80, 0.24, 0.65);
    const double normalHiHigh = 0.5 * 0.90 + 0.5 * std::clamp(std::max(q85 * 1.15, normalHiLow + 0.16), 0.42, 0.95);
    const double hiLow = (1.0 - lowKeyBlend) * normalHiLow + lowKeyBlend * adaptiveHiLow;
    const double hiHigh = (1.0 - lowKeyBlend) * normalHiHigh + lowKeyBlend * adaptiveHiHigh;
    const double shLow = 0.5 * 0.08 + 0.5 * std::clamp(q15 * 0.85, 0.03, 0.28);
    const double shHigh = 0.5 * 0.44 + 0.5 * std::clamp(std::max(q15 * 1.80, shLow + 0.18), 0.22, 0.58);

    for (int y = 0; y < ah; ++y) {
        const double v = static_cast<double>(y) / std::max(1, ah - 1);
        const double topBias = 1.0 - smoothstep(0.22, 0.88, v);
        for (int x = 0; x < aw; ++x) {
            const size_t idx = static_cast<size_t>(y) * aw + x;
            const LabPixel& lp = lab[idx];
            const double chroma = std::hypot(lp.a, lp.b);
            const double hue = std::atan2(lp.b, lp.a);
            const double flat = std::exp(-localGrad[idx] / 0.085);

            // Sky prior: blue sky, overcast bright sky, or warm dusk sky.
            const double blueSky = smoothstep(0.012, 0.08, -lp.b) * smoothstep(0.30, 0.62, lp.L) * (1.0 - smoothstep(0.06, 0.16, std::abs(lp.a)));
            const double overcastSky = (1.0 - smoothstep(0.025, 0.075, chroma)) * smoothstep(0.54, 0.84, lp.L);
            const double warmSky = smoothstep(0.02, 0.12, lp.a + lp.b) * smoothstep(0.45, 0.78, lp.L) * (1.0 - smoothstep(0.15, 0.60, v));
            const double skyColor = std::max({blueSky, overcastSky * 0.92, warmSky * 0.78});
            skyPrior[idx] = static_cast<float>(std::clamp(skyColor * (0.32 + 0.68 * flat) * (0.12 + 0.88 * topBias), 0.0, 1.0));

            // Skin prior: lighting-compensated OKLab locus + R>G>B guard + roughness suppression (bricks/bark).
            const double r = guideR[idx], g = guideG[idx], b = guideB[idx];
            const double corrA = lp.a - castA;
            const double corrB = lp.b - castB;
            const double dA = (corrA - 0.074) / 0.064;
            const double dB = (corrB - 0.064) / 0.064;
            const double skinLocus = std::exp(-0.5 * (dA * dA + dB * dB));
            const double skinLum = smoothstep(0.28, 0.48, lp.L) * (1.0 - smoothstep(0.88, 0.99, lp.L));
            const double rgbOrder = (r > g && g > b && (r - b) > 0.035) ? 1.0 : 0.22;
            const double notTooVivid = 1.0 - smoothstep(0.15, 0.24, chroma);
            const double roughness = std::max(static_cast<double>(localTexture[idx]), static_cast<double>(localGrad[idx]) * 1.15);
            const double skinSmoothGuard = 1.0 - 0.78 * smoothstep(0.085, 0.22, roughness);
            rawSkin[idx] = static_cast<float>(std::clamp(skinLocus * skinLum * rgbOrder * notTooVivid * skinSmoothGuard, 0.0, 1.0));

            // Foliage prior: broader chlorophyll hue envelope + natural micro-texture weighting against flat plastic green signs.
            const double dFoliageHue = wrapAngle(hue, 2.32);
            const double greenHue = std::exp(-(dFoliageHue * dFoliageHue) / (2.0 * 0.48 * 0.48));
            const double foliageChroma = smoothstep(0.025, 0.075, chroma);
            const double foliageLum = smoothstep(0.16, 0.34, lp.L) * (1.0 - smoothstep(0.80, 0.96, lp.L));
            const double foliageTex = 0.55 + 0.45 * smoothstep(0.008, 0.045, localTexture[idx] + localGrad[idx] * 0.5);
            rawFoliage[idx] = static_cast<float>(std::clamp(greenHue * foliageChroma * foliageLum * foliageTex, 0.0, 1.0));

            // Adaptive highlights & shadows.
            const double hiToneL = 0.45 * baseLumaMap[idx] + 0.55 * luma[idx];
            const double shToneL = 0.65 * baseLumaMap[idx] + 0.35 * luma[idx];
            rawHighlights[idx] = static_cast<float>(smoothstep(hiLow, hiHigh, hiToneL));
            rawShadows[idx] = static_cast<float>(1.0 - smoothstep(shLow, shHigh, shToneL));
        }
    }

    // Smooth skin & foliage lightly before island cleanup and color-guided edge restoration.
    rawSkin = smoothBox(rawSkin.data(), aw, ah, std::max(1, texRadius / 2));
    removeTinyIslands(rawSkin, aw, ah, 0.38f, std::max<size_t>(12, n / 400));

    // 2. Sky segmentation v2: Horizon contour + Adaptive sky prototypes + 8-way Dijkstra geodesic affinity.
    std::vector<float> rawSky(n, 0.0f);
    {
        std::vector<int> horizonRaw(aw, static_cast<int>(ah * 0.72));
        for (int x = 0; x < aw; ++x) {
            bool sawSky = false;
            int found = static_cast<int>(ah * 0.75);
            for (int y = 0; y < ah; ++y) {
                const size_t idx = static_cast<size_t>(y) * aw + x;
                if (skyPrior[idx] >= 0.40f) {
                    sawSky = true;
                } else if (sawSky && skyPrior[idx] < 0.20f) {
                    // Check a short lookahead below to avoid stopping on thin branches/wires.
                    int nonSkyAhead = 0;
                    for (int dy = 1; dy <= std::min(6, ah - 1 - y); ++dy) {
                        if (skyPrior[static_cast<size_t>(y + dy) * aw + x] < 0.22f) ++nonSkyAhead;
                    }
                    if (nonSkyAhead >= std::min(4, ah - 1 - y)) {
                        found = y;
                        break;
                    }
                }
            }
            horizonRaw[x] = found;
        }
        // Median smooth horizon across 9 columns.
        std::vector<int> horizonY(aw);
        std::array<int, 9> win{};
        for (int x = 0; x < aw; ++x) {
            int cnt = 0;
            for (int dx = -4; dx <= 4; ++dx) {
                win[cnt++] = horizonRaw[std::clamp(x + dx, 0, aw - 1)];
            }
            std::nth_element(win.begin(), win.begin() + cnt / 2, win.begin() + cnt);
            horizonY[x] = win[cnt / 2];
        }

        // Collect top sky color samples & fit up to 2 adaptive sky prototypes.
        std::vector<LabPixel> skySamples;
        std::vector<double> skyWeights;
        const int seedBand = std::max(3, ah / 5);
        for (int y = 0; y < seedBand; ++y) {
            for (int x = 0; x < aw; ++x) {
                const size_t idx = static_cast<size_t>(y) * aw + x;
                if (skyPrior[idx] >= 0.45f) {
                    skySamples.push_back(lab[idx]);
                    skyWeights.push_back(skyPrior[idx]);
                }
            }
        }
        const auto skyProtos = clusterLabWeighted(skySamples, skyWeights, 2, 4);

        std::vector<float> bestCost(n, 1e6f);
        using Node = std::pair<float, int>;
        std::priority_queue<Node, std::vector<Node>, std::greater<Node>> pq;
        for (int y = 0; y < std::max(2, ah / 7); ++y) {
            for (int x = 0; x < aw; ++x) {
                const size_t idx = static_cast<size_t>(y) * aw + x;
                if (skyPrior[idx] >= 0.42f) {
                    const float initCost = (1.0f - skyPrior[idx]) * 0.35f;
                    bestCost[idx] = initCost;
                    pq.push({initCost, static_cast<int>(idx)});
                }
            }
        }
        const int dx8[8] = {-1, 1, 0, 0, -1, 1, -1, 1};
        const int dy8[8] = {0, 0, -1, 1, -1, -1, 1, 1};
        const float stepLen[8] = {1.0f, 1.0f, 1.0f, 1.0f, 1.414f, 1.414f, 1.414f, 1.414f};
        while (!pq.empty()) {
            const auto [cost, cur] = pq.top();
            pq.pop();
            if (cost > bestCost[cur] + 1e-5f) continue;
            const int cx = cur % aw, cy = cur / aw;
            const LabPixel& cLab = lab[cur];
            for (int dir = 0; dir < 8; ++dir) {
                const int nx = cx + dx8[dir], ny = cy + dy8[dir];
                if (nx < 0 || nx >= aw || ny < 0 || ny >= ah) continue;
                const double nv = static_cast<double>(ny) / std::max(1, ah - 1);
                if (nv > 0.88) continue;
                const size_t nIdx = static_cast<size_t>(ny) * aw + nx;
                const double dColor = std::sqrt(labDistSq(cLab, lab[nIdx]));
                double protoDist = 0.0;
                if (!skyProtos.empty()) {
                    protoDist = std::sqrt(labDistSq(lab[nIdx], skyProtos[0]));
                    for (size_t p = 1; p < skyProtos.size(); ++p) {
                        protoDist = std::min(protoDist, std::sqrt(labDistSq(lab[nIdx], skyProtos[p])));
                    }
                }
                const double belowHorizonPenalty = (ny > horizonY[nx] + 2) ? (0.45 + 0.04 * (ny - horizonY[nx])) : 0.0;
                const double nonSkyPenalty = (skyPrior[nIdx] < 0.14f) ? 0.40 : 0.0;
                const float edgeCost = static_cast<float>(
                    0.008 * stepLen[dir] +
                    2.2 * dColor +
                    0.9 * protoDist +
                    2.8 * grad[nIdx] +
                    belowHorizonPenalty +
                    nonSkyPenalty
                );
                const float nextCost = cost + edgeCost;
                if (nextCost < bestCost[nIdx] && nextCost < 1.25f) {
                    bestCost[nIdx] = nextCost;
                    pq.push({nextCost, static_cast<int>(nIdx)});
                }
            }
        }
        for (size_t i = 0; i < n; ++i) {
            if (bestCost[i] < 1.25f) {
                const double aff = std::exp(-static_cast<double>(bestCost[i]) * 1.45);
                rawSky[i] = static_cast<float>(std::clamp(aff * (0.45 + 0.55 * skyPrior[i]), 0.0, 1.0));
            }
        }
    }

    // 3. Subject segmentation v2: 4-cluster boundary K-means + Focus sharpness + Spatial compactness + 2-round GrabCut-like EM refinement.
    std::vector<float> rawSubject(n, 0.0f);
    {
        // 3a. 4-cluster boundary background model.
        std::vector<LabPixel> bgSamples;
        std::vector<double> bgWeights;
        const int bxMargin = std::max(2, aw / 16);
        const int byMargin = std::max(2, ah / 16);
        for (int y = 0; y < ah; ++y) {
            for (int x = 0; x < aw; ++x) {
                if (x >= bxMargin && x < aw - bxMargin && y >= byMargin && y < ah - byMargin) continue;
                const size_t idx = static_cast<size_t>(y) * aw + x;
                bgSamples.push_back(lab[idx]);
                bgWeights.push_back(1.0);
            }
        }
        auto bgCenters = clusterLabWeighted(bgSamples, bgWeights, 4, 6);

        // 3b. Focus sharpness map (normalized high-pass energy; attenuated automatically when whole scene is sharp).
        double sumTex = 0.0, sumTexSq = 0.0;
        for (float t : localTexture) {
            sumTex += t;
            sumTexSq += static_cast<double>(t) * t;
        }
        const double meanTex = sumTex / static_cast<double>(n);
        const double stdTex = std::sqrt(std::max(0.0, sumTexSq / static_cast<double>(n) - meanTex * meanTex));
        const double dofStrength = smoothstep(0.008, 0.035, stdTex);

        // 3c. Global 12-cluster color spatial compactness + border touch ratio (handles rule-of-thirds off-center subjects!).
        constexpr int K = 12;
        std::vector<LabPixel> imgSamples;
        std::vector<double> imgWeights;
        const int stride = std::max(1, static_cast<int>(n / 4096));
        for (size_t i = 0; i < n; i += stride) {
            imgSamples.push_back(lab[i]);
            imgWeights.push_back(1.0);
        }
        const auto colorClusters = clusterLabWeighted(imgSamples, imgWeights, K, 4);
        const int numK = static_cast<int>(colorClusters.size());

        std::vector<int> clusterAssign(n, 0);
        std::vector<double> clCount(numK, 0.0), clBorderCount(numK, 0.0);
        std::vector<double> clSumU(numK, 0.0), clSumV(numK, 0.0), clSumU2(numK, 0.0), clSumV2(numK, 0.0);
        std::vector<double> clFocus(numK, 0.0);

        for (int y = 0; y < ah; ++y) {
            const double v = static_cast<double>(y) / std::max(1, ah - 1);
            const bool isBorderY = (y < byMargin || y >= ah - byMargin);
            for (int x = 0; x < aw; ++x) {
                const double u = static_cast<double>(x) / std::max(1, aw - 1);
                const size_t idx = static_cast<size_t>(y) * aw + x;
                int bestC = 0;
                double bestD = labDistSq(lab[idx], colorClusters[0]);
                for (int c = 1; c < numK; ++c) {
                    const double d = labDistSq(lab[idx], colorClusters[c]);
                    if (d < bestD) {
                        bestD = d;
                        bestC = c;
                    }
                }
                clusterAssign[idx] = bestC;
                clCount[bestC] += 1.0;
                if (isBorderY || x < bxMargin || x >= aw - bxMargin) clBorderCount[bestC] += 1.0;
                clSumU[bestC] += u;
                clSumV[bestC] += v;
                clSumU2[bestC] += u * u;
                clSumV2[bestC] += v * v;
                clFocus[bestC] += localTexture[idx];
            }
        }

        std::vector<double> clusterSaliency(numK, 0.0);
        for (int c = 0; c < numK; ++c) {
            if (clCount[c] <= 1e-5) continue;
            const double inv = 1.0 / clCount[c];
            const double muU = clSumU[c] * inv, muV = clSumV[c] * inv;
            const double spread = std::max(0.0, (clSumU2[c] * inv - muU * muU) + (clSumV2[c] * inv - muV * muV));
            const double compactness = std::exp(-spread / 0.14);
            const double borderRatio = clBorderCount[c] * inv;
            const double borderSuppress = 1.0 - 0.80 * smoothstep(0.06, 0.25, borderRatio);
            double minBgD = 1e9;
            for (const auto& bg : bgCenters) {
                minBgD = std::min(minBgD, std::sqrt(labDistSq(colorClusters[c], bg)));
            }
            const double focusScore = 1.0 + 0.55 * dofStrength * smoothstep(meanTex * 0.7, meanTex + stdTex * 1.4 + 1e-4, clFocus[c] * inv);
            clusterSaliency[c] = minBgD * (0.40 + 0.60 * compactness) * borderSuppress * focusScore;
        }

        double maxSal = 1e-6;
        for (int y = 0; y < ah; ++y) {
            const double v = static_cast<double>(y) / std::max(1, ah - 1);
            for (int x = 0; x < aw; ++x) {
                const double u = static_cast<double>(x) / std::max(1, aw - 1);
                const size_t idx = static_cast<size_t>(y) * aw + x;
                double minBgD = 1e9;
                for (const auto& bg : bgCenters) {
                    minBgD = std::min(minBgD, std::sqrt(labDistSq(lab[idx], bg)));
                }
                const double focusBonus = 1.0 + 0.45 * dofStrength * smoothstep(meanTex * 0.75, meanTex + stdTex * 1.5 + 1e-4, localTexture[idx]);
                // Broad gentle composition prior instead of strict center lock (supports rule-of-thirds at u=0.25/0.75).
                const double framePrior = 0.65 + 0.35 * std::exp(-((u - 0.5) * (u - 0.5) / 0.32 + (v - 0.5) * (v - 0.5) / 0.32));
                const double skySuppress = 1.0 - 0.88 * rawSky[idx];
                const double skinBoost = 1.0 + 0.65 * rawSkin[idx];
                const double sal = (0.55 * minBgD + 0.45 * clusterSaliency[clusterAssign[idx]]) *
                                   focusBonus * framePrior * skySuppress * skinBoost;
                rawSubject[idx] = static_cast<float>(sal);
                if (sal > maxSal) maxSal = sal;
            }
        }
        const double normScale = 1.0 / std::max(0.18, maxSal * 0.82);
        for (size_t i = 0; i < n; ++i) {
            rawSubject[i] = static_cast<float>(smoothstep(0.24, 0.72, rawSubject[i] * normScale));
        }

        // 3d. 2-round GrabCut-like iterative foreground/background color posterior refinement.
        for (int round = 0; round < 2; ++round) {
            std::vector<LabPixel> fgSamples, bgRefSamples;
            std::vector<double> fgW, bgRefW;
            for (size_t i = 0; i < n; i += std::max(1, stride / 2)) {
                if (rawSubject[i] >= 0.58f && rawSky[i] < 0.30f) {
                    fgSamples.push_back(lab[i]);
                    fgW.push_back(rawSubject[i]);
                } else if (rawSubject[i] <= 0.25f) {
                    bgRefSamples.push_back(lab[i]);
                    bgRefW.push_back(1.0 - rawSubject[i]);
                }
            }
            if (fgSamples.size() < 16 || bgRefSamples.size() < 16) break;
            const auto fgProtos = clusterLabWeighted(fgSamples, fgW, 3, 4);
            const auto bgProtos = clusterLabWeighted(bgRefSamples, bgRefW, 4, 4);

            std::vector<float> nextSub(n);
            for (size_t i = 0; i < n; ++i) {
                double dFg = 1e9, dBg = 1e9;
                for (const auto& fc : fgProtos) dFg = std::min(dFg, labDistSq(lab[i], fc));
                for (const auto& bc : bgProtos) dBg = std::min(dBg, labDistSq(lab[i], bc));
                const double like = dBg / (dFg + dBg + 1e-6);
                const double blended = 0.55 * rawSubject[i] + 0.45 * smoothstep(0.32, 0.72, like);
                nextSub[i] = static_cast<float>(std::clamp(blended * (1.0 - 0.85 * rawSky[i]), 0.0, 1.0));
            }
            rawSubject = smoothBox(nextSub.data(), aw, ah, std::max(1, texRadius / 2));
        }
        removeTinyIslands(rawSubject, aw, ah, 0.42f, std::max<size_t>(20, n / 220));
    }

    // 4. Build 3-channel RGB color-guided restoration fields for razor-sharp edge matting.
    const int maskRefineRadius = std::max(3, std::max(aw, ah) / 36);
    auto buildColorMask = [&](const std::vector<float>& raw, double lowCut, double highCut, float eps) {
        MaskMap map;
        map.width = aw;
        map.height = ah;
        map.lowCut = lowCut;
        map.highCut = highCut;
        map.colorGuide = buildColorGuidedField(
            guideR.data(), guideG.data(), guideB.data(),
            raw.data(), aw, ah, maskRefineRadius, eps
        );
        std::vector<float> eval = evalColorGuidedMap(map.colorGuide, guideR.data(), guideG.data(), guideB.data());
        map.alpha.resize(n);
        for (size_t i = 0; i < n; ++i) {
            map.alpha[i] = static_cast<float>(smoothstep(lowCut, highCut, eval[i]));
        }
        return map;
    };

    SceneAnalysisBundle bundle;
    bundle.width = aw;
    bundle.height = ah;
    bundle.autoMasks[0] = buildColorMask(rawSky, 0.18, 0.68, 0.004f);
    bundle.autoMasks[1] = buildColorMask(rawSubject, 0.22, 0.68, 0.004f);
    bundle.autoMasks[2] = buildColorMask(rawSkin, 0.22, 0.66, 0.005f);
    bundle.autoMasks[3] = buildColorMask(rawFoliage, 0.20, 0.66, 0.005f);
    bundle.autoMasks[4] = buildColorMask(rawHighlights, 0.10, 0.90, 0.012f);
    bundle.autoMasks[5] = buildColorMask(rawShadows, 0.10, 0.90, 0.012f);

    // 5. Evaluate coverage & confidence for each automatic region.
    const std::array<MaskKind, 6> order{
        MaskKind::AutoSubject, MaskKind::AutoSky, MaskKind::AutoSkin,
        MaskKind::AutoFoliage, MaskKind::AutoHighlights, MaskKind::AutoShadows
    };
    for (MaskKind k : order) {
        const auto& m = bundle.autoMasks[static_cast<int>(k)];
        size_t active = 0;
        double sumActive = 0.0;
        for (float a : m.alpha) {
            if (a >= 0.35f) {
                ++active;
                sumActive += a;
            }
        }
        const double coverage = static_cast<double>(active) / static_cast<double>(n);
        const double meanStrength = active > 0 ? sumActive / static_cast<double>(active) : 0.0;
        const double minCov = (k == MaskKind::AutoSkin) ? 0.015 : 0.03;
        const double confidence = std::clamp(meanStrength * smoothstep(minCov * 0.5, minCov * 4.0, coverage), 0.0, 1.0);
        if (coverage >= minCov && confidence >= 0.25) {
            bundle.detected.push_back({k, coverage, confidence});
        }
    }

    return bundle;
}

float sampleMaskMap(const MaskMap& map, double u, double v) {
    if (map.empty()) return 0.0f;
    const double fx = std::clamp(u, 0.0, 1.0) * std::max(0, map.width - 1);
    const double fy = std::clamp(v, 0.0, 1.0) * std::max(0, map.height - 1);
    const int x0 = static_cast<int>(std::floor(fx));
    const int y0 = static_cast<int>(std::floor(fy));
    const int x1 = std::min(x0 + 1, map.width - 1);
    const int y1 = std::min(y0 + 1, map.height - 1);
    const float tx = static_cast<float>(fx - x0);
    const float ty = static_cast<float>(fy - y0);

    const float v00 = map.alpha[static_cast<size_t>(y0) * map.width + x0];
    const float v10 = map.alpha[static_cast<size_t>(y0) * map.width + x1];
    const float v01 = map.alpha[static_cast<size_t>(y1) * map.width + x0];
    const float v11 = map.alpha[static_cast<size_t>(y1) * map.width + x1];

    const float r0 = v00 + tx * (v10 - v00);
    const float r1 = v01 + tx * (v11 - v01);
    return std::clamp(r0 + ty * (r1 - r0), 0.0f, 1.0f);
}

float sampleMaskColorGuided(const MaskMap& map, double u, double v, float r, float g, float b, double feather) {
    if (map.colorGuide.empty()) return sampleMaskMap(map, u, v);
    const float rawW = sampleColorGuidedValue(map.colorGuide, u, v, r, g, b);
    const double f = std::clamp(feather, 0.05, 1.0);
    if (f < 0.35) {
        const double sharpness = (0.35 - f) / 0.30;
        const double mid = 0.5 * (map.lowCut + map.highCut);
        const double half = 0.5 * (map.highCut - map.lowCut) * (1.0 - 0.85 * sharpness);
        return static_cast<float>(smoothstep(mid - half, mid + half, rawW));
    }
    if (f > 0.35) {
        const double soft = (f - 0.35) / 0.65;
        const double low = map.lowCut * (1.0 - 0.80 * soft);
        const double high = map.highCut + (1.0 - map.highCut) * (0.80 * soft);
        const double guidedSoft = smoothstep(low, high, rawW);
        const float coarse = sampleMaskMap(map, u, v);
        return static_cast<float>(std::clamp((1.0 - 0.45 * soft) * guidedSoft + (0.45 * soft) * coarse, 0.0, 1.0));
    }
    return static_cast<float>(smoothstep(map.lowCut, map.highCut, rawW));
}

float evaluateGeometricMask(const MaskLayer& layer, double u, double v) {
    double weight = 0.0;
    if (layer.kind == MaskKind::LinearGradient) {
        const double dx = layer.x1 - layer.x0;
        const double dy = layer.y1 - layer.y0;
        const double lenSq = dx * dx + dy * dy;
        if (lenSq < 1e-9) {
            weight = (v <= layer.y0) ? 1.0 : 0.0;
        } else {
            const double t = ((u - layer.x0) * dx + (v - layer.y0) * dy) / lenSq;
            const double halfFeather = std::clamp(layer.feather, 0.02, 1.0) * 0.5;
            weight = 1.0 - smoothstep(0.5 - halfFeather, 0.5 + halfFeather, t);
        }
    } else if (layer.kind == MaskKind::RadialGradient) {
        const double rx = std::max(0.05, std::abs(layer.x1 - layer.x0));
        const double ry = std::max(0.05, std::abs(layer.y1 - layer.y0));
        const double dist = std::hypot((u - layer.x0) / rx, (v - layer.y0) / ry);
        const double inner = std::max(0.0, 1.0 - std::clamp(layer.feather, 0.05, 1.0));
        weight = 1.0 - smoothstep(inner, 1.0 + std::clamp(layer.feather, 0.05, 1.0) * 0.35, dist);
    }
    return static_cast<float>(std::clamp(weight, 0.0, 1.0));
}

PreparedMaskLayer prepareMaskLayer(const MaskLayer& layer) {
    PreparedMaskLayer p;
    p.layer = layer;
    p.active = !layer.isNeutral();
    if (!p.active) return p;

    p.hasWb = (std::abs(layer.temperature) > 1e-6 || std::abs(layer.tint) > 1e-6);
    if (p.hasWb) {
        const double targetKelvin = std::clamp(6500.0 + layer.temperature * 35.0, 2000.0, 10000.0);
        const double targetTint = std::clamp(layer.tint, -100.0, 100.0);
        p.wbMatrix = bradfordAdaptation(whitePointForTemperature(targetKelvin, targetTint), jpegReferenceWhite());
    }
    p.hasExposure = std::abs(layer.exposure) > 1e-6;
    if (p.hasExposure) {
        p.expGain = std::exp2(std::clamp(layer.exposure, -4.0, 4.0));
    }
    p.hasLocalTone = (std::abs(layer.highlights) > 1e-6 || std::abs(layer.shadows) > 1e-6);
    p.hasTone = (std::abs(layer.contrast - 1.0) > 1e-6 || std::abs(layer.saturation - 1.0) > 1e-6);
    return p;
}

Pixel applyPreparedMaskLayer(Pixel srgb, double baseLuma, double maskWeight, const PreparedMaskLayer& prepared) {
    if (!prepared.active) return srgb;
    const auto& layer = prepared.layer;
    const double alpha = std::clamp(maskWeight * std::clamp(layer.opacity, 0.0, 1.0), 0.0, 1.0);
    if (alpha <= 1e-6) return srgb;

    Pixel graded = srgb;

    // 1. Linear exposure + precomputed Bradford WB shift with gentle highlight rolloff protection.
    if (prepared.hasExposure || prepared.hasWb) {
        Pixel xyz = decode(graded, Space::Srgb);
        if (prepared.hasWb) xyz = applyMatrix(prepared.wbMatrix, xyz);
        if (prepared.hasExposure) {
            for (double& ch : xyz) ch *= prepared.expGain;
        }
        // Convert XYZ -> linear sRGB and guard highlights against hard clipping when pushing +EV.
        static const Matrix3 xyzToSrgbLin{{
            { 3.240625477320053, -1.537207972210319, -0.498628598698248},
            {-0.968930714729319,  1.875756060885241,  0.041517523842954},
            { 0.055710120445511, -0.204021050598487,  1.056995942254388}
        }};
        Pixel lin = applyMatrix(xyzToSrgbLin, xyz);
        if (layer.exposure > 0.0) {
            const double rollStrength = std::clamp(layer.exposure * 0.22, 0.0, 0.40);
            lin = applyHighlightRolloff(lin, rollStrength);
        }
        for (int c = 0; c < 3; ++c) {
            const double v = std::clamp(lin[c], 0.0, 1.0);
            graded[c] = (v <= 0.0031308) ? 12.92 * v : 1.055 * std::pow(v, 1.0 / 2.4) - 0.055;
        }
    }

    // 2. Local highlights / shadows using guided base luma.
    if (prepared.hasLocalTone) {
        LabPixel lp = srgbToOklab(graded[0], graded[1], graded[2]);
        const double lRef = std::clamp(baseLuma, 0.0, 1.0);
        const double hiW = std::pow(smoothstep(0.42, 0.95, lRef), 1.25);
        const double shW = std::pow(1.0 - smoothstep(0.04, 0.55, lRef), 1.25);
        const double deltaL = layer.highlights * 0.24 * hiW * (1.0 - lp.L * 0.35) +
                              layer.shadows * 0.28 * shW * (1.0 - lp.L * 0.55);
        lp.L = std::clamp(lp.L + deltaL, 0.0, 1.0);
        graded = oklabToSrgb(lp.L, lp.a, lp.b);
    }

    // 3. Local S-curve contrast and OKLab saturation.
    if (prepared.hasTone) {
        const double c = std::clamp(layer.contrast, 0.5, 1.5);
        const double s = std::clamp(layer.saturation, 0.0, 2.0);
        graded = adjustTone(graded, c, s, 0.0, 0.0, PipelineVersion::V2);
    }

    Pixel out{};
    for (int i = 0; i < 3; ++i) {
        out[i] = std::clamp((1.0 - alpha) * srgb[i] + alpha * graded[i], 0.0, 1.0);
    }
    return out;
}

Pixel applyMaskLayerAdjustment(Pixel srgb, double baseLuma, double maskWeight, const MaskLayer& layer) {
    return applyPreparedMaskLayer(srgb, baseLuma, maskWeight, prepareMaskLayer(layer));
}

}  // namespace sony
