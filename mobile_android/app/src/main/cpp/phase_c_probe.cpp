#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "image_pipeline.h"
#include "pipeline_cache.h"
#include <algorithm>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <vector>

int main(int argc, char** argv) {
    try {
        if (argc < 4) {
            std::cerr << "Usage: phase_c_probe <source> <lut> <icc> [out_dir]\n";
            return 2;
        }
        const std::string src = argv[1];
        const std::string lut = argv[2];
        const std::string icc = argv[3];
        const std::filesystem::path outDir = argc > 4 ? std::filesystem::path(argv[4]) : std::filesystem::current_path();
        std::filesystem::create_directories(outDir);

        sony::ImageParameters p;
        p.maximumEdge = 0; // Full-resolution export
        p.input = sony::Space::Slog3;
        p.output = sony::Space::Gamma24;
        p.version = sony::PipelineVersion::V2;
        p.strength = 0.9;
        p.ev = 0.25;
        p.temperature = 5800;
        p.tint = 6;
        p.highlightRolloff = 0.55;
        p.gamutCompression = 1.0;
        p.contrast = 1.15;
        p.saturation = 1.08;
        p.vibrance = 0.25;
        p.colorDensity = 0.20;
        p.hsl.skin.saturation = -0.15;
        p.hsl.sky.luminance = -0.20;
        p.jpegQuality = 95;

        // Check if JPEG -> force sRGB input
        {
            std::ifstream f(src, std::ios::binary);
            unsigned char magic[2]{0, 0};
            f.read(reinterpret_cast<char*>(magic), 2);
            if (magic[0] == 255 && magic[1] == 216) {
                p.input = sony::Space::Srgb;
                p.output = sony::Space::Srgb;
            }
        }

        std::atomic<bool> cancel{false};
        auto bench = [&](bool useBaked, const std::string& tag) {
            std::vector<double> ms;
            for (int r = 0; r < 3; ++r) {
                sony::clearPipelineCaches();
                p.enableBakedLut = useBaked;
                const auto dst = (outDir / ("bench_" + tag + "_" + std::to_string(r) + ".jpg")).string();
                const auto t0 = std::chrono::steady_clock::now();
                sony::renderFile(src, lut, dst, icc, p, cancel);
                const double elapsed = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
                ms.push_back(elapsed);
            }
            std::sort(ms.begin(), ms.end());
            return ms[1]; // Median
        };

        const double unbakedMs = bench(false, "exact");
        const double bakedMs = bench(true, "baked");
        std::cout << "{\n"
                  << "  \"source\": \"" << src << "\",\n"
                  << "  \"unbaked_median_ms\": " << unbakedMs << ",\n"
                  << "  \"baked_median_ms\": " << bakedMs << ",\n"
                  << "  \"speedup_x\": " << (bakedMs > 0 ? unbakedMs / bakedMs : 0.0) << "\n"
                  << "}\n";
        return 0;
    } catch (const std::exception& e) {
        std::cerr << "PROBE_ERROR: " << e.what() << "\n";
        return 1;
    }
}
