#pragma once
#include <array>
#include <cstddef>
#include <istream>
#include <optional>
#include <vector>
namespace sony {
using Pixel = std::array<double, 3>;
using Matrix3 = std::array<std::array<double, 3>, 3>;
enum class Space {
    Srgb = 0,
    Slog3 = 1,
    Gamma24 = 2,
    CanonLog2 = 3,
    CanonLog3 = 4,
    NLog = 5,
    FLog = 6,
    FLog2 = 7,
    VLog = 8,
    AppleLog = 9
};
enum class JpegColorProfile { Srgb, DisplayP3, AdobeRgb };
bool isValidInputSpace(Space space);
bool isLogSpace(Space space);
void convertJpegRgbToSrgb(unsigned char* rgb, size_t pixelCount, JpegColorProfile profile);
enum class PipelineVersion { V1 = 1, V2 = 2 };
struct HslBand {
    double hue = 0.0;        // -1..1 (+/- 25 deg in OKLCh)
    double saturation = 0.0; // -1..1
    double luminance = 0.0;  // -1..1
    bool isNeutral() const { return hue == 0.0 && saturation == 0.0 && luminance == 0.0; }
};
struct MemoryHsl {
    HslBand skin;
    HslBand sky;
    HslBand foliage;
    bool isNeutral() const { return skin.isNeutral() && sky.isNeutral() && foliage.isNeutral(); }
};
struct Cube {
    int size = 0;
    Pixel minimum{0,0,0}, maximum{1,1,1};
    std::vector<Pixel> table;
    static Cube read(std::istream& stream);
    Pixel apply(Pixel rgb) const;
};
inline constexpr Pixel d65White{0.9505, 1.0, 1.0890};
std::optional<Matrix3> invertMatrix(const Matrix3& m);
Pixel applyMatrix(const Matrix3& m, Pixel p);
Pixel whitePointForTemperature(double temperature, double tint = 0.0);
Pixel jpegReferenceWhite();
Matrix3 bradfordAdaptation(Pixel sourceWhite, Pixel destinationWhite);
// Creative adjustments in delivery sRGB, after LUT mixing. Neutral is bit-exact.
Pixel oklabToSrgbGamutSafe(double L, double a, double b);
Pixel adjustTone(Pixel rgb, double contrast, double saturation);
Pixel adjustTone(Pixel rgb, double contrast, double saturation, double vibrance, double colorDensity, PipelineVersion version);
Pixel encode(Pixel xyz, Space space);
Pixel decode(Pixel rgb, Space space);
Pixel xyzToLinearSrgb(Pixel xyz);
Pixel decodeSrgb8(unsigned char red, unsigned char green, unsigned char blue);
Pixel render(Pixel xyz, const Cube& cube, Space input, Space output, double strength, double ev);
// Stage B (v2) color algorithms: gamut compression, highlight rolloff, memory HSL, local highlights/shadows.
Pixel compressGamutLinear(Pixel xyz, Space workingSpace, double strength = 1.0);
Pixel applyHighlightRolloff(Pixel linearRgb, double strength);
Pixel renderV2(Pixel xyz, const Cube& cube, Space input, Space output, double strength, double ev, double gamutCompression, double highlightRolloff);
Pixel applyMemoryHsl(Pixel srgb, const MemoryHsl& hsl);
Pixel applyLocalHighlightsShadows(Pixel srgb, double baseLuma, double highlights, double shadows);
}
