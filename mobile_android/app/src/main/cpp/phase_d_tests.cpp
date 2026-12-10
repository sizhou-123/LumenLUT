#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "film_effects.h"
#include "image_pipeline.h"
#include "pipeline_cache.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <jpeglib.h>
#include <limits>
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
    check(fp != nullptr, "Failed to open test JPEG");
    jpeg_stdio_dest(&cinfo, fp);
    cinfo.image_width = w;
    cinfo.image_height = h;
    cinfo.input_components = 3;
    cinfo.in_color_space = JCS_RGB;
    jpeg_set_defaults(&cinfo);
    jpeg_set_quality(&cinfo, 99, TRUE);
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

double pixelLumaAt(const sony::PreviewPixels& img, int x, int y) {
    const size_t off = (static_cast<size_t>(y) * img.width + x) * 4;
    return (0.2126 * img.rgba[off] + 0.7152 * img.rgba[off + 1] + 0.0722 * img.rgba[off + 2]) / 255.0;
}
} // namespace

int main() {
    try {
        const auto dir = std::filesystem::current_path() / "sony_phase_d_test";
        std::filesystem::create_directories(dir);
        const auto idCube = (dir / "id.cube").string();
        std::ofstream(idCube) << "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";

        // Synthetic high-contrast night scene: dark background, bright lamp at center, mid-gray patch at top-left, black corner at bottom-right.
        const int w = 480, h = 360;
        std::vector<unsigned char> scene(static_cast<size_t>(w) * h * 3, 12);
        for (int y = 0; y < h; ++y) {
            for (int x = 0; x < w; ++x) {
                const size_t off = (static_cast<size_t>(y) * w + x) * 3;
                // Pure black corner far from light
                if (x >= w - 90 && y >= h - 90) {
                    scene[off] = 0; scene[off + 1] = 0; scene[off + 2] = 0;
                    continue;
                }
                // Neutral mid-gray patch at top-left (far from center lamp)
                if (x >= 20 && x < 110 && y >= 20 && y < 110) {
                    scene[off] = 128; scene[off + 1] = 128; scene[off + 2] = 128;
                    continue;
                }
                // Bright white lamp circle at center (radius 24px)
                const double dist = std::hypot(x - w * 0.5, y - h * 0.5);
                if (dist <= 24.0) {
                    scene[off] = 255; scene[off + 1] = 255; scene[off + 2] = 255;
                }
            }
        }
        const auto jpgPath = (dir / "night_test.jpg").string();
        writeRgbJpeg(jpgPath, scene, w, h);

        sony::clearPipelineCaches();
        std::atomic<bool> cancel{false};

        // 1. Neutral vs v1 zero-regression check.
        sony::ImageParameters baseP;
        baseP.maximumEdge = 480;
        baseP.version = sony::PipelineVersion::V2;
        const auto neutralOut = sony::renderPreview(jpgPath, idCube, baseP, cancel);

        sony::ImageParameters v1P;
        v1P.maximumEdge = 480;
        v1P.version = sony::PipelineVersion::V1;
        const auto v1Clean = sony::renderPreview(jpgPath, idCube, v1P, cancel);
        v1P.film.diffusionType = sony::DiffusionType::WhiteMist;
        v1P.film.diffusionStrength = 0.8;
        v1P.film.halationStrength = 0.8;
        v1P.film.grainAmount = 0.8;
        const auto v1WithFilm = sony::renderPreview(jpgPath, idCube, v1P, cancel);
        check(v1Clean.rgba == v1WithFilm.rgba, "v1 pipeline must ignore Stage D film effects bit-exact");

        // 2. Black Mist: locks pure black far from light (< 1/255 lift), creates smooth monotonic halo around lamp.
        sony::ImageParameters bmQuarter = baseP;
        bmQuarter.film.diffusionType = sony::DiffusionType::BlackMist;
        bmQuarter.film.diffusionStrength = 0.42;
        bmQuarter.film.diffusionThreshold = 0.55;
        const auto bm14 = sony::renderPreview(jpgPath, idCube, bmQuarter, cancel);

        sony::ImageParameters bmHalf = bmQuarter;
        bmHalf.film.diffusionStrength = 0.75;
        const auto bm12 = sony::renderPreview(jpgPath, idCube, bmHalf, cancel);

        const int farBlackIdx = ((h - 15) * w + (w - 15)) * 4;
        check(bm14.rgba[farBlackIdx] <= 1 && bm14.rgba[farBlackIdx + 1] <= 1 && bm14.rgba[farBlackIdx + 2] <= 1,
              "Black Mist lifted pure black far from light source");

        const double haloBase = pixelLumaAt(neutralOut, w / 2 + 34, h / 2);
        const double halo14 = pixelLumaAt(bm14, w / 2 + 34, h / 2);
        const double halo12 = pixelLumaAt(bm12, w / 2 + 34, h / 2);
        std::cout << "Black Mist halo around lamp: base=" << haloBase << ", 1/4=" << halo14 << ", 1/2=" << halo12 << "\n";
        check(halo14 > haloBase + 0.03 && halo12 > halo14 + 0.015, "Black Mist halo did not grow monotonically");

        // 3. White Mist: veiling glare softly lifts shadows and lowers micro-contrast.
        sony::ImageParameters wmP = baseP;
        wmP.film.diffusionType = sony::DiffusionType::WhiteMist;
        wmP.film.diffusionStrength = 0.55;
        wmP.film.diffusionThreshold = 0.22;
        const auto wmOut = sony::renderPreview(jpgPath, idCube, wmP, cancel);
        const double wmBlackLuma = pixelLumaAt(wmOut, w - 15, h - 15);
        std::cout << "White Mist far-dark lift: " << wmBlackLuma << "\n";
        check(wmBlackLuma > 0.015 && wmBlackLuma < 0.15, "White Mist soft shadow lift out of range");

        // 4. Warm Black Mist: halo R > B while far neutral gray stays unbiased.
        sony::ImageParameters wbmP = baseP;
        wbmP.film.diffusionType = sony::DiffusionType::WarmBlackMist;
        wbmP.film.diffusionStrength = 0.65;
        wbmP.film.diffusionThreshold = 0.50;
        wbmP.film.diffusionWarmth = 0.90;
        const auto wbmOut = sony::renderPreview(jpgPath, idCube, wbmP, cancel);
        const size_t haloOff = (static_cast<size_t>(h / 2) * w + (w / 2 + 36)) * 4;
        check(wbmOut.rgba[haloOff] > wbmOut.rgba[haloOff + 2] + 5, "Warm Black Mist halo must be warmer (R > B)");
        const size_t grayOff = (static_cast<size_t>(60) * w + 60) * 4;
        const int graySpread = std::abs(static_cast<int>(wbmOut.rgba[grayOff]) - static_cast<int>(wbmOut.rgba[grayOff + 2]));
        check(graySpread <= 3, "Warm Black Mist tinted far neutral mid-gray unexpectedly");

        // 5. Film Halation: R >> G/B in edge ring, while center lamp core stays near-white.
        sony::ImageParameters halP = baseP;
        halP.film.halationStrength = 0.80;
        halP.film.halationRadius = 0.70;
        const auto halOut = sony::renderPreview(jpgPath, idCube, halP, cancel);
        const size_t halRingOff = (static_cast<size_t>(h / 2) * w + (w / 2 + 28)) * 4;
        const int halR = halOut.rgba[halRingOff];
        const int halG = halOut.rgba[halRingOff + 1];
        const int halB = halOut.rgba[halRingOff + 2];
        std::cout << "Halation edge ring RGB=(" << halR << "," << halG << "," << halB << ")\n";
        check(halR > halG + 25 && halR > halB + 35, "Halation ring must be predominantly red-orange");
        const size_t coreOff = (static_cast<size_t>(h / 2) * w + (w / 2)) * 4;
        check(halOut.rgba[coreOff] >= 245 && halOut.rgba[coreOff + 1] >= 240 && halOut.rgba[coreOff + 2] >= 235,
              "Halation tinted bright lamp core instead of keeping it white");

        // 6. Physical Grain: midtone std >> black/white std; deterministic; tile matches full preview.
        sony::ImageParameters grP = baseP;
        grP.film.grainAmount = 0.70;
        grP.film.grainSize = 1.1;
        grP.film.grainRoughness = 0.4;
        grP.film.grainColor = 0.2;
        const auto grOut1 = sony::renderPreview(jpgPath, idCube, grP, cancel);
        const auto grOut2 = sony::renderPreview(jpgPath, idCube, grP, cancel);
        check(grOut1.rgba == grOut2.rgba, "Film grain must be deterministic");

        auto regionStd = [&](int x0, int y0, int x1, int y1) {
            double sum = 0.0, sum2 = 0.0;
            int cnt = 0;
            for (int y = y0; y < y1; ++y) {
                for (int x = x0; x < x1; ++x) {
                    const double l = pixelLumaAt(grOut1, x, y);
                    sum += l; sum2 += l * l; ++cnt;
                }
            }
            const double mean = sum / cnt;
            return std::sqrt(std::max(0.0, sum2 / cnt - mean * mean));
        };
        const double midStd = regionStd(30, 30, 95, 95);
        const double blackStd = regionStd(w - 75, h - 75, w - 15, h - 15);
        const double whiteStd = regionStd(w / 2 - 12, h / 2 - 12, w / 2 + 12, h / 2 + 12);
        std::cout << "Grain stddev: midtone=" << midStd << ", pureBlack=" << blackStd << ", pureWhite=" << whiteStd << "\n";
        check(midStd > 0.01 && midStd > blackStd * 5.0 && midStd > whiteStd * 4.0,
              "Grain luminance envelope must peak in midtones and vanish in pure black/white");

        // Combined tile vs full consistency (diffusion + halation + grain)
        sony::ImageParameters comboP = baseP;
        comboP.maximumEdge = 480;
        comboP.film.diffusionType = sony::DiffusionType::BlackMist;
        comboP.film.diffusionStrength = 0.5;
        comboP.film.halationStrength = 0.5;
        comboP.film.grainAmount = 0.45;
        const auto comboFull = sony::renderPreview(jpgPath, idCube, comboP, cancel);
        const sony::ViewportCrop crop{0.25, 0.25, 0.75, 0.75, 480};
        const auto comboTile = sony::renderPreviewTile(jpgPath, idCube, comboP, crop, cancel);
        const int cx = comboTile.width / 2, cy = comboTile.height / 2;
        const size_t tOff = (static_cast<size_t>(cy) * comboTile.width + cx) * 4;
        const size_t fOff = (static_cast<size_t>(comboFull.height / 2) * comboFull.width + (comboFull.width / 2)) * 4;
        int tileCenterDiff = 0;
        for (int c = 0; c < 3; ++c) tileCenterDiff += std::abs(static_cast<int>(comboTile.rgba[tOff + c]) - static_cast<int>(comboFull.rgba[fOff + c]));
        check(tileCenterDiff < 24, "Detail tile diverged from full image with Stage D effects");

        // 7. Orientations 1/6/8 export & preview + cancellation + invalid input validation.
        const std::filesystem::path iccFromSource = std::filesystem::path(__FILE__).parent_path().parent_path() / "assets" / "srgb.icc";
        const std::vector<std::filesystem::path> iccCandidates{
            iccFromSource,
            "mobile_android/app/src/main/assets/srgb.icc",
            "../../mobile_android/app/src/main/assets/srgb.icc",
            "E:/song lutstudio/sony-lut-studio/mobile_android/app/src/main/assets/srgb.icc"
        };
        std::string icc;
        for (const auto& cand : iccCandidates) {
            if (std::filesystem::is_regular_file(cand)) {
                icc = cand.string();
                break;
            }
        }
        check(!icc.empty(), "Missing srgb.icc for Phase D export verification");
        for (int orient : {1, 6, 8}) {
            sony::ImageParameters op = comboP;
            op.orientation = orient;
            op.maximumEdge = 0;
            const auto outJpg = (dir / ("export_o" + std::to_string(orient) + ".jpg")).string();
            sony::renderFile(jpgPath, idCube, outJpg, icc, op, cancel);
            check(std::filesystem::is_regular_file(outJpg) && std::filesystem::file_size(outJpg) > 1000, "Exported JPEG missing");

            // Decode JPEG header to confirm exported orientation dimensions match orient=1/6/8.
            jpeg_decompress_struct dinfo{};
            jpeg_error_mgr derr{};
            dinfo.err = jpeg_std_error(&derr);
            jpeg_create_decompress(&dinfo);
            FILE* fp = fopen(outJpg.c_str(), "rb");
            check(fp != nullptr, "Failed to reopen exported JPEG");
            jpeg_stdio_src(&dinfo, fp);
            jpeg_read_header(&dinfo, TRUE);
            const int expectedW = (orient >= 5) ? h : w;
            const int expectedH = (orient >= 5) ? w : h;
            check(static_cast<int>(dinfo.image_width) == expectedW && static_cast<int>(dinfo.image_height) == expectedH,
                  "Exported JPEG dimensions mismatch orientation");
            jpeg_destroy_decompress(&dinfo);
            fclose(fp);
        }

        // Validation guards
        bool caughtBad = false;
        try {
            sony::FilmEffectsParameters bad;
            bad.diffusionStrength = std::numeric_limits<double>::quiet_NaN();
            sony::validateFilmEffects(bad);
        } catch (const std::invalid_argument&) {
            caughtBad = true;
        }
        check(caughtBad, "NaN diffusionStrength was not rejected");

        bool caughtCancel = false;
        try {
            std::atomic<bool> preCancelled{true};
            std::vector<float> dummy(64 * 64 * 3, 0.5f);
            sony::buildOpticalGlowField(dummy, 64, 64, bmQuarter.film, preCancelled);
        } catch (const std::runtime_error&) {
            caughtCancel = true;
        }
        check(caughtCancel, "Cancelled flag did not abort glow build");

        std::filesystem::remove_all(dir);
        std::cout << "Phase D film effects tests passed\n";
        return 0;
    } catch (const std::exception& e) {
        std::cerr << "PHASE_D_TEST_ERROR: " << e.what() << "\n";
        return 1;
    }
}
