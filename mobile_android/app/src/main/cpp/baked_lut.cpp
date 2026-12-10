#include "baked_lut.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <future>
#include <stdexcept>

namespace sony {
namespace {

const std::array<float, 65536>& rawShaperLut() {
    static const auto table = [] {
        std::array<float, 65536> vals{};
        for (int i = 0; i < 65536; ++i) {
            const double t = static_cast<double>(i) / 65535.0;
            vals[i] = static_cast<float>(std::pow(t, 1.0 / 2.4));
        }
        return vals;
    }();
    return table;
}

}  // namespace

float BakedColorLut::raw16ToShaper(unsigned short v) {
    return rawShaperLut()[v];
}

double BakedColorLut::shaperToUnitLinear(double s) {
    return std::pow(std::clamp(s, 0.0, 1.0), 2.4);
}

BakedColorLut BakedColorLut::bake(
    int gridSize,
    bool rawShaper,
    const std::function<Pixel(Pixel)>& evalFn,
    int workers,
    const std::atomic<bool>& cancelled
) {
    if (gridSize < 2 || gridSize > 129) {
        throw std::invalid_argument("Invalid baked LUT size");
    }
    BakedColorLut baked;
    baked.size_ = gridSize;
    baked.rawShaper_ = rawShaper;
    const size_t totalNodes = static_cast<size_t>(gridSize) * gridSize * gridSize;
    baked.table_.resize(totalNodes * 3);

    const double denom = static_cast<double>(gridSize - 1);
    const int workerCount = std::clamp(workers, 1, 8);

    auto bakeSlice = [&](int bStart, int bEnd) {
        for (int ib = bStart; ib < bEnd; ++ib) {
            if (cancelled.load()) throw std::runtime_error("Cancelled");
            const double sb = static_cast<double>(ib) / denom;
            const double vb = rawShaper ? shaperToUnitLinear(sb) : sb;
            for (int ig = 0; ig < gridSize; ++ig) {
                const double sg = static_cast<double>(ig) / denom;
                const double vg = rawShaper ? shaperToUnitLinear(sg) : sg;
                for (int ir = 0; ir < gridSize; ++ir) {
                    const double sr = static_cast<double>(ir) / denom;
                    const double vr = rawShaper ? shaperToUnitLinear(sr) : sr;
                    const Pixel out = evalFn({vr, vg, vb});
                    const size_t idx = ((static_cast<size_t>(ib) * gridSize + ig) * gridSize + ir) * 3;
                    baked.table_[idx + 0] = static_cast<float>(std::clamp(out[0], 0.0, 1.0));
                    baked.table_[idx + 1] = static_cast<float>(std::clamp(out[1], 0.0, 1.0));
                    baked.table_[idx + 2] = static_cast<float>(std::clamp(out[2], 0.0, 1.0));
                }
            }
        }
    };

    if (workerCount == 1 || gridSize < 16) {
        bakeSlice(0, gridSize);
    } else {
        std::vector<std::future<void>> tasks;
        tasks.reserve(workerCount);
        for (int i = 0; i < workerCount; ++i) {
            const int b0 = gridSize * i / workerCount;
            const int b1 = gridSize * (i + 1) / workerCount;
            tasks.push_back(std::async(std::launch::async, bakeSlice, b0, b1));
        }
        for (auto& t : tasks) t.get();
    }
    return baked;
}

Pixel BakedColorLut::applyUnitFloat(float u0, float u1, float u2) const {
    const int n = size_;
    const float scale = static_cast<float>(n - 1);
    const float x0 = std::clamp(u0, 0.0f, 1.0f) * scale;
    const float x1 = std::clamp(u1, 0.0f, 1.0f) * scale;
    const float x2 = std::clamp(u2, 0.0f, 1.0f) * scale;

    int l0 = std::min(static_cast<int>(x0), n - 2);
    int l1 = std::min(static_cast<int>(x1), n - 2);
    int l2 = std::min(static_cast<int>(x2), n - 2);

    const float f[3]{x0 - l0, x1 - l1, x2 - l2};
    int order[3]{0, 1, 2};
    if (f[order[1]] > f[order[0]]) std::swap(order[0], order[1]);
    if (f[order[2]] > f[order[1]]) std::swap(order[1], order[2]);
    if (f[order[1]] > f[order[0]]) std::swap(order[0], order[1]);

    const float* tbl = table_.data();
    const size_t strideY = static_cast<size_t>(n);
    const size_t strideZ = strideY * strideY;

    auto fetch = [&](int r, int g, int b, float out[3]) {
        const size_t off = (static_cast<size_t>(b) * strideZ + static_cast<size_t>(g) * strideY + static_cast<size_t>(r)) * 3;
        out[0] = tbl[off + 0];
        out[1] = tbl[off + 1];
        out[2] = tbl[off + 2];
    };

    float res[3], prev[3];
    fetch(l0, l1, l2, res);
    prev[0] = res[0]; prev[1] = res[1]; prev[2] = res[2];

    for (int i = 0; i < 3; ++i) {
        const int axis = order[i];
        if (axis == 0) ++l0;
        else if (axis == 1) ++l1;
        else ++l2;
        float cur[3];
        fetch(l0, l1, l2, cur);
        const float w = f[axis];
        res[0] += w * (cur[0] - prev[0]);
        res[1] += w * (cur[1] - prev[1]);
        res[2] += w * (cur[2] - prev[2]);
        prev[0] = cur[0]; prev[1] = cur[1]; prev[2] = cur[2];
    }
    return {res[0], res[1], res[2]};
}

Pixel BakedColorLut::applyRgb8(unsigned char r, unsigned char g, unsigned char b) const {
    constexpr float inv255 = 1.0f / 255.0f;
    return applyUnitFloat(r * inv255, g * inv255, b * inv255);
}

Pixel BakedColorLut::applyRaw16(unsigned short x, unsigned short y, unsigned short z) const {
    const auto& shaper = rawShaperLut();
    return applyUnitFloat(shaper[x], shaper[y], shaper[z]);
}

}  // namespace sony
