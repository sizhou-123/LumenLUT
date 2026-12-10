#include "guided_filter.h"
#include <algorithm>
#include <cmath>
#include <stdexcept>

namespace sony {
namespace {

void boxFilterSeparable(const float* src, int w, int h, int r, std::vector<float>& tmp, std::vector<float>& dst) {
    const size_t n = static_cast<size_t>(w) * static_cast<size_t>(h);
    tmp.resize(n);
    dst.resize(n);
    if (r <= 0) {
        std::copy_n(src, n, dst.data());
        return;
    }

    const int diam = 2 * r + 1;
    const double invDiam = 1.0 / static_cast<double>(diam);

    // Horizontal pass with clamp-to-edge padding and double accumulator to eliminate drift.
    for (int y = 0; y < h; ++y) {
        const float* row = src + static_cast<size_t>(y) * w;
        float* outRow = tmp.data() + static_cast<size_t>(y) * w;
        double sum = static_cast<double>(row[0]) * (r + 1);
        for (int dx = 1; dx <= r; ++dx) {
            sum += row[std::min(dx, w - 1)];
        }
        outRow[0] = static_cast<float>(sum * invDiam);
        for (int x = 1; x < w; ++x) {
            const int addIdx = std::min(x + r, w - 1);
            const int subIdx = std::max(x - r - 1, 0);
            sum += static_cast<double>(row[addIdx]) - static_cast<double>(row[subIdx]);
            outRow[x] = static_cast<float>(sum * invDiam);
        }
    }

    // Vertical pass.
    std::vector<double> colSum(w, 0.0);
    for (int x = 0; x < w; ++x) {
        colSum[x] = static_cast<double>(tmp[x]) * (r + 1);
    }
    for (int dy = 1; dy <= r; ++dy) {
        const int sy = std::min(dy, h - 1);
        const float* row = tmp.data() + static_cast<size_t>(sy) * w;
        for (int x = 0; x < w; ++x) colSum[x] += row[x];
    }
    for (int x = 0; x < w; ++x) {
        dst[x] = static_cast<float>(colSum[x] * invDiam);
    }
    for (int y = 1; y < h; ++y) {
        const int addY = std::min(y + r, h - 1);
        const int subY = std::max(y - r - 1, 0);
        const float* addRow = tmp.data() + static_cast<size_t>(addY) * w;
        const float* subRow = tmp.data() + static_cast<size_t>(subY) * w;
        float* outRow = dst.data() + static_cast<size_t>(y) * w;
        for (int x = 0; x < w; ++x) {
            colSum[x] += static_cast<double>(addRow[x]) - static_cast<double>(subRow[x]);
            outRow[x] = static_cast<float>(colSum[x] * invDiam);
        }
    }
}

}  // namespace

GuidedField buildGuidedField(const float* guide, const float* target, int width, int height, int radius, float eps) {
    if (!guide || !target || width <= 0 || height <= 0 || eps <= 0.0f) {
        throw std::invalid_argument("Invalid guided filter inputs");
    }
    const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
    const int r = std::max(1, radius);

    std::vector<float> tmp;
    std::vector<float> meanI, meanP, prodII(n), prodIP(n), corrI, corrIP;
    for (size_t i = 0; i < n; ++i) {
        const float g = guide[i];
        const float p = target[i];
        prodII[i] = g * g;
        prodIP[i] = g * p;
    }

    boxFilterSeparable(guide, width, height, r, tmp, meanI);
    if (guide == target) {
        meanP = meanI;
    } else {
        boxFilterSeparable(target, width, height, r, tmp, meanP);
    }
    boxFilterSeparable(prodII.data(), width, height, r, tmp, corrI);
    if (guide == target) {
        corrIP = corrI;
    } else {
        boxFilterSeparable(prodIP.data(), width, height, r, tmp, corrIP);
    }

    std::vector<float> aRaw(n), bRaw(n);
    for (size_t i = 0; i < n; ++i) {
        const float mI = meanI[i];
        const float mP = meanP[i];
        const float varI = std::max(0.0f, corrI[i] - mI * mI);
        const float covIP = corrIP[i] - mI * mP;
        const float aVal = covIP / (varI + eps);
        aRaw[i] = aVal;
        bRaw[i] = mP - aVal * mI;
    }

    GuidedField field;
    field.width = width;
    field.height = height;
    boxFilterSeparable(aRaw.data(), width, height, r, tmp, field.a);
    boxFilterSeparable(bRaw.data(), width, height, r, tmp, field.b);
    return field;
}

float sampleGuidedValue(const GuidedField& field, double u, double v, float guideValue) {
    if (field.empty()) return std::clamp(guideValue, 0.0f, 1.0f);
    const double fx = std::clamp(u, 0.0, 1.0) * std::max(0, field.width - 1);
    const double fy = std::clamp(v, 0.0, 1.0) * std::max(0, field.height - 1);
    const int x0 = static_cast<int>(std::floor(fx));
    const int y0 = static_cast<int>(std::floor(fy));
    const int x1 = std::min(x0 + 1, field.width - 1);
    const int y1 = std::min(y0 + 1, field.height - 1);
    const float tx = static_cast<float>(fx - x0);
    const float ty = static_cast<float>(fy - y0);

    const size_t idx00 = static_cast<size_t>(y0) * field.width + x0;
    const size_t idx10 = static_cast<size_t>(y0) * field.width + x1;
    const size_t idx01 = static_cast<size_t>(y1) * field.width + x0;
    const size_t idx11 = static_cast<size_t>(y1) * field.width + x1;

    const float a0 = field.a[idx00] + tx * (field.a[idx10] - field.a[idx00]);
    const float a1 = field.a[idx01] + tx * (field.a[idx11] - field.a[idx01]);
    const float a = a0 + ty * (a1 - a0);

    const float b0 = field.b[idx00] + tx * (field.b[idx10] - field.b[idx00]);
    const float b1 = field.b[idx01] + tx * (field.b[idx11] - field.b[idx01]);
    const float b = b0 + ty * (b1 - b0);

    return std::clamp(a * guideValue + b, 0.0f, 1.0f);
}

std::vector<float> refineMaskWithGuidedFilter(
    const float* guideLuma,
    const float* rawMask,
    int width,
    int height,
    int radius,
    float eps
) {
    const GuidedField field = buildGuidedField(guideLuma, rawMask, width, height, radius, eps);
    const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
    std::vector<float> refined(n);
    for (size_t i = 0; i < n; ++i) {
        refined[i] = std::clamp(field.a[i] * guideLuma[i] + field.b[i], 0.0f, 1.0f);
    }
    return refined;
}

ColorGuidedField buildColorGuidedField(
    const float* guideR,
    const float* guideG,
    const float* guideB,
    const float* target,
    int width,
    int height,
    int radius,
    float eps
) {
    if (!guideR || !guideG || !guideB || !target || width <= 0 || height <= 0 || eps <= 0.0f) {
        throw std::invalid_argument("Invalid color guided filter inputs");
    }
    const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
    const int r = std::max(1, radius);
    std::vector<float> tmp;
    std::vector<float> prod(n);

    auto boxOf = [&](const float* src, std::vector<float>& out) {
        boxFilterSeparable(src, width, height, r, tmp, out);
    };
    auto boxProd = [&](const float* x, const float* y, std::vector<float>& out) {
        for (size_t i = 0; i < n; ++i) prod[i] = x[i] * y[i];
        boxFilterSeparable(prod.data(), width, height, r, tmp, out);
    };

    std::vector<float> mR, mG, mB, mP;
    boxOf(guideR, mR);
    boxOf(guideG, mG);
    boxOf(guideB, mB);
    boxOf(target, mP);

    std::vector<float> cRR, cRG, cRB, cGG, cGB, cBB;
    boxProd(guideR, guideR, cRR);
    boxProd(guideR, guideG, cRG);
    boxProd(guideR, guideB, cRB);
    boxProd(guideG, guideG, cGG);
    boxProd(guideG, guideB, cGB);
    boxProd(guideB, guideB, cBB);

    std::vector<float> cRP, cGP, cBP;
    boxProd(guideR, target, cRP);
    boxProd(guideG, target, cGP);
    boxProd(guideB, target, cBP);

    std::vector<float> aRRaw(n), aGRaw(n), aBRaw(n), bRaw(n);
    const double reg = static_cast<double>(eps);

    for (size_t i = 0; i < n; ++i) {
        const double mr = mR[i], mg = mG[i], mb = mB[i], mp = mP[i];
        const double s00 = std::max(0.0, static_cast<double>(cRR[i]) - mr * mr) + reg;
        const double s01 = static_cast<double>(cRG[i]) - mr * mg;
        const double s02 = static_cast<double>(cRB[i]) - mr * mb;
        const double s11 = std::max(0.0, static_cast<double>(cGG[i]) - mg * mg) + reg;
        const double s12 = static_cast<double>(cGB[i]) - mg * mb;
        const double s22 = std::max(0.0, static_cast<double>(cBB[i]) - mb * mb) + reg;

        // Cofactors of symmetric 3x3 matrix (Sigma + eps*I).
        const double cof00 = s11 * s22 - s12 * s12;
        const double cof01 = s02 * s12 - s01 * s22;
        const double cof02 = s01 * s12 - s02 * s11;
        const double cof11 = s00 * s22 - s02 * s02;
        const double cof12 = s02 * s01 - s00 * s12;
        const double cof22 = s00 * s11 - s01 * s01;

        const double det = s00 * cof00 + s01 * cof01 + s02 * cof02;
        const double invDet = (det > 1e-18) ? (1.0 / det) : 0.0;

        const double covR = static_cast<double>(cRP[i]) - mr * mp;
        const double covG = static_cast<double>(cGP[i]) - mg * mp;
        const double covB = static_cast<double>(cBP[i]) - mb * mp;

        const double ar = (cof00 * covR + cof01 * covG + cof02 * covB) * invDet;
        const double ag = (cof01 * covR + cof11 * covG + cof12 * covB) * invDet;
        const double ab = (cof02 * covR + cof12 * covG + cof22 * covB) * invDet;

        aRRaw[i] = static_cast<float>(ar);
        aGRaw[i] = static_cast<float>(ag);
        aBRaw[i] = static_cast<float>(ab);
        bRaw[i] = static_cast<float>(mp - (ar * mr + ag * mg + ab * mb));
    }

    ColorGuidedField field;
    field.width = width;
    field.height = height;
    boxOf(aRRaw.data(), field.aR);
    boxOf(aGRaw.data(), field.aG);
    boxOf(aBRaw.data(), field.aB);
    boxOf(bRaw.data(), field.b);
    return field;
}

float sampleColorGuidedValue(const ColorGuidedField& field, double u, double v, float r, float g, float b) {
    if (field.empty()) return 0.0f;
    const double fx = std::clamp(u, 0.0, 1.0) * std::max(0, field.width - 1);
    const double fy = std::clamp(v, 0.0, 1.0) * std::max(0, field.height - 1);
    const int x0 = static_cast<int>(std::floor(fx));
    const int y0 = static_cast<int>(std::floor(fy));
    const int x1 = std::min(x0 + 1, field.width - 1);
    const int y1 = std::min(y0 + 1, field.height - 1);
    const float tx = static_cast<float>(fx - x0);
    const float ty = static_cast<float>(fy - y0);

    const size_t i00 = static_cast<size_t>(y0) * field.width + x0;
    const size_t i10 = static_cast<size_t>(y0) * field.width + x1;
    const size_t i01 = static_cast<size_t>(y1) * field.width + x0;
    const size_t i11 = static_cast<size_t>(y1) * field.width + x1;

    auto bilerp = [&](const std::vector<float>& ch) {
        const float top = ch[i00] + tx * (ch[i10] - ch[i00]);
        const float bot = ch[i01] + tx * (ch[i11] - ch[i01]);
        return top + ty * (bot - top);
    };

    const float val = bilerp(field.aR) * r + bilerp(field.aG) * g + bilerp(field.aB) * b + bilerp(field.b);
    return std::clamp(val, 0.0f, 1.0f);
}

std::vector<float> evalColorGuidedMap(
    const ColorGuidedField& field,
    const float* guideR,
    const float* guideG,
    const float* guideB
) {
    if (field.empty() || !guideR || !guideG || !guideB) return {};
    const size_t n = static_cast<size_t>(field.width) * static_cast<size_t>(field.height);
    std::vector<float> out(n);
    for (size_t i = 0; i < n; ++i) {
        const float val = field.aR[i] * guideR[i] + field.aG[i] * guideG[i] + field.aB[i] * guideB[i] + field.b[i];
        out[i] = std::clamp(val, 0.0f, 1.0f);
    }
    return out;
}

}  // namespace sony
