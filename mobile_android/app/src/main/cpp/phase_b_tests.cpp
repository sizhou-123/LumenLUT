#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "color_core.h"
#include "guided_filter.h"
#include "image_pipeline.h"
#include "raw_decoder.h"
#include <algorithm>
#include <cmath>
#include <filesystem>
#include <iostream>
#include <limits>
#include <sstream>
#include <stdexcept>
#include <vector>

namespace {
void check(bool ok, const char* msg) {
    if (!ok) throw std::runtime_error(msg);
}
template <class F>
void rejects(F action, const char* msg) {
    bool caught = false;
    try {
        action();
    } catch (const std::invalid_argument&) {
        caught = true;
    }
    check(caught, msg);
}
}  // namespace

int main() {
    try {
    // 1. Gamut compression: in-gamut colors stay untouched; out-of-gamut neon recovers smoothly.
    const sony::Pixel safeSrgbXyz = sony::decode({0.62, 0.35, 0.25}, sony::Space::Srgb);
    const sony::Pixel compSafe = sony::compressGamutLinear(safeSrgbXyz, sony::Space::Srgb, 1.0);
    for (int c = 0; c < 3; ++c) {
        check(std::abs(compSafe[c] - safeSrgbXyz[c]) < 1e-12, "In-gamut color must stay exact");
    }
    const sony::Pixel wideNeonXyz{0.65, 0.18, 0.95};
    const sony::Pixel rawNeonSrgb = sony::encode(wideNeonXyz, sony::Space::Srgb);
    check(rawNeonSrgb[1] < 0.0, "Wide neon fixture must have out-of-gamut negative channel");
    const sony::Pixel compNeon = sony::compressGamutLinear(wideNeonXyz, sony::Space::Srgb, 1.0);
    const sony::Pixel compNeonSrgb = sony::encode(compNeon, sony::Space::Srgb);
    for (int c = 0; c < 3; ++c) {
        check(compNeonSrgb[c] >= -1e-6, "Gamut compression must eliminate negative out-of-gamut channels");
    }
    check(sony::compressGamutLinear(wideNeonXyz, sony::Space::Srgb, 0.0) == wideNeonXyz, "Zero strength gamut compression must be identity");

    // 2. Highlight rolloff: preserves highlight separation above 1.0 and prevents hard clipping.
    const sony::Pixel h1{1.2, 1.2, 1.2};
    const sony::Pixel h2{2.8, 2.8, 2.8};
    const sony::Pixel r1 = sony::applyHighlightRolloff(h1, 0.6);
    const sony::Pixel r2 = sony::applyHighlightRolloff(h2, 0.6);
    check(r1[0] > 0.6 && r1[0] < r2[0] && r2[0] < 1.0, "Highlight rolloff must preserve tonal separation < 1.0");
    const sony::Pixel skewed{2.5, 1.1, 0.9};
    const sony::Pixel rolledSkewed = sony::applyHighlightRolloff(skewed, 0.8);
    check((rolledSkewed[0] - rolledSkewed[2]) < (1.0 - 0.9), "Highlight rolloff desaturates extreme peaks gently");
    const sony::Pixel hardClip = sony::applyHighlightRolloff({1.5, -0.2, 0.4}, 0.0);
    check(hardClip[0] == 1.0 && hardClip[1] == 0.0 && std::abs(hardClip[2] - 0.4) < 1e-12, "Zero rolloff clamps to [0,1]");

    // 3. Guided filter + local highlights/shadows: halo-free step preservation & tone recovery.
    {
        const int gw = 64, gh = 64;
        std::vector<float> stepLuma(static_cast<size_t>(gw) * gh);
        for (int y = 0; y < gh; ++y) {
            for (int x = 0; x < gw; ++x) {
                const float base = (x < 32) ? 0.12f : 0.88f;
                const float detail = ((x + y) % 2 == 0) ? 0.03f : -0.03f;
                stepLuma[static_cast<size_t>(y) * gw + x] = std::clamp(base + detail, 0.0f, 1.0f);
            }
        }
        const auto field = sony::buildGuidedField(stepLuma.data(), gw, gh, 6, 0.015f);
        const float leftBase = sony::sampleGuidedValue(field, 0.45, 0.5, 0.12f);
        const float rightBase = sony::sampleGuidedValue(field, 0.55, 0.5, 0.88f);
        check(leftBase < 0.25f && rightBase > 0.75f, "Guided filter must preserve sharp high-contrast step without halo");

        const sony::Pixel darkPx{0.10, 0.11, 0.13};
        const sony::Pixel lifted = sony::applyLocalHighlightsShadows(darkPx, 0.11, 0.0, 0.8);
        check(lifted[0] > darkPx[0] && lifted[1] > darkPx[1] && lifted[2] > darkPx[2], "Positive shadows must lift dark tones");
        const sony::Pixel brightPx{0.92, 0.88, 0.85};
        const sony::Pixel recovered = sony::applyLocalHighlightsShadows(brightPx, 0.90, -0.8, 0.0);
        check(recovered[0] < brightPx[0] && recovered[1] < brightPx[1], "Negative highlights must recover bright tones");
    }

    // 4. Memory HSL: selective band adjustments + neutral gray immunity + validation.
    {
        sony::MemoryHsl hsl;
        hsl.sky.luminance = -0.8;
        hsl.sky.saturation = 0.7;
        const sony::Pixel skyBlue{0.25, 0.52, 0.92};
        const sony::Pixel gray{0.5, 0.5, 0.5};
        const sony::Pixel skin{0.80, 0.58, 0.48};
        const sony::Pixel skyAdj = sony::applyMemoryHsl(skyBlue, hsl);
        const sony::Pixel grayAdj = sony::applyMemoryHsl(gray, hsl);
        const sony::Pixel skinAdj = sony::applyMemoryHsl(skin, hsl);
        check(skyAdj[2] > skyAdj[0] && skyAdj[1] < skyBlue[1], "Sky HSL darkens and deepens blue sky");
        for (int c = 0; c < 3; ++c) {
            check(std::abs(grayAdj[c] - gray[c]) < 1e-6, "Neutral gray must remain unchanged by HSL");
            check(std::abs(skinAdj[c] - skin[c]) < 0.02, "Sky HSL must not significantly shift skin tone");
        }
        sony::MemoryHsl badHsl;
        badHsl.skin.hue = 1.5;
        rejects([&] { sony::applyMemoryHsl(skin, badHsl); }, "Out-of-range HSL must throw");
        rejects([&] { sony::applyLocalHighlightsShadows(skin, 0.5, 1.5, 0.0); }, "Out-of-range highlights must throw");
    }

    // 5. Real Sony ARW highlight recovery & headroom verification (if real sample exists locally).
    const std::filesystem::path arwCandidate = "E:/song lutstudio/sony-lut-studio/.work/usb-frame-20261125T145604761565Z/DSC01921.ARW";
    if (std::filesystem::is_regular_file(arwCandidate)) {
        const auto v1Raw = sony::decodeRaw(arwCandidate.string(), 0.0, 0.0, nullptr, true, false);
        const auto v2Raw = sony::decodeRaw(arwCandidate.string(), 0.0, 0.0, nullptr, true, true);
        check(v1Raw.linearScale == 1.0 && v2Raw.linearScale >= 2.0 && v2Raw.linearScale <= 12.0,
              "Expected linearScale 1.0 for v1 and valid HDR headroom scale for v2");
        check(v1Raw.pixels->width == v2Raw.pixels->width && v1Raw.pixels->height == v2Raw.pixels->height, "Half-size RAW dimensions must match");
        const auto* p1 = reinterpret_cast<const unsigned short*>(v1Raw.pixels->data);
        const auto* p2 = reinterpret_cast<const unsigned short*>(v2Raw.pixels->data);
        const size_t totalPx = static_cast<size_t>(v1Raw.pixels->width) * v1Raw.pixels->height;
        double sumDiff = 0.0;
        size_t midCount = 0;
        double maxV2Scaled = 0.0;
        for (size_t i = 0; i < totalPx; i += 17) {
            const double y1 = p1[i * 3 + 1] / 65535.0;
            const double y2 = (p2[i * 3 + 1] / 65535.0) * v2Raw.linearScale;
            if (y2 > maxV2Scaled) maxV2Scaled = y2;
            if (y1 > 0.03 && y1 < 0.70) {
                sumDiff += std::abs(y1 - y2);
                ++midCount;
            }
        }
        const double meanMidDiff = midCount > 0 ? sumDiff / midCount : 0.0;
        std::cout << "DSC01921.ARW v2 linearScale = " << v2Raw.linearScale
                  << ", midtone mean delta = " << meanMidDiff
                  << ", max v2 scaled = " << maxV2Scaled << "\n";
        check(meanMidDiff < 0.02, "Real ARW v2 HDR headroom midtones must stay consistent with v1");
    }

    // 6. Phase B review fix: renderV2 S-Log3 input must honor highlightRolloff when strength == 1.0.
    {
        std::istringstream cubeStream("LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n");
        const auto idCube = sony::Cube::read(cubeStream);
        // S-Log3 1.0 corresponds to ~38.4x linear reflectance; use a bright S-Log3-encoded highlight (~0.92).
        const sony::Pixel brightXyz = sony::decode({0.96, 0.96, 0.96}, sony::Space::Slog3);
        const sony::Pixel noRoll = sony::renderV2(brightXyz, idCube, sony::Space::Slog3, sony::Space::Srgb, 1.0, 0.0, 1.0, 0.0);
        const sony::Pixel withRoll = sony::renderV2(brightXyz, idCube, sony::Space::Slog3, sony::Space::Srgb, 1.0, 0.0, 1.0, 0.8);
        check(noRoll[0] > 0.94 && withRoll[0] < noRoll[0] - 0.04 && withRoll[0] < 0.93,
              "renderV2 S-Log3 path must apply highlightRolloff smoothly");
    }

    // 7. Phase B review fix: mask local WB / negative EV must be C0 continuous at exposure=0 without jump.
    {
        sony::MaskLayer baseZero;
        baseZero.kind = sony::MaskKind::AutoSky;
        baseZero.exposure = 0.0;
        baseZero.temperature = 0.0;

        sony::MaskLayer tinyWarm = baseZero;
        tinyWarm.temperature = 1.0;

        sony::MaskLayer tinyNegEv = baseZero;
        tinyNegEv.exposure = -0.01;

        const sony::Pixel brightSky{0.96, 0.97, 0.99};
        const sony::Pixel outZero = sony::applyMaskLayerAdjustment(brightSky, 0.96, 1.0, baseZero);
        const sony::Pixel outWarm = sony::applyMaskLayerAdjustment(brightSky, 0.96, 1.0, tinyWarm);
        const sony::Pixel outNeg = sony::applyMaskLayerAdjustment(brightSky, 0.96, 1.0, tinyNegEv);
        for (int c = 0; c < 3; ++c) {
            check(std::abs(outWarm[c] - outZero[c]) < 0.02, "Tiny mask WB must not trigger a brightness jump on bright pixels");
            check(std::abs(outNeg[c] - outZero[c]) < 0.02, "Tiny negative mask EV must not trigger a brightness jump on bright pixels");
        }
    }

    std::cout << "Phase B color pipeline tests passed\n";
    return 0;
    } catch (const std::exception& e) {
        std::cerr << "PHASE_B_TEST_ERROR: " << e.what() << "\n";
        return 1;
    }
}
