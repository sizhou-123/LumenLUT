#pragma once
#include <vector>

namespace sony {

struct GuidedField {
    int width = 0;
    int height = 0;
    std::vector<float> a;
    std::vector<float> b;

    bool empty() const {
        const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
        return width <= 0 || height <= 0 || a.size() != n || b.size() != n;
    }
};

// Builds a low-resolution guided filter linear model field (output ~= a * guide + b) in O(W*H).
GuidedField buildGuidedField(const float* guide, const float* target, int width, int height, int radius, float eps);

inline GuidedField buildGuidedField(const float* luma, int width, int height, int radius, float eps) {
    return buildGuidedField(luma, luma, width, height, radius, eps);
}

// Samples the guided output at normalized coordinates (u, v in [0, 1]) given high-res pixel guide value.
float sampleGuidedValue(const GuidedField& field, double u, double v, float guideValue);

// Refines a mask alpha map [0, 1] using the guide luma at the same resolution.
std::vector<float> refineMaskWithGuidedFilter(
    const float* guideLuma,
    const float* rawMask,
    int width,
    int height,
    int radius,
    float eps
);

// 3-channel RGB color guided filter model field (output ~= aR*r + aG*g + aB*b + b).
struct ColorGuidedField {
    int width = 0;
    int height = 0;
    std::vector<float> aR;
    std::vector<float> aG;
    std::vector<float> aB;
    std::vector<float> b;

    bool empty() const {
        const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
        return width <= 0 || height <= 0 || aR.size() != n || aG.size() != n || aB.size() != n || b.size() != n;
    }
};

// Builds a 3-channel color guided filter linear model field in O(W*H).
ColorGuidedField buildColorGuidedField(
    const float* guideR,
    const float* guideG,
    const float* guideB,
    const float* target,
    int width,
    int height,
    int radius,
    float eps
);

// Samples the 3-channel color guided output at normalized (u, v in [0, 1]) given pixel (r, g, b).
float sampleColorGuidedValue(const ColorGuidedField& field, double u, double v, float r, float g, float b);

// Evaluates the 3-channel color guided output at the same resolution as the field.
std::vector<float> evalColorGuidedMap(
    const ColorGuidedField& field,
    const float* guideR,
    const float* guideG,
    const float* guideB
);

}  // namespace sony
