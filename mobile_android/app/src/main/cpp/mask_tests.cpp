#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "image_pipeline.h"
#include "pipeline_cache.h"
#include "scene_masks.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <jpeglib.h>
#include <stdexcept>
#include <vector>

namespace {
void check(bool ok, const char* msg) {
    if (!ok) throw std::runtime_error(msg);
}

void writeRgbJpeg(const std::string& path, const std::vector<unsigned char>& rgb, int w, int h) {
    jpeg_compress_struct cinfo{};
    jpeg_error_mgr jerr{};
    cinfo.err = jpeg_std_error(&jerr);
    jpeg_create_compress(&cinfo);
    FILE* fp = fopen(path.c_str(), "wb");
    check(fp != nullptr, "Failed to open test JPEG for writing");
    jpeg_stdio_dest(&cinfo, fp);
    cinfo.image_width = w;
    cinfo.image_height = h;
    cinfo.input_components = 3;
    cinfo.in_color_space = JCS_RGB;
    jpeg_set_defaults(&cinfo);
    jpeg_set_quality(&cinfo, 98, TRUE);
    for (int c = 0; c < 3; ++c) {
        cinfo.comp_info[c].h_samp_factor = 1;
        cinfo.comp_info[c].v_samp_factor = 1;
    }
    jpeg_start_compress(&cinfo, TRUE);
    for (int y = 0; y < h; ++y) {
        unsigned char* row = const_cast<unsigned char*>(rgb.data() + static_cast<size_t>(y) * w * 3);
        jpeg_write_scanlines(&cinfo, &row, 1);
    }
    jpeg_finish_compress(&cinfo);
    jpeg_destroy_compress(&cinfo);
    fclose(fp);
}
}  // namespace

int main() {
    try {
    // 1. Geometric mask evaluation (linear & radial).
    {
        sony::MaskLayer linear;
        linear.kind = sony::MaskKind::LinearGradient;
        linear.x0 = 0.5; linear.y0 = 0.0;
        linear.x1 = 0.5; linear.y1 = 1.0;
        linear.feather = 0.4;
        const float topW = sony::evaluateGeometricMask(linear, 0.5, 0.1);
        const float midW = sony::evaluateGeometricMask(linear, 0.5, 0.5);
        const float botW = sony::evaluateGeometricMask(linear, 0.5, 0.9);
        check(topW > 0.95f && std::abs(midW - 0.5f) < 0.05f && botW < 0.05f, "Linear gradient weights invalid");

        sony::MaskLayer radial;
        radial.kind = sony::MaskKind::RadialGradient;
        radial.x0 = 0.5; radial.y0 = 0.5;
        radial.x1 = 0.75; radial.y1 = 0.75;
        radial.feather = 0.4;
        const float centerW = sony::evaluateGeometricMask(radial, 0.5, 0.5);
        const float cornerW = sony::evaluateGeometricMask(radial, 0.02, 0.02);
        check(centerW > 0.98f && cornerW < 0.05f, "Radial gradient weights invalid");
    }

    // 2. Synthetic multi-region landscape + portrait scene segmentation test.
    const int w = 192, h = 144;
    std::vector<unsigned char> scene(static_cast<size_t>(w) * h * 3);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            unsigned char r = 0, g = 0, b = 0;
            const double dxHead = (x - w * 0.50) / 18.0;
            const double dyHead = (y - h * 0.46) / 22.0;
            const double dxTorso = (x - w * 0.50) / 28.0;
            const double dyTorso = (y - h * 0.74) / 26.0;
            if (dxHead * dxHead + dyHead * dyHead <= 1.0) {
                // Warm skin portrait region
                r = 224; g = 172; b = 142;
            } else if (dxTorso * dxTorso + dyTorso * dyTorso <= 1.0) {
                // Distinct deep subject garment
                r = 38; g = 42; b = 62;
            } else if (y < h * 0.42) {
                // Blue sky gradient at top
                r = 105; g = 165; b = 230;
            } else {
                // Lush green foliage at bottom
                r = 62; g = 146; b = 66;
            }
            const size_t off = (static_cast<size_t>(y) * w + x) * 3;
            scene[off] = r; scene[off + 1] = g; scene[off + 2] = b;
        }
    }

    const auto bundle = sony::analyzeSceneRgb8(scene.data(), w, h);
    auto hasKind = [&](sony::MaskKind kind) {
        return std::any_of(bundle.detected.begin(), bundle.detected.end(), [&](const auto& d) { return d.kind == kind; });
    };
    check(hasKind(sony::MaskKind::AutoSky), "Sky region should be detected");
    check(hasKind(sony::MaskKind::AutoFoliage), "Foliage region should be detected");
    check(hasKind(sony::MaskKind::AutoSkin), "Skin region should be detected");
    check(hasKind(sony::MaskKind::AutoSubject), "Subject region should be detected");

    const float skyAtTop = sony::sampleMaskMap(bundle.autoMasks[0], 0.15, 0.15);
    const float skyAtGrass = sony::sampleMaskMap(bundle.autoMasks[0], 0.15, 0.85);
    const float grassAtGrass = sony::sampleMaskMap(bundle.autoMasks[3], 0.15, 0.85);
    const float skinAtFace = sony::sampleMaskMap(bundle.autoMasks[2], 0.50, 0.46);
    const float skinAtSky = sony::sampleMaskMap(bundle.autoMasks[2], 0.15, 0.15);
    check(skyAtTop > 0.70f && skyAtGrass < 0.15f, "Sky mask spatial separation failed");
    check(grassAtGrass > 0.65f, "Foliage mask spatial accuracy failed");
    check(skinAtFace > 0.65f && skinAtSky < 0.10f, "Skin mask spatial separation failed");

    // 3. End-to-end mask grading, overlay preview-only isolation, and v1 immunity.
    const auto dir = std::filesystem::current_path() / "sony_mask_engine_test";
    std::filesystem::create_directories(dir);
    const auto jpgPath = (dir / "scene.jpg").string();
    const auto cubePath = (dir / "id.cube").string();
    const auto outJpgPath = (dir / "out.jpg").string();
    const auto iccPath = "E:/song lutstudio/sony-lut-studio/mobile_android/app/src/main/assets/srgb.icc";
    writeRgbJpeg(jpgPath, scene, w, h);
    std::ofstream(cubePath) << "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";

    sony::clearPipelineCaches();
    std::atomic<bool> cancel{false};
    const auto regions = sony::analyzePhotoScene(jpgPath, 1, cancel);
    check(!regions.empty(), "analyzePhotoScene must detect scene regions");

    sony::ImageParameters p;
    p.maximumEdge = 192;
    p.version = sony::PipelineVersion::V2;
    const auto baseline = sony::renderPreview(jpgPath, cubePath, p, cancel);

    sony::MaskLayer skyMask;
    skyMask.kind = sony::MaskKind::AutoSky;
    skyMask.enabled = true;
    skyMask.opacity = 1.0;
    skyMask.exposure = -1.5;
    skyMask.temperature = -40.0;
    p.masks.push_back(skyMask);

    const auto skyGraded = sony::renderPreview(jpgPath, cubePath, p, cancel);
    const size_t topOff = (static_cast<size_t>(20) * skyGraded.width + 25) * 4;
    const size_t grassOff = (static_cast<size_t>(120) * skyGraded.width + 25) * 4;
    check(skyGraded.rgba[topOff + 1] + 20 < baseline.rgba[topOff + 1], "Sky mask must darken sky region");
    check(std::abs(static_cast<int>(skyGraded.rgba[grassOff + 1]) - static_cast<int>(baseline.rgba[grassOff + 1])) <= 6,
          "Sky mask must leave grass region nearly untouched");

    // Overlay highlight check: preview shows copper tint, file export must never show overlay.
    p.overlayMaskIndex = 0;
    const auto overlayPreview = sony::renderPreview(jpgPath, cubePath, p, cancel);
    check(overlayPreview.rgba[topOff] > skyGraded.rgba[topOff] + 20, "Overlay preview should tint masked sky with copper");

    if (std::filesystem::is_regular_file(iccPath)) {
        sony::ImageParameters exportP = p;
        exportP.maximumEdge = 0;
        sony::renderFile(jpgPath, cubePath, outJpgPath, iccPath, exportP, cancel);
        sony::ImageParameters readBack;
        readBack.maximumEdge = 192;
        readBack.version = sony::PipelineVersion::V1;
        const auto exportedBack = sony::renderPreview(outJpgPath, cubePath, readBack, cancel);
        check(exportedBack.rgba[topOff] < overlayPreview.rgba[topOff] - 15, "Exported JPEG must not contain mask overlay tint");
    }

    // V1 must ignore all masks and Stage B settings.
    sony::ImageParameters v1Pure;
    v1Pure.maximumEdge = 192;
    v1Pure.version = sony::PipelineVersion::V1;
    const auto v1Base = sony::renderPreview(jpgPath, cubePath, v1Pure, cancel);
    sony::ImageParameters v1WithMasks = v1Pure;
    v1WithMasks.highlights = -0.8;
    v1WithMasks.shadows = 0.8;
    v1WithMasks.masks.push_back(skyMask);
    v1WithMasks.overlayMaskIndex = 0;
    const auto v1Ignored = sony::renderPreview(jpgPath, cubePath, v1WithMasks, cancel);
    check(v1Base.rgba == v1Ignored.rgba, "V1 pipeline must stay bit-exact and ignore Stage B/masks");

    // 4. Isoluminant chrominance boundary test for 3-channel RGB color guided filter.
    {
        const int gw = 64, gh = 64;
        const size_t gn = static_cast<size_t>(gw) * gh;
        std::vector<float> gR(gn), gG(gn), gB(gn), target(gn);
        for (int y = 0; y < gh; ++y) {
            for (int x = 0; x < gw; ++x) {
                const size_t idx = static_cast<size_t>(y) * gw + x;
                // Left half blue, right half green with identical luma (~0.50).
                if (x < 32) {
                    gR[idx] = 0.20f; gG[idx] = 0.35f; gB[idx] = 0.90f;
                    target[idx] = 1.0f;
                } else {
                    gR[idx] = 0.25f; gG[idx] = 0.62f; gB[idx] = 0.15f;
                    target[idx] = 0.0f;
                }
            }
        }
        const auto cgf = sony::buildColorGuidedField(gR.data(), gG.data(), gB.data(), target.data(), gw, gh, 4, 0.004f);
        const float leftEdge = sony::sampleColorGuidedValue(cgf, 30.0 / 63.0, 0.5, 0.20f, 0.35f, 0.90f);
        const float rightEdge = sony::sampleColorGuidedValue(cgf, 33.0 / 63.0, 0.5, 0.25f, 0.62f, 0.15f);
        check(leftEdge > 0.85f && rightEdge < 0.15f && (leftEdge - rightEdge) > 0.75f,
              "3-channel color guided filter must keep crisp isoluminant chromatic edges");
    }

    // 5. Rule-of-thirds off-center subject + shallow-DoF detection test.
    {
        const int sw = 240, sh = 180;
        std::vector<unsigned char> offImg(static_cast<size_t>(sw) * sh * 3);
        for (int y = 0; y < sh; ++y) {
            for (int x = 0; x < sw; ++x) {
                const double u = static_cast<double>(x) / (sw - 1);
                const double v = static_cast<double>(y) / (sh - 1);
                const double dSub = std::hypot((u - 0.25) / 0.12, (v - 0.52) / 0.22);
                const size_t off = (static_cast<size_t>(y) * sw + x) * 3;
                if (dSub <= 1.0) {
                    // Crisp textured subject at u=0.25 (left rule-of-thirds).
                    const int tex = ((x + y) % 2 == 0) ? 25 : -25;
                    offImg[off] = static_cast<unsigned char>(std::clamp(210 + tex, 0, 255));
                    offImg[off + 1] = static_cast<unsigned char>(std::clamp(115 + tex, 0, 255));
                    offImg[off + 2] = 75;
                } else {
                    // Soft blurred background across the frame.
                    offImg[off] = static_cast<unsigned char>(65 + 20 * u);
                    offImg[off + 1] = static_cast<unsigned char>(85 + 15 * v);
                    offImg[off + 2] = 95;
                }
            }
        }
        const auto offBundle = sony::analyzeSceneRgb8(offImg.data(), sw, sh);
        const float subAtThird = sony::sampleMaskColorGuided(offBundle.autoMasks[1], 0.25, 0.52, 210 / 255.0f, 115 / 255.0f, 75 / 255.0f);
        const float subAtBg = sony::sampleMaskColorGuided(offBundle.autoMasks[1], 0.80, 0.50, 81 / 255.0f, 92 / 255.0f, 95 / 255.0f);
        check(subAtThird > 0.65f && subAtBg < 0.25f, "Rule-of-thirds off-center subject segmentation failed");
    }

    // 6. Split sky behind tree trunk + blue water reflection at bottom (horizon + geodesic test).
    {
        const int tw = 240, th = 180;
        std::vector<unsigned char> treeSky(static_cast<size_t>(tw) * th * 3);
        for (int y = 0; y < th; ++y) {
            for (int x = 0; x < tw; ++x) {
                const double u = static_cast<double>(x) / (tw - 1);
                const double v = static_cast<double>(y) / (th - 1);
                const size_t off = (static_cast<size_t>(y) * tw + x) * 3;
                if (u > 0.44 && u < 0.56) {
                    // Central dark tree trunk splitting sky in half.
                    treeSky[off] = 68; treeSky[off + 1] = 48; treeSky[off + 2] = 35;
                } else if (v < 0.42) {
                    // Blue sky on left & right.
                    treeSky[off] = 105; treeSky[off + 1] = 165; treeSky[off + 2] = 232;
                } else if (v < 0.65) {
                    // Dark green mountain ridge acting as horizon barrier.
                    treeSky[off] = 42; treeSky[off + 1] = 90; treeSky[off + 2] = 48;
                } else {
                    // Blue water pond at bottom (must NOT be misclassified as sky).
                    treeSky[off] = 85; treeSky[off + 1] = 145; treeSky[off + 2] = 212;
                }
            }
        }
        const auto treeBundle = sony::analyzeSceneRgb8(treeSky.data(), tw, th);
        const float leftSky = sony::sampleMaskMap(treeBundle.autoMasks[0], 0.20, 0.20);
        const float rightSky = sony::sampleMaskMap(treeBundle.autoMasks[0], 0.80, 0.20);
        const float trunkW = sony::sampleMaskMap(treeBundle.autoMasks[0], 0.50, 0.20);
        const float bottomWater = sony::sampleMaskMap(treeBundle.autoMasks[0], 0.20, 0.85);
        check(leftSky > 0.65f && rightSky > 0.65f && trunkW < 0.25f && bottomWater < 0.20f,
              "Split sky + horizon water barrier segmentation failed");
    }

    // 7. Rough brick texture suppression in AutoSkin + adaptive low-key highlights + feather/rolloff + PreparedMaskLayer equivalence.
    {
        const int bw = 240, bh = 180;
        std::vector<unsigned char> skinBrick(static_cast<size_t>(bw) * bh * 3);
        for (int y = 0; y < bh; ++y) {
            for (int x = 0; x < bw; ++x) {
                const double u = static_cast<double>(x) / (bw - 1);
                const double v = static_cast<double>(y) / (bh - 1);
                const size_t off = (static_cast<size_t>(y) * bw + x) * 3;
                if (std::hypot((u - 0.30) / 0.14, (v - 0.50) / 0.22) <= 1.0) {
                    // Smooth human skin region.
                    skinBrick[off] = 220; skinBrick[off + 1] = 168; skinBrick[off + 2] = 140;
                } else {
                    // High-frequency rough brick texture with skin-like orange-red hue.
                    const int mortar = ((x % 6 == 0) || (y % 4 == 0)) ? -70 : 25;
                    skinBrick[off] = static_cast<unsigned char>(std::clamp(195 + mortar, 0, 255));
                    skinBrick[off + 1] = static_cast<unsigned char>(std::clamp(135 + mortar, 0, 255));
                    skinBrick[off + 2] = static_cast<unsigned char>(std::clamp(108 + mortar, 0, 255));
                }
            }
        }
        const auto sbBundle = sony::analyzeSceneRgb8(skinBrick.data(), bw, bh);
        const float skinScore = sony::sampleMaskMap(sbBundle.autoMasks[2], 0.30, 0.50);
        const float brickScore = sony::sampleMaskMap(sbBundle.autoMasks[2], 0.80, 0.50);
        check(skinScore > 0.60f && brickScore < 0.35f && skinScore > brickScore + 0.30f,
              "AutoSkin must prefer smooth skin over high-frequency brick texture");

        // Low-key night scene adaptive highlights detection (max lamp brightness ~0.46).
        const int nw = 320, nh = 240;
        std::vector<unsigned char> nightImg(static_cast<size_t>(nw) * nh * 3);
        for (int y = 0; y < nh; ++y) {
            for (int x = 0; x < nw; ++x) {
                const double u = static_cast<double>(x) / (nw - 1);
                const double v = static_cast<double>(y) / (nh - 1);
                const double lamp = std::exp(-((u - 0.5) * (u - 0.5) + (v - 0.45) * (v - 0.45)) / 0.015);
                const size_t off = (static_cast<size_t>(y) * nw + x) * 3;
                nightImg[off] = static_cast<unsigned char>(std::clamp(12 + 108 * lamp, 0.0, 255.0));
                nightImg[off + 1] = static_cast<unsigned char>(std::clamp(14 + 98 * lamp, 0.0, 255.0));
                nightImg[off + 2] = static_cast<unsigned char>(std::clamp(18 + 75 * lamp, 0.0, 255.0));
            }
        }
        const auto t0 = std::chrono::steady_clock::now();
        const auto nightBundle = sony::analyzeSceneRgb8(nightImg.data(), nw, nh);
        const double analyzeMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        std::cout << "320x240 analyzeSceneRgb8 elapsed = " << analyzeMs << " ms\n";
        const float lampHi = sony::sampleMaskMap(nightBundle.autoMasks[4], 0.50, 0.45);
        const float darkBgHi = sony::sampleMaskMap(nightBundle.autoMasks[4], 0.10, 0.10);
        check(lampHi > 0.55f && darkBgHi < 0.10f, "Adaptive low-key AutoHighlights detection failed");
        check(analyzeMs < 250.0, "320px scene analysis exceeded 250ms latency target");

        // Feather tightening vs softening check & PreparedMaskLayer parity + +2EV highlight rolloff guard.
        const float tight = sony::sampleMaskColorGuided(nightBundle.autoMasks[4], 0.50, 0.45, 0.47f, 0.44f, 0.36f, 0.05);
        const float soft = sony::sampleMaskColorGuided(nightBundle.autoMasks[4], 0.50, 0.45, 0.47f, 0.44f, 0.36f, 0.95);
        check(tight >= soft - 0.1f, "Feather mapping sanity check failed");

        sony::MaskLayer pushLayer;
        pushLayer.kind = sony::MaskKind::AutoSubject;
        pushLayer.exposure = 2.0;
        pushLayer.temperature = 30.0;
        pushLayer.contrast = 1.15;
        pushLayer.saturation = 1.2;
        const auto prep = sony::prepareMaskLayer(pushLayer);
        const sony::Pixel samplePx{0.55, 0.42, 0.30};
        const sony::Pixel viaPrep = sony::applyPreparedMaskLayer(samplePx, 0.45, 0.85, prep);
        const sony::Pixel viaWrap = sony::applyMaskLayerAdjustment(samplePx, 0.45, 0.85, pushLayer);
        for (int c = 0; c < 3; ++c) {
            check(std::abs(viaPrep[c] - viaWrap[c]) < 1e-12, "PreparedMaskLayer must match applyMaskLayerAdjustment");
            check(viaPrep[c] < 1.0, "Highlight rolloff inside +2EV mask should avoid hard 1.0 clipping");
        }
    }

    // 8. Phase B review fix: AutoMask consistency under monochrome / extreme global grading & post-LUT guided filter.
    {
        sony::clearPipelineCaches();
        sony::ImageParameters monoP;
        monoP.maximumEdge = 192;
        monoP.version = sony::PipelineVersion::V2;
        monoP.ev = 1.5;
        monoP.saturation = 0.0; // Monochrome global grade must NOT break original-image color-guided skin mask!
        const auto monoBase = sony::renderPreview(jpgPath, cubePath, monoP, cancel);

        sony::MaskLayer skinMask;
        skinMask.kind = sony::MaskKind::AutoSkin;
        skinMask.enabled = true;
        skinMask.opacity = 1.0;
        skinMask.feather = 0.25;
        monoP.masks.push_back(skinMask);
        monoP.overlayMaskIndex = 0;
        const auto monoOverlay = sony::renderPreview(jpgPath, cubePath, monoP, cancel);
        const size_t faceOff = (static_cast<size_t>(std::lround(h * 0.46)) * monoOverlay.width + static_cast<size_t>(std::lround(w * 0.50))) * 4;
        const size_t skyOff = (static_cast<size_t>(20) * monoOverlay.width + 25) * 4;
        // Overlay tints skin face copper (red > blue), while sky stays monochrome (red == blue).
        check(monoOverlay.rgba[faceOff] > monoOverlay.rgba[faceOff + 2] + 25,
              "AutoSkin mask must still isolate face using original RGB guide even when global image is B&W");
        check(std::abs(static_cast<int>(monoOverlay.rgba[skyOff]) - static_cast<int>(monoBase.rgba[skyOff])) <= 3,
              "AutoSkin overlay must stay off sky in B&W mode");

        // Post-LUT guided field consistency check with nonlinear contrast LUT + highlights/shadows.
        const auto nonlinCube = "E:/song lutstudio/sony-lut-studio/shared/test_vectors/nonlinear_m1.cube";
        if (std::filesystem::is_regular_file(nonlinCube)) {
            sony::ImageParameters pGui;
            pGui.maximumEdge = 192;
            pGui.version = sony::PipelineVersion::V2;
            pGui.highlights = -0.8;
            pGui.shadows = 0.8;
            const auto guiRes = sony::renderPreview(jpgPath, nonlinCube, pGui, cancel);
            const size_t coatOff = (static_cast<size_t>(std::lround(h * 0.74)) * guiRes.width + static_cast<size_t>(std::lround(w * 0.50))) * 4;
            check(guiRes.rgba[skyOff + 2] > guiRes.rgba[coatOff], "Post-LUT guided highlights/shadows must preserve tonal order");
        }
    }

    std::filesystem::remove_all(dir);
    std::cout << "Scene mask engine tests passed\n";
    return 0;
    } catch (const std::exception& e) {
        std::cerr << "MASK_TEST_ERROR: " << e.what() << "\n";
        return 1;
    }
}
