#pragma once
#include "color_core.h"
#include "film_effects.h"
#include "scene_masks.h"
#include <atomic>
#include <cstdint>
#include <string>
#include <vector>
namespace sony {
struct ImageParameters {
    Space input=Space::Srgb, output=Space::Srgb;
    double strength=1, ev=0;
    double contrast=1, saturation=1;
    double vibrance=0, colorDensity=0;
    PipelineVersion version=PipelineVersion::V1;
    double highlightRolloff=0.35;
    double gamutCompression=1.0;
    double highlights=0.0, shadows=0.0;
    MemoryHsl hsl;
    std::vector<MaskLayer> masks;
    int overlayMaskIndex=-1;
    int maximumEdge=0;
    bool draft=false;
    int workers=4; // Bounded color workers; 1 also supports reference verification.
    int orientation=1;
    int jpegQuality=95;
    double temperature=0, tint=0;
    bool enableBakedLut=true;
    FilmEffectsParameters film;
};
struct ViewportCrop {
    double u0=0.0, v0=0.0, u1=1.0, v1=1.0;
    int maxTileEdge=1200;
};
struct PreviewPixels { int width=0,height=0; std::vector<unsigned char> rgba; };
struct GpuFrameData {
    int width=0, height=0;
    int fullWidth=0, fullHeight=0;
    bool isRaw=false;
    double actualU0=0.0, actualV0=0.0, actualU1=1.0, actualV1=1.0;
    Pixel asShotWhite=d65White;
    double linearScale=1.0;
    std::vector<unsigned char> bytes;
};
struct GpuLutData {
    int size=0;
    std::array<float, 3> minimum{0.0f, 0.0f, 0.0f};
    std::array<float, 3> maximum{1.0f, 1.0f, 1.0f};
    std::vector<float> rgba;
};
struct GpuGuidedData {
    int width=0, height=0;
    std::vector<uint16_t> rgba16f;
};
struct GpuMaskGuideData {
    int width=0, height=0;
    std::array<float, 6> lowCut{};
    std::array<float, 6> highCut{};
    std::vector<uint16_t> layersRgba16f;
};
uint16_t floatToHalf(float value);
PreviewPixels renderPreview(const std::string& source,const std::string& lut,const ImageParameters& parameters,const std::atomic<bool>& cancelled);
PreviewPixels renderPreviewTile(const std::string& source,const std::string& lut,const ImageParameters& parameters,const ViewportCrop& crop,const std::atomic<bool>& cancelled);
void renderFile(const std::string& source,const std::string& lut,const std::string& destination,const std::string& profile,const ImageParameters& parameters,const std::atomic<bool>& cancelled);
std::vector<DetectedRegion> analyzePhotoScene(const std::string& source,int orientation,const std::atomic<bool>& cancelled);
GpuFrameData extractGpuPreviewFrame(const std::string& source,int edge,int orientation,bool v2,bool draft,const std::atomic<bool>& cancelled);
GpuFrameData extractGpuDetailTile(const std::string& source,int orientation,bool v2,const ViewportCrop& crop,const std::atomic<bool>& cancelled);
GpuLutData extractGpuLut(const std::string& lut);
GpuGuidedData extractGpuGuidedField(const std::string& source,const std::string& lut,const ImageParameters& parameters,const std::atomic<bool>& cancelled);
GpuMaskGuideData extractGpuSceneMasks(const std::string& source,int orientation,const std::atomic<bool>& cancelled);
}
