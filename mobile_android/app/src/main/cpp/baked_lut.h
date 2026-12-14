#pragma once
#include "color_core.h"
#include <atomic>
#include <functional>
#include <vector>

namespace sony {

// Tetrahedral interpolation in encoded RGB. High-curvature areas blend
// toward the original transform instead of interpolating across a hard edge.
class BakedColorLut {
public:
    int size() const { return size_; }
    bool empty() const { return size_ < 2 || table_.empty(); }
    // rawScale > 0 takes actual linear XYZ as transform input. Zero takes
    // sRGB. Captures in evalFn must stay valid throughout the render.
    static BakedColorLut bake(
        int gridSize,
        double rawScale,
        std::function<Pixel(Pixel)> evalFn,
        int workers,
        const std::atomic<bool>& cancelled
    );

    // Fast lookups returning sRGB in [0, 1]^3.
    Pixel applyUnitFloat(float u0, float u1, float u2) const;
    Pixel applyRgb8(unsigned char r, unsigned char g, unsigned char b) const;
    Pixel applyRaw16(unsigned short x, unsigned short y, unsigned short z) const;

private:
    struct alignas(16) Node { float r, g, b, curvature; };
    Pixel lookup(float x, float y, float z, Pixel original) const;
    void measureCurvature(const std::atomic<bool>& cancelled);
    int size_ = 0;
    double rawScale_ = 0.;
    std::function<Pixel(Pixel)> exact_;
    std::vector<Node> table_;
};

}  // namespace sony
