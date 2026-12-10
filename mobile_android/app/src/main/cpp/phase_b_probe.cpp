#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "image_pipeline.h"
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

namespace {
const char* maskKindName(sony::MaskKind k) {
    switch (k) {
        case sony::MaskKind::AutoSky: return "AutoSky";
        case sony::MaskKind::AutoSubject: return "AutoSubject";
        case sony::MaskKind::AutoSkin: return "AutoSkin";
        case sony::MaskKind::AutoFoliage: return "AutoFoliage";
        case sony::MaskKind::AutoHighlights: return "AutoHighlights";
        case sony::MaskKind::AutoShadows: return "AutoShadows";
        case sony::MaskKind::LinearGradient: return "LinearGradient";
        case sony::MaskKind::RadialGradient: return "RadialGradient";
    }
    return "Unknown";
}
}  // namespace

int main(int argc, char** argv) {
    try {
        if (argc < 2) return 2;
        const std::string cmd = argv[1];
        std::atomic<bool> cancelled{false};
        if (cmd == "analyze") {
            if (argc < 4) return 2;
            const auto regions = sony::analyzePhotoScene(argv[2], std::stoi(argv[3]), cancelled);
            for (const auto& r : regions) {
                std::cout << static_cast<int>(r.kind) << " " << maskKindName(r.kind)
                          << " coverage=" << r.coverage << " confidence=" << r.confidence << "\n";
            }
            return 0;
        }
        if (cmd == "maskview") {
            // maskview <src> <lut> <dst_ppm> <maskKind> [feather]
            if (argc < 6) return 2;
            sony::ImageParameters p;
            p.maximumEdge = 800;
            p.version = sony::PipelineVersion::V2;
            sony::MaskLayer m;
            m.kind = static_cast<sony::MaskKind>(std::stoi(argv[5]));
            m.enabled = true;
            m.feather = argc > 6 ? std::stod(argv[6]) : 0.35;
            p.masks.push_back(m);
            p.overlayMaskIndex = 0;
            const auto preview = sony::renderPreview(argv[2], argv[3], p, cancelled);
            std::ofstream out(argv[4], std::ios::binary);
            out << "P6\n" << preview.width << " " << preview.height << "\n255\n";
            for (size_t i = 0; i < preview.rgba.size(); i += 4) {
                out.write(reinterpret_cast<const char*>(preview.rgba.data() + i), 3);
            }
            std::cout << "OK\n";
            return 0;
        }
        if (cmd == "render") {
            // render <src> <lut> <dst_jpg> <icc> <maxEdge> <inSpace> <outSpace> <version> <ev> <contrast> <sat> <vib> <dens> <rolloff> <gamut> <hi> <sh> <skinSat> <skyLum> [maskSpec...]
            if (argc < 20) return 2;
            sony::ImageParameters p;
            p.maximumEdge = std::stoi(argv[6]);
            p.input = static_cast<sony::Space>(std::stoi(argv[7]));
            p.output = static_cast<sony::Space>(std::stoi(argv[8]));
            p.version = static_cast<sony::PipelineVersion>(std::stoi(argv[9]));
            p.ev = std::stod(argv[10]);
            p.contrast = std::stod(argv[11]);
            p.saturation = std::stod(argv[12]);
            p.vibrance = std::stod(argv[13]);
            p.colorDensity = std::stod(argv[14]);
            p.highlightRolloff = std::stod(argv[15]);
            p.gamutCompression = std::stod(argv[16]);
            p.highlights = std::stod(argv[17]);
            p.shadows = std::stod(argv[18]);
            p.hsl.skin.saturation = std::stod(argv[19]);
            if (argc > 20) p.hsl.sky.luminance = std::stod(argv[20]);
            for (int i = 21; i < argc; ++i) {
                // kind,ev,contrast,sat,hi,sh,temp,tint,inv
                std::stringstream ss(argv[i]);
                std::string tok;
                std::vector<double> vals;
                while (std::getline(ss, tok, ',')) vals.push_back(std::stod(tok));
                if (vals.size() >= 8) {
                    sony::MaskLayer m;
                    m.kind = static_cast<sony::MaskKind>(static_cast<int>(vals[0]));
                    m.enabled = true;
                    m.exposure = vals[1];
                    m.contrast = vals[2];
                    m.saturation = vals[3];
                    m.highlights = vals[4];
                    m.shadows = vals[5];
                    m.temperature = vals[6];
                    m.tint = vals[7];
                    m.inverted = vals.size() > 8 ? (vals[8] > 0.5) : false;
                    p.masks.push_back(m);
                }
            }
            sony::renderFile(argv[2], argv[3], argv[4], argv[5], p, cancelled);
            std::cout << "OK\n";
            return 0;
        }
        return 2;
    } catch (const std::exception& e) {
        std::cerr << e.what() << "\n";
        return 1;
    }
}
