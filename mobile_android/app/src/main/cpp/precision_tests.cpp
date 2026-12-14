#include "baked_lut.h"
#include "color_core.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <fstream>
#include <iostream>
#include <sstream>
#include <stdexcept>
#include <vector>

using namespace sony;
namespace {
void require(bool passed, const char* what) {
    if (!passed) throw std::runtime_error(what);
}

// Measure the final encoded result, independently of the gamut mapper.
Pixel lab(Pixel x) {
    for (double& v : x) {
        require(v >= 0 && v <= 1, "non-finite or out of gamut");
        v = v <= 0.04045 ? v / 12.92 : std::pow((v + 0.055) / 1.055, 2.4);
    }
    const double l = std::cbrt(.4122214708*x[0]+.5363325363*x[1]+.0514459929*x[2]);
    const double m = std::cbrt(.2119034982*x[0]+.6806995451*x[1]+.1073969566*x[2]);
    const double s = std::cbrt(.0883024619*x[0]+.2817188376*x[1]+.6299787005*x[2]);
    return {.2104542553*l+.793617785*m-.0040720468*s,
            1.9779984951*l-2.428592205*m+.4505937099*s,
            .0259040371*l+.7827717662*m-.8086757660*s};
}

struct Stats {
    std::vector<double> values;
    double sum = 0;
    void add(double v) { values.push_back(v); sum += v; }
    double mean() const { return sum / values.size(); }
    double percentile(double fraction) const {
        auto copy = values;
        const auto it = copy.begin() + static_cast<size_t>(fraction * (copy.size() - 1));
        std::nth_element(copy.begin(), it, copy.end());
        return *it;
    }
    void report(const char* name) const {
        std::cout << name << " n=" << values.size() << " mean=" << mean()
                  << " p99=" << percentile(.99) << " max=" << percentile(1) << '\n';
    }
};

void saturationTest(const char* rgbaReference) {
    std::ifstream shader;
    if (rgbaReference) shader.open(rgbaReference, std::ios::binary);
    Stats gpu;
    Stats hue, lightness, chromaLoss;
    for (int r=0; r<=16; ++r) for (int g=0; g<=16; ++g) for (int b=0; b<=16; ++b) {
        Pixel rgb{r/16., g/16., b/16.};
        const auto before = lab(rgb);
        const auto output = adjustTone(rgb, 1, 2, 0, 0, PipelineVersion::V2);
        const auto after = lab(output);
        if (rgbaReference) {
            unsigned char bytes[4]{};
            shader.seekg(4*(b*289+r*17+g));
            shader.read(reinterpret_cast<char*>(bytes),4);
            require(bool(shader) && bytes[3]==255,"Missing shader sample");
            for (int c=0;c<3;++c) gpu.add(std::abs(std::round(255*output[c])-bytes[c]));
        }
        const double c = std::hypot(before[1],before[2]);
        if (c < .02) continue; // hue is unstable near the neutral axis
        const double cross = before[1]*after[2] - before[2]*after[1];
        const double dot = before[1]*after[1] + before[2]*after[2];
        hue.add(std::abs(std::atan2(cross, dot)) * 180 / 3.141592653589793);
        lightness.add(std::abs(before[0]-after[0]));
        chromaLoss.add(std::max(0., c-std::hypot(after[1],after[2])));
    }
    hue.report("hue_deg"); lightness.report("abs_L"); chromaLoss.report("chroma_loss");
    if (rgbaReference) {
        gpu.report("GL_vs_CPU_8bit");
        require(gpu.percentile(1) <= 1., "GPU tone output drifted");
    }
    require(hue.mean() < .005 && hue.percentile(1) < .5, "saturation hue drift");
    require(lightness.percentile(1) < .001 && chromaLoss.percentile(1) < .0001,
            "saturation darkened or desaturated a boundary color");
    const auto white = applyHighlightRolloff({1,1,1}, .00001);
    require(1.-white[0] < .00001, "discontinuous highlight shoulder at zero");
    std::cout << "white_jump=" << 1.-white[0] << '\n';
}

void rampTest() {
    for (double strength : {.00001, .001, .01, .24, .25, .35, 1.}) {
        double last=-1.;
        for (int i=0; i<=4096; ++i) {
            double x=i/1024.;
            auto y=applyHighlightRolloff({x,x,x},strength);
            require(y[0]>=last && y[0]<=1. && y[0]==y[1] && y[1]==y[2],
                    "neutral highlight ramp is tinted or reverses direction");
            last=y[0];
        }
    }
    for (double gain : {1.00001, 1.01, 1.5, 2.}) {
        const auto blue=adjustTone({0.,0.,1.},1.,gain,0.,0.,PipelineVersion::V2);
        require(blue[0]<.001 && blue[1]<.001 && blue[2]>.999, "blue cusp shifted");
    }
    for (int i=0; i<=255; ++i) {
        const double x=i/255.;
        const auto v=adjustTone({x,x,x},1.,2.,1.,1.,PipelineVersion::V2);
        for (double ch:v) require(std::abs(ch-x)<1e-5, "gray axis drift");
    }
}

void rawRangeTest() {
    const std::atomic<bool> cancel{false};
    // These XYZ values cover recoverable highlights and negative linear RGB.
    // A clamp to the lookup lattice before evaluation would lose both.
    auto transform=[](Pixel xyz) -> Pixel {
        const auto c=xyzToLinearSrgb(xyz);
        return {.5+.1*c[0], .5+.1*c[1], .5+.1*c[2]};
    };
    const auto lut=BakedColorLut::bake(17,4.,transform,2,cancel);
    for (auto v : {std::array<unsigned short,3>{30000,32000,34000},
                   std::array<unsigned short,3>{1000,7000,12000}}) {
        const Pixel xyz{v[0]/65535.*4.,v[1]/65535.*4.,v[2]/65535.*4.};
        const auto expected=transform(xyz);
        const auto out=lut.applyRaw16(v[0],v[1],v[2]);
        for (int c=0;c<3;++c)
            require(std::abs(out[c]-expected[c])<1e-12, "RAW highlight or negative channel lost");
    }
}

void interpolationTest(bool benchmark) {
    std::istringstream id("LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n"
                          "0 0 1\n1 0 1\n0 1 1\n1 1 1\n");
    const auto cube = Cube::read(id);
    const std::atomic<bool> cancel{false};
    for (bool raw : {false, true}) {
        const auto transform = [&](Pixel x) {
            if (!raw) x = decode(x, Space::Srgb);
            auto rgb = renderV2(x, cube, Space::Srgb, Space::Srgb, 1., .35, 1., .55);
            return adjustTone(rgb, 1.15, 1.12, .30, .25, PipelineVersion::V2);
        };
        using Clock = std::chrono::steady_clock;
        const auto start = Clock::now();
        size_t refinements = 0;
        bool count = false; // false during parallel baking and timing
        const auto lut = BakedColorLut::bake(49, raw ? 4. : 0., [&](Pixel x) {
            if (count) ++refinements;
            return transform(x);
        }, 4, cancel);
        const auto ready = Clock::now();
        std::vector<std::array<unsigned short,3>> samples;
        std::vector<Pixel> reference;
        unsigned seed = 19;
        auto next = [&](){ seed = 1664525u*seed+1013904223u; return seed >> 24; };
        for (int i=0; i<65536; ++i) {
            Pixel p{next()/255., next()/255., next()/255.};
            if (raw) {
                p = decode(p, Space::Srgb);
                for (double& v : p) v *= .25;
            }
            const double range = raw ? 65535. : 255.;
            std::array<unsigned short,3> input{};
            for (int k=0; k<3; ++k) {
                input[k] = static_cast<unsigned short>(std::round(p[k]*range));
                p[k] = input[k]/range;
            }
            samples.push_back(input);
            if (raw) for (double& v : p) v *= 4.;
            reference.push_back(transform(p));
        }
        auto apply = [&](const auto& v) {
            return raw ? lut.applyRaw16(v[0], v[1], v[2]) : lut.applyRgb8(v[0], v[1], v[2]);
        };
        Stats error;
        count = true;
        for (size_t i=0; i<samples.size(); ++i) {
            const auto output = apply(samples[i]);
            for (int c=0; c<3; ++c) error.add(255*std::abs(output[c]-reference[i][c]));
        }
        error.report(raw ? "XYZ16" : "RGB8");
        require(error.mean()<.05 && error.percentile(.99)<.55 && error.percentile(1)<4.,
                "accelerated transform diverged from the reference");
        require(refinements < samples.size()/3, "too many refinements on color sweep");
        count = false;
        if (benchmark) {
            std::cout << "refinement %=" << 100.*refinements/samples.size() << " ";
            double checksum = 0;
            const auto t0 = Clock::now();
            for (int i=0; i<16; ++i) for (const auto& v : samples) checksum += apply(v)[i%3];
            const auto t1 = Clock::now();
            std::cout << "bake_ms=" << std::chrono::duration<double,std::milli>(ready-start).count()
                      << " ns/pixel=" << std::chrono::duration<double,std::nano>(t1-t0).count()/(16*samples.size())
                      << " checksum=" << checksum << '\n';
        }
    }
}
}

int main(int argc, char** argv) try {
    saturationTest(argc > 2 ? argv[2] : nullptr);
    rampTest();
    rawRangeTest();
    interpolationTest(argc > 1);
    return 0;
} catch (const std::exception& e) {
    std::cerr << e.what() << '\n';
    return 1;
}
