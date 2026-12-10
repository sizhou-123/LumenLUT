#pragma once
#include "color_core.h"
#include "guided_filter.h"
#include <array>
#include <cmath>
#include <vector>

namespace sony {

enum class MaskKind {
    AutoSky = 0,
    AutoSubject = 1,
    AutoSkin = 2,
    AutoFoliage = 3,
    AutoHighlights = 4,
    AutoShadows = 5,
    LinearGradient = 6,
    RadialGradient = 7
};

struct MaskLayer {
    MaskKind kind = MaskKind::AutoSky;
    bool enabled = true;
    bool inverted = false;
    double opacity = 1.0;     // 0..1
    double feather = 0.35;    // 0.05..1.0
    double x0 = 0.5, y0 = 0.25;
    double x1 = 0.5, y1 = 0.75;
    double exposure = 0.0;    // -4..4 EV
    double contrast = 1.0;    // 0.5..1.5
    double saturation = 1.0;  // 0..2
    double highlights = 0.0;  // -1..1
    double shadows = 0.0;     // -1..1
    double temperature = 0.0; // -100..100 relative warmth shift
    double tint = 0.0;        // -100..100 relative green/magenta shift

    bool isNeutral() const {
        return !enabled || opacity <= 1e-6 ||
               (std::abs(exposure) <= 1e-6 &&
                std::abs(contrast - 1.0) <= 1e-6 &&
                std::abs(saturation - 1.0) <= 1e-6 &&
                std::abs(highlights) <= 1e-6 &&
                std::abs(shadows) <= 1e-6 &&
                std::abs(temperature) <= 1e-6 &&
                std::abs(tint) <= 1e-6);
    }

    bool isAuto() const {
        const int k = static_cast<int>(kind);
        return k >= 0 && k <= 5;
    }
};

struct PreparedMaskLayer {
    MaskLayer layer;
    bool active = false;
    bool hasWb = false;
    Matrix3 wbMatrix{{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}};
    bool hasExposure = false;
    double expGain = 1.0;
    bool hasLocalTone = false;
    bool hasTone = false;
};

struct DetectedRegion {
    MaskKind kind = MaskKind::AutoSky;
    double coverage = 0.0;
    double confidence = 0.0;
};

struct MaskMap {
    int width = 0;
    int height = 0;
    double lowCut = 0.18;
    double highCut = 0.68;
    std::vector<float> alpha;
    ColorGuidedField colorGuide;

    bool empty() const {
        return width <= 0 || height <= 0 ||
               alpha.size() != static_cast<size_t>(width) * static_cast<size_t>(height);
    }
};

struct SceneAnalysisBundle {
    int width = 0;
    int height = 0;
    std::array<MaskMap, 6> autoMasks;
    std::vector<DetectedRegion> detected;
};

// Computes automatic scene segmentation masks (sky, subject, skin, foliage, highlights, shadows)
// at analysis resolution (max edge <= 320) from an sRGB8 buffer (width * height * 3).
SceneAnalysisBundle analyzeSceneRgb8(const unsigned char* srgb, int width, int height);

// Samples a mask map bilinearly at normalized coordinates (u, v in [0, 1]).
float sampleMaskMap(const MaskMap& map, double u, double v);

// Samples a mask using full-resolution 3-channel RGB color guided restoration + feather adjustment.
float sampleMaskColorGuided(const MaskMap& map, double u, double v, float r, float g, float b, double feather = 0.35);

// Evaluates resolution-independent geometric masks (LinearGradient / RadialGradient).
float evaluateGeometricMask(const MaskLayer& layer, double u, double v);

// Precomputes invariant per-layer transforms outside the per-pixel loop.
PreparedMaskLayer prepareMaskLayer(const MaskLayer& layer);

// Applies a precomputed mask layer's independent local color grading onto a delivery sRGB pixel.
Pixel applyPreparedMaskLayer(Pixel srgb, double baseLuma, double maskWeight, const PreparedMaskLayer& prepared);

// Convenience wrapper that prepares and applies one mask layer.
Pixel applyMaskLayerAdjustment(Pixel srgb, double baseLuma, double maskWeight, const MaskLayer& layer);

}  // namespace sony
