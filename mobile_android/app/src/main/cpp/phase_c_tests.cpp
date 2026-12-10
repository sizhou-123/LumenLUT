#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "baked_lut.h"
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

float halfToFloat(uint16_t h) {
    const uint32_t sign = (h & 0x8000u) << 16;
    const uint32_t exp = (h >> 10) & 0x1fu;
    const uint32_t mant = h & 0x03ffu;
    uint32_t fBits = 0;
    if (exp == 0) {
        if (mant == 0) fBits = sign;
        else {
            int e = -14;
            uint32_t m = mant;
            while ((m & 0x0400u) == 0) {
                m <<= 1;
                --e;
            }
            m &= 0x03ffu;
            fBits = sign | (static_cast<uint32_t>(e + 127) << 23) | (m << 13);
        }
    } else if (exp == 31) {
        fBits = sign | 0x7f800000u | (mant << 13);
    } else {
        fBits = sign | ((exp + 112) << 23) | (mant << 13);
    }
    float f = 0.0f;
    std::memcpy(&f, &fBits, sizeof(f));
    return f;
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

void compareImages(const sony::PreviewPixels& a, const sony::PreviewPixels& b, double maxMeanErr, int maxAllow99, const char* label) {
    check(a.width == b.width && a.height == b.height, "Dimensions mismatch");
    const size_t px = static_cast<size_t>(a.width) * a.height;
    double sumErr = 0.0;
    size_t over1 = 0;
    int maxDiff = 0;
    for (size_t i = 0; i < px * 4; i += 4) {
        for (int c = 0; c < 3; ++c) {
            const int d = std::abs(static_cast<int>(a.rgba[i + c]) - static_cast<int>(b.rgba[i + c]));
            sumErr += d;
            if (d > maxDiff) maxDiff = d;
            if (d > maxAllow99) ++over1;
        }
    }
    const double meanErr = sumErr / static_cast<double>(px * 3);
    const double overFrac = static_cast<double>(over1) / static_cast<double>(px * 3);
    std::cout << label << ": meanDiff=" << meanErr << "/255, maxDiff=" << maxDiff << ", over" << maxAllow99 << "=" << (overFrac * 100.0) << "%\n";
    check(meanErr <= maxMeanErr, "Mean error exceeded threshold for baked LUT");
    check(overFrac <= 0.015, "99% quantile error exceeded threshold for baked LUT");
}
}  // namespace

int main() {
    try {
    // 1. floatToHalf accuracy & clamping checks.
    check(halfToFloat(sony::floatToHalf(0.0f)) == 0.0f, "floatToHalf(0) failed");
    check(std::abs(halfToFloat(sony::floatToHalf(1.0f)) - 1.0f) < 1e-6f, "floatToHalf(1) failed");
    check(std::abs(halfToFloat(sony::floatToHalf(2.5f)) - 2.5f) < 1e-3f, "floatToHalf(2.5) failed");
    check(std::abs(halfToFloat(sony::floatToHalf(0.0005f)) - 0.0005f) < 1e-5f, "floatToHalf(0.0005) failed");
    check(halfToFloat(sony::floatToHalf(1e9f)) == 65504.0f, "floatToHalf(+inf clamp) failed");
    check(halfToFloat(sony::floatToHalf(-1e9f)) == -65504.0f, "floatToHalf(-inf clamp) failed");
    check(halfToFloat(sony::floatToHalf(std::numeric_limits<float>::quiet_NaN())) == 0.0f, "floatToHalf(NaN) failed");

    // 2. Baked LUT vs exact per-pixel CPU reference on JPEG (900x600 -> 49^3 baked LUT).
    const auto dir = std::filesystem::current_path() / "sony_phase_c_test";
    std::filesystem::create_directories(dir);
    const auto jpgPath = (dir / "scene.jpg").string();
    const auto nonlinCube = "E:/song lutstudio/sony-lut-studio/shared/test_vectors/nonlinear_m1.cube";
    const auto idCube = (dir / "id.cube").string();
    std::ofstream(idCube) << "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
    const std::string& lutToUse = std::filesystem::is_regular_file(nonlinCube) ? std::string(nonlinCube) : idCube;

    const int w = 900, h = 600;
    std::vector<unsigned char> img(static_cast<size_t>(w) * h * 3);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const double u = static_cast<double>(x) / (w - 1);
            const double v = static_cast<double>(y) / (h - 1);
            unsigned char r = static_cast<unsigned char>(std::clamp(255.0 * u, 0.0, 255.0));
            unsigned char g = static_cast<unsigned char>(std::clamp(255.0 * v, 0.0, 255.0));
            unsigned char b = static_cast<unsigned char>(std::clamp(255.0 * (0.2 + 0.7 * (1.0 - u) * v), 0.0, 255.0));
            if (std::hypot((u - 0.5) / 0.14, (v - 0.48) / 0.22) <= 1.0) {
                r = 222; g = 168; b = 138; // Skin patch
            } else if (v < 0.35) {
                r = static_cast<unsigned char>(95 + 30 * u);
                g = static_cast<unsigned char>(155 + 25 * v);
                b = 232; // Sky band
            }
            const size_t off = (static_cast<size_t>(y) * w + x) * 3;
            img[off] = r; img[off + 1] = g; img[off + 2] = b;
        }
    }
    writeRgbJpeg(jpgPath, img, w, h);

    sony::clearPipelineCaches();
    std::atomic<bool> cancel{false};

    sony::ImageParameters p;
    p.maximumEdge = 900;
    p.version = sony::PipelineVersion::V2;
    p.temperature = 6100;
    p.tint = 8;
    p.ev = 0.35;
    p.strength = 0.85;
    p.highlightRolloff = 0.55;
    p.gamutCompression = 1.0;
    p.contrast = 1.15;
    p.saturation = 1.12;
    p.vibrance = 0.30;
    p.colorDensity = 0.25;
    p.hsl.skin.saturation = -0.2;
    p.hsl.sky.luminance = -0.25;

    p.enableBakedLut = false;
    const auto exactJpg = sony::renderPreview(jpgPath, lutToUse, p, cancel);
    p.enableBakedLut = true;
    const auto bakedJpg = sony::renderPreview(jpgPath, lutToUse, p, cancel);
    compareImages(exactJpg, bakedJpg, 0.5, 2, "JPEG baked global (49^3)");

    // Also test guided + strong contrast + mask highlights with baked LUT.
    p.contrast = 1.38;
    p.highlights = -0.6;
    p.shadows = 0.7;
    sony::MaskLayer skyM;
    skyM.kind = sony::MaskKind::AutoSky;
    skyM.exposure = -0.8;
    skyM.highlights = -0.6;
    skyM.temperature = -25.0;
    skyM.feather = 0.75;
    p.masks.push_back(skyM);
    p.enableBakedLut = false;
    const auto exactGuided = sony::renderPreview(jpgPath, lutToUse, p, cancel);
    p.enableBakedLut = true;
    const auto bakedGuided = sony::renderPreview(jpgPath, lutToUse, p, cancel);
    compareImages(exactGuided, bakedGuided, 0.6, 2, "JPEG baked guided+masks (49^3)");

    // 3. ROI Detail Tile consistency across orientations 1, 6, 8.
    for (int orient : {1, 6, 8}) {
        sony::ImageParameters fullP = p;
        fullP.orientation = orient;
        fullP.maximumEdge = 900;
        fullP.enableBakedLut = false;
        const auto fullImg = sony::renderPreview(jpgPath, lutToUse, fullP, cancel);

        sony::ViewportCrop crop{0.22, 0.25, 0.74, 0.78, 900};
        const auto tileImg = sony::renderPreviewTile(jpgPath, lutToUse, fullP, crop, cancel);
        const auto tileGpu = sony::extractGpuDetailTile(jpgPath, orient, true, crop, cancel);
        check(tileGpu.width == tileImg.width && tileGpu.height == tileImg.height, "GPU tile dims must match CPU tile");
        check(!tileGpu.isRaw && tileGpu.bytes.size() == static_cast<size_t>(tileGpu.width) * tileGpu.height * 4, "GPU JPEG tile bytes mismatch");

        const double uSpan = tileGpu.actualU1 - tileGpu.actualU0;
        const double vSpan = tileGpu.actualV1 - tileGpu.actualV0;
        double sumErr = 0.0;
        size_t count = 0;
        for (int ty = 4; ty < tileImg.height - 4; ty += 3) {
            const double v = tileGpu.actualV0 + ((ty + 0.5) / tileImg.height) * vSpan;
            const int fy = std::clamp(static_cast<int>(std::lround(v * fullImg.height - 0.5)), 0, fullImg.height - 1);
            for (int tx = 4; tx < tileImg.width - 4; tx += 3) {
                const double u = tileGpu.actualU0 + ((tx + 0.5) / tileImg.width) * uSpan;
                const int fx = std::clamp(static_cast<int>(std::lround(u * fullImg.width - 0.5)), 0, fullImg.width - 1);
                const size_t tOff = (static_cast<size_t>(ty) * tileImg.width + tx) * 4;
                const size_t fOff = (static_cast<size_t>(fy) * fullImg.width + fx) * 4;
                for (int c = 0; c < 3; ++c) {
                    sumErr += std::abs(static_cast<int>(tileImg.rgba[tOff + c]) - static_cast<int>(fullImg.rgba[fOff + c]));
                }
                count += 3;
            }
        }
        const double tileMeanDiff = sumErr / static_cast<double>(count);
        std::cout << "Tile orient=" << orient << " (" << tileImg.width << "x" << tileImg.height << "): meanDiff=" << tileMeanDiff << "/255\n";
        check(tileMeanDiff < 2.0, "Detail tile pixels diverged from full image");
    }

    // 4. GPU extractors verification (base frame, LUT, guided field, scene masks).
    {
        const auto gpuFrame = sony::extractGpuPreviewFrame(jpgPath, 800, 1, true, false, cancel);
        check(gpuFrame.width == 800 && gpuFrame.fullWidth == 900 && gpuFrame.fullHeight == 600, "GPU base frame dims wrong");
        check(!gpuFrame.isRaw && gpuFrame.bytes.size() == static_cast<size_t>(gpuFrame.width) * gpuFrame.height * 4, "GPU base frame bytes wrong");

        const auto gpuLut = sony::extractGpuLut(lutToUse);
        check(gpuLut.size >= 2 && gpuLut.rgba.size() == static_cast<size_t>(gpuLut.size) * gpuLut.size * gpuLut.size * 4, "GPU LUT data wrong");

        const auto gpuGui = sony::extractGpuGuidedField(jpgPath, lutToUse, p, cancel);
        check(gpuGui.width > 0 && gpuGui.height > 0 && gpuGui.rgba16f.size() == static_cast<size_t>(gpuGui.width) * gpuGui.height * 4, "GPU guided field wrong");

        const auto gpuMasks = sony::extractGpuSceneMasks(jpgPath, 1, cancel);
        check(gpuMasks.width > 0 && gpuMasks.height > 0 && gpuMasks.layersRgba16f.size() == static_cast<size_t>(12) * gpuMasks.width * gpuMasks.height * 4, "GPU scene masks wrong");
        const size_t coarseOff = static_cast<size_t>(6) * gpuMasks.width * gpuMasks.height * 4;
        bool hasNonZeroCoarse = false;
        for (size_t i = 0; i < static_cast<size_t>(gpuMasks.width) * gpuMasks.height; ++i) {
            if (halfToFloat(gpuMasks.layersRgba16f[coarseOff + i * 4]) > 0.2f) {
                hasNonZeroCoarse = true;
                break;
            }
        }
        check(hasNonZeroCoarse, "GPU scene coarse sky layer 6 missing");
    }

    // 5. Real Sony ARW Baked LUT + GPU extractor test (if local DSC01921.ARW exists).
    const std::filesystem::path arwCandidate = "E:/song lutstudio/sony-lut-studio/.work/usb-frame-20261125T145604761565Z/DSC01921.ARW";
    if (std::filesystem::is_regular_file(arwCandidate)) {
        sony::clearPipelineCaches();
        sony::ImageParameters rp;
        rp.maximumEdge = 1000;
        rp.input = sony::Space::Slog3;
        rp.output = sony::Space::Gamma24;
        rp.version = sony::PipelineVersion::V2;
        rp.strength = 0.9;
        rp.ev = 0.4;
        rp.temperature = 5800;
        rp.tint = -5;
        rp.highlightRolloff = 0.6;
        rp.gamutCompression = 1.0;
        rp.contrast = 1.12;
        rp.vibrance = 0.25;
        rp.colorDensity = 0.2;
        rp.hsl.skin.saturation = -0.15;

        rp.enableBakedLut = false;
        const auto exactArw = sony::renderPreview(arwCandidate.string(), lutToUse, rp, cancel);
        rp.enableBakedLut = true;
        const auto bakedArw = sony::renderPreview(arwCandidate.string(), lutToUse, rp, cancel);
        compareImages(exactArw, bakedArw, 0.7, 3, "ARW S-Log3->Rec709 baked (49^3)");

        const auto gpuArw = sony::extractGpuPreviewFrame(arwCandidate.string(), 800, 1, true, true, cancel);
        check(gpuArw.isRaw && gpuArw.linearScale >= 2.0 && gpuArw.bytes.size() == static_cast<size_t>(gpuArw.width) * gpuArw.height * 8, "GPU ARW RGBA16F frame invalid");

        // Verify v1 + RAW + manual WB tile matches v1 + RAW + manual WB full preview.
        sony::ImageParameters v1Wb;
        v1Wb.maximumEdge = 1000;
        v1Wb.input = sony::Space::Slog3;
        v1Wb.output = sony::Space::Gamma24;
        v1Wb.version = sony::PipelineVersion::V1;
        v1Wb.temperature = 3200.0;
        v1Wb.tint = 15.0;
        const auto v1Full = sony::renderPreview(arwCandidate.string(), lutToUse, v1Wb, cancel);
        const sony::ViewportCrop arwCrop{0.25, 0.25, 0.75, 0.75, 800};
        const auto v1Tile = sony::renderPreviewTile(arwCandidate.string(), lutToUse, v1Wb, arwCrop, cancel);
        const int fx = v1Full.width / 2;
        const int fy = v1Full.height / 2;
        const int tx = v1Tile.width / 2;
        const int ty = v1Tile.height / 2;
        const size_t fOff = (static_cast<size_t>(fy) * v1Full.width + fx) * 4;
        const size_t tOff = (static_cast<size_t>(ty) * v1Tile.width + tx) * 4;
        int wbDiff = 0;
        for (int c = 0; c < 3; ++c) wbDiff += std::abs(static_cast<int>(v1Full.rgba[fOff + c]) - static_cast<int>(v1Tile.rgba[tOff + c]));
        std::cout << "v1 RAW manual WB tile center diff sum = " << wbDiff << "/765\n";
        check(wbDiff < 18, "v1 RAW manual WB tile ignored temperature/tint");
    }

    std::filesystem::remove_all(dir);
    std::cout << "Phase C engine tests passed\n";
    return 0;
    } catch (const std::exception& e) {
        std::cerr << "PHASE_C_TEST_ERROR: " << e.what() << "\n";
        return 1;
    }
}
