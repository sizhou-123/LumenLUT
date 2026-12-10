#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "image_pipeline.h"
#include "pipeline_cache.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <jpeglib.h>
#include <vector>

namespace {
void writeRgbJpeg(const std::string& path, const std::vector<unsigned char>& rgb, int w, int h, int quality = 96) {
    jpeg_compress_struct cinfo{};
    jpeg_error_mgr jerr{};
    cinfo.err = jpeg_std_error(&jerr);
    jpeg_create_compress(&cinfo);
    FILE* fp = fopen(path.c_str(), "wb");
    if (!fp) throw std::runtime_error("Cannot open output JPEG: " + path);
    jpeg_stdio_dest(&cinfo, fp);
    cinfo.image_width = w;
    cinfo.image_height = h;
    cinfo.input_components = 3;
    cinfo.in_color_space = JCS_RGB;
    jpeg_set_defaults(&cinfo);
    jpeg_set_quality(&cinfo, quality, TRUE);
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

std::vector<unsigned char> rgbaToRgb(const sony::PreviewPixels& p) {
    std::vector<unsigned char> out(static_cast<size_t>(p.width) * p.height * 3);
    for (size_t i = 0; i < static_cast<size_t>(p.width) * p.height; ++i) {
        out[i * 3 + 0] = p.rgba[i * 4 + 0];
        out[i * 3 + 1] = p.rgba[i * 4 + 1];
        out[i * 3 + 2] = p.rgba[i * 4 + 2];
    }
    return out;
}

void buildSyntheticNightScene(const std::string& path, int w, int h) {
    std::vector<unsigned char> rgb(static_cast<size_t>(w) * h * 3);
    for (int y = 0; y < h; ++y) {
        const double v = static_cast<double>(y) / (h - 1);
        for (int x = 0; x < w; ++x) {
            const double u = static_cast<double>(x) / (w - 1);
            // Deep twilight sky gradient -> dark street
            double r = v < 0.62 ? (12.0 + 18.0 * std::pow(v / 0.62, 1.5)) : 10.0;
            double g = v < 0.62 ? (16.0 + 20.0 * std::pow(v / 0.62, 1.5)) : 12.0;
            double b = v < 0.62 ? (28.0 + 34.0 * std::pow(v / 0.62, 1.5)) : 16.0;

            // Dark building silhouettes with lit windows
            if (v > 0.25 && v < 0.62 && ((x / 90) % 2 == 0)) {
                r = 8.0; g = 9.0; b = 12.0;
                if ((x % 30) >= 8 && (x % 30) <= 18 && (y % 28) >= 7 && (y % 28) <= 17 && ((x * 7 + y * 13) % 5 == 0)) {
                    r = 250.0; g = 215.0; b = 140.0;
                }
            }
            // Portrait-like skin/gray card test patch in foreground
            if (u >= 0.10 && u <= 0.32 && v >= 0.48 && v <= 0.85) {
                r = 165.0 + 35.0 * (1.0 - v);
                g = 122.0 + 25.0 * (1.0 - v);
                b = 104.0 + 20.0 * (1.0 - v);
            }
            // Neon cyan sign + warm tungsten streetlamp
            const double dLamp1 = std::hypot((u - 0.56) * w, (v - 0.36) * h);
            if (dLamp1 < 18.0) {
                r = 255.0; g = 250.0; b = 235.0;
            }
            const double dLamp2 = std::hypot((u - 0.78) * w, (v - 0.45) * h);
            if (dLamp2 < 14.0) {
                r = 235.0; g = 255.0; b = 255.0;
            }
            // Neutral black strip at bottom right
            if (u > 0.72 && v > 0.78) {
                r = 4.0; g = 4.0; b = 5.0;
            }
            const size_t off = (static_cast<size_t>(y) * w + x) * 3;
            rgb[off + 0] = static_cast<unsigned char>(std::clamp(std::lround(r), 0L, 255L));
            rgb[off + 1] = static_cast<unsigned char>(std::clamp(std::lround(g), 0L, 255L));
            rgb[off + 2] = static_cast<unsigned char>(std::clamp(std::lround(b), 0L, 255L));
        }
    }
    writeRgbJpeg(path, rgb, w, h, 99);
}

void writeGrid2x3(
    const std::string& outPath,
    const std::vector<sony::PreviewPixels>& tiles,
    bool centerZoomCrop
) {
    if (tiles.size() != 6) return;
    const int tw = tiles[0].width;
    const int th = tiles[0].height;
    const int gap = 8;
    const int outW = tw * 3 + gap * 2;
    const int outH = th * 2 + gap;
    std::vector<unsigned char> canvas(static_cast<size_t>(outW) * outH * 3, 24);
    for (int idx = 0; idx < 6; ++idx) {
        const int gx = idx % 3;
        const int gy = idx / 3;
        const int ox = gx * (tw + gap);
        const int oy = gy * (th + gap);
        const auto& src = tiles[idx];
        for (int y = 0; y < th; ++y) {
            const int sy = centerZoomCrop ? std::clamp(src.height / 4 + y / 2, 0, src.height - 1) : y;
            for (int x = 0; x < tw; ++x) {
                const int sx = centerZoomCrop ? std::clamp(src.width / 4 + x / 2, 0, src.width - 1) : x;
                const size_t sOff = (static_cast<size_t>(sy) * src.width + sx) * 4;
                const size_t dOff = (static_cast<size_t>(oy + y) * outW + (ox + x)) * 3;
                canvas[dOff + 0] = src.rgba[sOff + 0];
                canvas[dOff + 1] = src.rgba[sOff + 1];
                canvas[dOff + 2] = src.rgba[sOff + 2];
            }
        }
    }
    writeRgbJpeg(outPath, canvas, outW, outH, 95);
}
} // namespace

int main(int argc, char** argv) {
    try {
        if (argc < 4) {
            std::cerr << "Usage: phase_d_probe <arw_or_jpg> <lut> <icc> <out_dir>\n";
            return 2;
        }
        const std::string src = argv[1];
        const std::string lut = argv[2];
        const std::string icc = argv[3];
        const std::filesystem::path outDir = argc > 4 ? std::filesystem::path(argv[4]) : std::filesystem::current_path();
        std::filesystem::create_directories(outDir);

        std::atomic<bool> cancel{false};

        // 1. Night street synthetic comparison grid (6 variants)
        const auto nightSrc = (outDir / "night_source.jpg").string();
        buildSyntheticNightScene(nightSrc, 960, 640);
        const auto idCube = (outDir / "identity.cube").string();
        std::ofstream(idCube) << "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";

        auto makeNightParams = []() {
            sony::ImageParameters p;
            p.maximumEdge = 960;
            p.version = sony::PipelineVersion::V2;
            p.input = sony::Space::Srgb;
            p.output = sony::Space::Srgb;
            return p;
        };

        std::vector<sony::PreviewPixels> nightGrid;
        // [0] Original
        nightGrid.push_back(sony::renderPreview(nightSrc, idCube, makeNightParams(), cancel));
        // [1] Black Mist 1/4
        {
            auto p = makeNightParams();
            p.film.diffusionType = sony::DiffusionType::BlackMist;
            p.film.diffusionStrength = 0.42;
            p.film.diffusionThreshold = 0.55;
            nightGrid.push_back(sony::renderPreview(nightSrc, idCube, p, cancel));
        }
        // [2] Black Mist 1/2
        {
            auto p = makeNightParams();
            p.film.diffusionType = sony::DiffusionType::BlackMist;
            p.film.diffusionStrength = 0.68;
            p.film.diffusionThreshold = 0.55;
            nightGrid.push_back(sony::renderPreview(nightSrc, idCube, p, cancel));
        }
        // [3] White Mist 1/4
        {
            auto p = makeNightParams();
            p.film.diffusionType = sony::DiffusionType::WhiteMist;
            p.film.diffusionStrength = 0.42;
            p.film.diffusionThreshold = 0.22;
            nightGrid.push_back(sony::renderPreview(nightSrc, idCube, p, cancel));
        }
        // [4] Warm Black Mist 1/2 + Halation + Grain
        {
            auto p = makeNightParams();
            p.film.diffusionType = sony::DiffusionType::WarmBlackMist;
            p.film.diffusionStrength = 0.68;
            p.film.diffusionThreshold = 0.50;
            p.film.diffusionWarmth = 0.65;
            p.film.halationStrength = 0.55;
            p.film.grainAmount = 0.35;
            nightGrid.push_back(sony::renderPreview(nightSrc, idCube, p, cancel));
        }
        // [5] Pure Halation + Grain
        {
            auto p = makeNightParams();
            p.film.halationStrength = 0.75;
            p.film.grainAmount = 0.50;
            nightGrid.push_back(sony::renderPreview(nightSrc, idCube, p, cancel));
        }
        writeGrid2x3((outDir / "night_comparison_grid.jpg").string(), nightGrid, false);
        writeGrid2x3((outDir / "night_zoom_grid.jpg").string(), nightGrid, true);

        // 2. Real Sony ARW comparisons + full-res timing
        sony::ImageParameters arwBase;
        arwBase.maximumEdge = 1200;
        arwBase.input = sony::Space::Slog3;
        arwBase.output = sony::Space::Gamma24;
        arwBase.version = sony::PipelineVersion::V2;
        arwBase.strength = 0.9;
        arwBase.highlightRolloff = 0.45;
        arwBase.gamutCompression = 1.0;

        {
            std::ifstream f(src, std::ios::binary);
            unsigned char magic[2]{0, 0};
            f.read(reinterpret_cast<char*>(magic), 2);
            if (magic[0] == 255 && magic[1] == 216) {
                arwBase.input = sony::Space::Srgb;
                arwBase.output = sony::Space::Srgb;
            }
        }

        std::vector<sony::PreviewPixels> arwGrid;
        arwGrid.push_back(sony::renderPreview(src, lut, arwBase, cancel));
        auto arwBm14 = arwBase; arwBm14.film.diffusionType = sony::DiffusionType::BlackMist; arwBm14.film.diffusionStrength = 0.42; arwBm14.film.diffusionThreshold = 0.55;
        arwGrid.push_back(sony::renderPreview(src, lut, arwBm14, cancel));
        auto arwBm12 = arwBase; arwBm12.film.diffusionType = sony::DiffusionType::BlackMist; arwBm12.film.diffusionStrength = 0.68; arwBm12.film.diffusionThreshold = 0.55;
        arwGrid.push_back(sony::renderPreview(src, lut, arwBm12, cancel));
        auto arwWm14 = arwBase; arwWm14.film.diffusionType = sony::DiffusionType::WhiteMist; arwWm14.film.diffusionStrength = 0.42; arwWm14.film.diffusionThreshold = 0.22;
        arwGrid.push_back(sony::renderPreview(src, lut, arwWm14, cancel));
        auto arwWarm = arwBase; arwWarm.film.diffusionType = sony::DiffusionType::WarmBlackMist; arwWarm.film.diffusionStrength = 0.68; arwWarm.film.diffusionThreshold = 0.50; arwWarm.film.diffusionWarmth = 0.65; arwWarm.film.halationStrength = 0.45; arwWarm.film.grainAmount = 0.35;
        arwGrid.push_back(sony::renderPreview(src, lut, arwWarm, cancel));
        auto arwGrain = arwBase; arwGrain.film.grainAmount = 0.55; arwGrain.film.grainSize = 1.1; arwGrain.film.grainRoughness = 0.4;
        arwGrid.push_back(sony::renderPreview(src, lut, arwGrain, cancel));
        writeGrid2x3((outDir / "arw_comparison_grid.jpg").string(), arwGrid, false);
        writeGrid2x3((outDir / "arw_zoom_grid.jpg").string(), arwGrid, true);

        // Full-res export benchmark (desktop host CPU only, NOT phone measurement)
        sony::clearPipelineCaches();
        auto fullBase = arwBase;
        fullBase.maximumEdge = 0;
        const auto t0 = std::chrono::steady_clock::now();
        sony::renderFile(src, lut, (outDir / "arw_full_base.jpg").string(), icc, fullBase, cancel);
        const double baseMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();

        sony::clearPipelineCaches();
        auto fullPhaseD = arwWarm;
        fullPhaseD.maximumEdge = 0;
        const auto t1 = std::chrono::steady_clock::now();
        sony::renderFile(src, lut, (outDir / "arw_full_phase_d.jpg").string(), icc, fullPhaseD, cancel);
        const double phaseDMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t1).count();

        std::ofstream jsonOut(outDir / "phase_d_benchmark.json");
        jsonOut << "{\n"
                << "  \"note\": \"Desktop Windows x64 host benchmark ONLY; UNVERIFIED_ON_HARDWARE for mobile\",\n"
                << "  \"source\": \"" << src << "\",\n"
                << "  \"full_base_ms\": " << baseMs << ",\n"
                << "  \"full_phase_d_warm_bm_halation_grain_ms\": " << phaseDMs << ",\n"
                << "  \"overhead_ratio\": " << (baseMs > 0 ? phaseDMs / baseMs : 0.0) << "\n"
                << "}\n";
        std::cout << "PROBE_OK: base_ms=" << baseMs << " phase_d_ms=" << phaseDMs << "\n";
        return 0;
    } catch (const std::exception& e) {
        std::cerr << "PHASE_D_PROBE_ERROR: " << e.what() << "\n";
        return 1;
    }
}
