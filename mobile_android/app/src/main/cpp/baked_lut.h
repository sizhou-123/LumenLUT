#pragma once
#include "color_core.h"
#include <atomic>
#include <functional>
#include <vector>

namespace sony {

// Pre-baked 3D lookup table in perceptual sRGB/shaper space for fast full-resolution export.
// Replaces per-pixel transcendental math + Bradford + OKLab + 3D LUT with a single tetrahedral fetch.
class BakedColorLut {
public:
    int size() const { return size_; }
    bool empty() const { return size_ < 2 || table_.empty(); }
    bool usesRawShaper() const { return rawShaper_; }

    static BakedColorLut bake(
        int gridSize,
        bool rawShaper,
        const std::function<Pixel(Pixel)>& evalFn,
        int workers,
        const std::atomic<bool>& cancelled
    );

    // Fast lookups returning sRGB in [0, 1]^3.
    Pixel applyUnitFloat(float u0, float u1, float u2) const;
    Pixel applyRgb8(unsigned char r, unsigned char g, unsigned char b) const;
    Pixel applyRaw16(unsigned short x, unsigned short y, unsigned short z) const;

    // Exposed for unit testing of shaper roundtrip accuracy.
    static float raw16ToShaper(unsigned short v);
    static double shaperToUnitLinear(double s);

private:
    int size_ = 0;
    bool rawShaper_ = false;
    std::vector<float> table_; // size_^3 * 3 in (b, g, r) order matching Cube::apply.
};

}  // namespace sony
