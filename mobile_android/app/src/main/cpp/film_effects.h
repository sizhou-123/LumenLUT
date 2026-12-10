#pragma once
#include "color_core.h"
#include <atomic>
#include <vector>

namespace sony {

enum class DiffusionType {
    None = 0,
    BlackMist = 1,
    WhiteMist = 2,
    WarmBlackMist = 3
};

struct FilmEffectsParameters {
    DiffusionType diffusionType = DiffusionType::None;
    double diffusionStrength = 0.0;   // 0..1
    double diffusionRadius = 0.75;    // 0.2..1.5
    double diffusionThreshold = 0.55; // 0..1
    double diffusionWarmth = 0.55;    // 0..1
    double halationStrength = 0.0;    // 0..1
    double halationRadius = 0.65;     // 0.2..1.5
    double grainAmount = 0.0;         // 0..1
    double grainSize = 1.0;           // 0.5..2.5
    double grainRoughness = 0.35;     // 0..1
    double grainColor = 0.15;         // 0..1

    bool hasDiffusion() const {
        return diffusionType != DiffusionType::None && diffusionStrength > 1e-6;
    }
    bool hasHalation() const {
        return halationStrength > 1e-6;
    }
    bool hasGlowPass() const {
        return hasDiffusion() || hasHalation();
    }
    bool hasGrain() const {
        return grainAmount > 1e-6;
    }
    bool isNeutral() const {
        return !hasGlowPass() && !hasGrain();
    }
};

struct OpticalGlowField {
    int width = 0;
    int height = 0;
    std::vector<float> diffusionRgb; // linear RGB, size = width * height * 3
    std::vector<float> halationRgb;  // linear RGB, size = width * height * 3

    bool empty() const {
        return width <= 0 || height <= 0 || (diffusionRgb.empty() && halationRgb.empty());
    }
};

void validateFilmEffects(const FilmEffectsParameters& f);

OpticalGlowField buildOpticalGlowField(
    const std::vector<float>& gradedSrgb,
    int width,
    int height,
    const FilmEffectsParameters& params,
    const std::atomic<bool>& cancelled
);

Pixel applyFilmEffectsPixel(
    Pixel srgb,
    double u,
    double v,
    double aspectRatio,
    const OpticalGlowField& glow,
    const FilmEffectsParameters& params
);

} // namespace sony
