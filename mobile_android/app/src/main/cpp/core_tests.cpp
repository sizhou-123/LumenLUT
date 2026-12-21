#ifndef NOMINMAX
#define NOMINMAX
#endif
#include "color_core.h"
#include "image_pipeline.h"
#include "raw_decoder.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <jpeglib.h>
#include <sstream>
#include <stdexcept>
#include <limits>
void check(bool ok) { if(!ok) throw std::runtime_error("Assertion failed"); }
template<class F> void rejects(F action) {
    bool rejected=false;
    try { action(); } catch(const std::invalid_argument&) { rejected=true; }
    check(rejected);
}
int main() {
    const sony::Pixel sample{.2,.4,.8};
    check(sony::adjustTone(sample,1,1)==sample);
    auto mono=sony::adjustTone(sample,1,0);
    check(std::abs(mono[0]-.38636)<1e-12 && mono[0]==mono[1] && mono[1]==mono[2]);
    auto contrast=sony::adjustTone({.2,.5,.8},1.5,1);
    check(std::abs(contrast[0]-.05)<1e-12 && contrast[1]==.5 && std::abs(contrast[2]-.95)<1e-12);
    auto clipped=sony::adjustTone({0,.5,1},1.5,2);
    check(clipped[0]==0 && clipped[2]==1);
    for(double bad:{-1.0,2.0,std::numeric_limits<double>::quiet_NaN()})
        rejects([&]{sony::adjustTone(sample,bad,1);});
    for(double bad:{-1.0,3.0,std::numeric_limits<double>::infinity()})
        rejects([&]{sony::adjustTone(sample,1,bad);});
    std::atomic<bool> cancelled{true};
    bool cancellationObserved=false;
    try {sony::renderFile("absent","absent","absent","absent",{},cancelled);} catch(const std::runtime_error& error) {cancellationObserved=std::string(error.what())=="Cancelled";}
    check(cancellationObserved);
    rejects([&]{sony::decodeRaw("absent",1000);});
    rejects([&]{sony::decodeRaw("absent",5500,101);});
    const std::string rows="0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
    for(const auto& text:std::vector<std::string>{"", "LUT_1D_SIZE 2\n0 0 0\n1 1 1", "LUT_3D_SIZE 1\n", "LUT_3D_SIZE 999999\n", "LUT_3D_SIZE 2\n0 0 0", "LUT_3D_SIZE 2\nLUT_3D_SIZE 2\n"+rows, "LUT_3D_SIZE 2\nDOMAIN_MIN 1 1 1\n"+rows, "LUT_3D_SIZE 2\n"+rows+"0 0 0\n", "LUT_3D_SIZE 2\n0 nan 0\n", "LUT_3D_SIZE 2 x\n"+rows}) {
        rejects([&] {std::istringstream stream(text); sony::Cube::read(stream);});
    }
    std::istringstream stream("LUT_3D_SIZE 2\n"+rows);
    auto cube=sony::Cube::read(stream);
    auto clamped=cube.apply({-1,.5,2});
    check(clamped[0]==0 && clamped[1]==.5 && clamped[2]==1);
    rejects([&]{cube.apply({std::numeric_limits<double>::quiet_NaN(),0,0});});
    for(double value:{-1.0,1.1,std::numeric_limits<double>::infinity()}) rejects([&]{sony::render({.1,.2,.3},cube,sony::Space::Srgb,sony::Space::Srgb,value,0);});
    rejects([&]{sony::render({.1,.2,.3},cube,sony::Space::Srgb,sony::Space::Srgb,.5,17);});
    rejects([&]{sony::encode({0,0,0},static_cast<sony::Space>(99));});
    rejects([&]{sony::render({0,0,0},cube,sony::Space::Gamma24,sony::Space::Srgb,1,0);});
    auto zero=sony::render({.1,.2,.3},cube,sony::Space::Slog3,sony::Space::Srgb,0,0);
    auto base=sony::encode({.1,.2,.3},sony::Space::Srgb);
    for(int i=0;i<3;++i) check(std::abs(zero[i]-std::max(0.0,std::min(1.0,base[i])))<1e-12);
    for(int i=0;i<256;++i) {
        const auto r=static_cast<unsigned char>(i),g=static_cast<unsigned char>(255-i),b=static_cast<unsigned char>((i*37)%256);
        check(sony::decodeSrgb8(r,g,b)==sony::decode({r/255.0,g/255.0,b/255.0},sony::Space::Srgb));
    }

    // Stage A (v2) checks: neutral identity, S-curve contrast, OKLab saturation/vibrance/density, Bradford WB, area downsampling.
    check(sony::adjustTone(sample,1,1,0,0,sony::PipelineVersion::V2)==sample);
    auto v1Ignored=sony::adjustTone(sample,1.2,.8,.5,.5,sony::PipelineVersion::V1);
    check(v1Ignored==sony::adjustTone(sample,1.2,.8));

    auto v2HighContrast=sony::adjustTone({.1,.2,.9},1.5,1,0,0,sony::PipelineVersion::V2);
    check(v2HighContrast[0]>0.0 && v2HighContrast[0]<0.1);
    check(v2HighContrast[1]<0.2);
    check(v2HighContrast[2]>0.9 && v2HighContrast[2]<1.0);
    auto v2MidContrast=sony::adjustTone({0,.5,1},1.5,1,0,0,sony::PipelineVersion::V2);
    check(v2MidContrast[0]==0.0 && std::abs(v2MidContrast[1]-0.5)<1e-12 && v2MidContrast[2]==1.0);
    auto v2Soft=sony::adjustTone({.2,.5,.8},.5,1,0,0,sony::PipelineVersion::V2);
    check(v2Soft[0]>.2 && std::abs(v2Soft[1]-.5)<1e-12 && v2Soft[2]<.8);

    auto v2Mono=sony::adjustTone(sample,1,0,0.5,0.5,sony::PipelineVersion::V2);
    check(std::abs(v2Mono[0]-v2Mono[1])<1e-12 && std::abs(v2Mono[1]-v2Mono[2])<1e-12);

    const sony::Pixel mutedBlue{.42,.48,.56};
    const sony::Pixel vividRed{.90,.12,.12};
    const sony::Pixel skinSample{.78,.56,.46};
    const sony::Pixel boostedMuted=sony::adjustTone(mutedBlue,1,1,1,0,sony::PipelineVersion::V2);
    const sony::Pixel boostedVivid=sony::adjustTone(vividRed,1,1,1,0,sony::PipelineVersion::V2);
    const sony::Pixel boostedSkin=sony::adjustTone(skinSample,1,1,1,0,sony::PipelineVersion::V2);
    check((boostedMuted[2]-boostedMuted[0])>(mutedBlue[2]-mutedBlue[0])*1.3);
    check((boostedVivid[0]-boostedVivid[1])<(vividRed[0]-vividRed[1])*1.45);
    check((boostedSkin[0]-boostedSkin[2])<(skinSample[0]-skinSample[2])*1.45);

    const sony::Pixel gray{.5,.5,.5};
    const auto grayDense=sony::adjustTone(gray,1,1,0,1,sony::PipelineVersion::V2);
    for(int c=0;c<3;++c) check(std::abs(grayDense[c]-gray[c])<1e-6);
    const sony::Pixel sky{.25,.55,.92};
    const auto skyDense=sony::adjustTone(sky,1,1,0,1,sony::PipelineVersion::V2);
    check(skyDense[2]<sky[2] && skyDense[1]<sky[1]);

    for(double bad:{-1.1,1.1,std::numeric_limits<double>::quiet_NaN()})
        rejects([&]{sony::adjustTone(sample,1,1,bad,0,sony::PipelineVersion::V2);});
    for(double bad:{-0.1,1.1,std::numeric_limits<double>::infinity()})
        rejects([&]{sony::adjustTone(sample,1,1,0,bad,sony::PipelineVersion::V2);});
    rejects([&]{sony::adjustTone(sample,1,1,0,0,static_cast<sony::PipelineVersion>(3));});

    const auto idWb=sony::bradfordAdaptation(sony::d65White,sony::d65White);
    check(sony::applyMatrix(idWb,sony::d65White)==sony::d65White);
    const auto warmWb=sony::bradfordAdaptation(sony::whitePointForTemperature(8000,0),sony::d65White);
    const auto coolWb=sony::bradfordAdaptation(sony::whitePointForTemperature(3000,0),sony::d65White);
    const auto warmXyz=sony::applyMatrix(warmWb,sony::d65White);
    const auto coolXyz=sony::applyMatrix(coolWb,sony::d65White);
    const auto warmRgb=sony::encode(warmXyz,sony::Space::Srgb);
    const auto coolRgb=sony::encode(coolXyz,sony::Space::Srgb);
    check(warmRgb[0]>warmRgb[2] && coolRgb[2]>coolRgb[0]);
    const auto magentaWb=sony::bradfordAdaptation(sony::whitePointForTemperature(6500,80),sony::d65White);
    const auto greenWb=sony::bradfordAdaptation(sony::whitePointForTemperature(6500,-80),sony::d65White);
    const auto magRgb=sony::encode(sony::applyMatrix(magentaWb,sony::d65White),sony::Space::Srgb);
    const auto grnRgb=sony::encode(sony::applyMatrix(greenWb,sony::d65White),sony::Space::Srgb);
    check(magRgb[1]<magRgb[0] && grnRgb[1]>grnRgb[0]);
    rejects([&]{sony::whitePointForTemperature(1500,0);});
    rejects([&]{sony::whitePointForTemperature(5500,101);});

    // Anti-aliased downsampling & v2 JPEG white balance end-to-end check.
    {
        const auto dir=std::filesystem::current_path()/"sony_lut_core_test";
        std::filesystem::create_directories(dir);
        const auto jpgPath=(dir/"stripes.jpg").string();
        const auto cubePath=(dir/"id.cube").string();
        std::ofstream(cubePath)<<"LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
        jpeg_compress_struct cinfo{};
        jpeg_error_mgr jerr{};
        cinfo.err=jpeg_std_error(&jerr);
        jpeg_create_compress(&cinfo);
        FILE* fp=fopen(jpgPath.c_str(),"wb");
        check(fp!=nullptr);
        jpeg_stdio_dest(&cinfo,fp);
        cinfo.image_width=16;cinfo.image_height=16;cinfo.input_components=3;cinfo.in_color_space=JCS_RGB;
        jpeg_set_defaults(&cinfo);jpeg_set_quality(&cinfo,100,TRUE);
        for(int c=0;c<3;++c){cinfo.comp_info[c].h_samp_factor=1;cinfo.comp_info[c].v_samp_factor=1;}
        jpeg_start_compress(&cinfo,TRUE);
        std::vector<unsigned char> row(16*3);
        for(int y=0;y<16;++y) {
            for(int x=0;x<16;++x) {
                const unsigned char v=((x+y)%2==0)?0:255;
                row[x*3]=v;row[x*3+1]=v;row[x*3+2]=v;
            }
            unsigned char* p=row.data();
            jpeg_write_scanlines(&cinfo,&p,1);
        }
        jpeg_finish_compress(&cinfo);jpeg_destroy_compress(&cinfo);fclose(fp);

        sony::ImageParameters p;
        p.maximumEdge=8; p.version=sony::PipelineVersion::V2;
        std::atomic<bool> cancel{false};
        const auto aa=sony::renderPreview(jpgPath,cubePath,p,cancel);
        check(aa.width==8 && aa.height==8);
        // Area-averaged checkerboard in linear light is ~0.5 linear -> ~188 sRGB, not 0 or 255.
        check(aa.rgba[0]>150 && aa.rgba[0]<220);

        p.temperature=8000;
        const auto warmPreview=sony::renderPreview(jpgPath,cubePath,p,cancel);
        check(warmPreview.rgba[0]>warmPreview.rgba[2]);

        // Stage A bugfix regression: JPEG v2 at 6500K/tint=0 must be bit-identical to default (no color shift).
        p.temperature=0; p.tint=0;
        const auto baseJpgPreview=sony::renderPreview(jpgPath,cubePath,p,cancel);
        p.temperature=6500; p.tint=0;
        const auto wb6500Preview=sony::renderPreview(jpgPath,cubePath,p,cancel);
        check(baseJpgPreview.rgba==wb6500Preview.rgba);
        std::filesystem::remove_all(dir);
    }

    // Stage A bugfix regression: 4000K boundary continuity with tint & tiny contrast above 1.0 without NaN.
    const auto tinyContrast=sony::adjustTone(sample,1.0+1e-12,1,0,0,sony::PipelineVersion::V2);
    for(double v:tinyContrast) check(std::isfinite(v));
    const auto wp3999=sony::whitePointForTemperature(3999.5,50.0);
    const auto wp4000=sony::whitePointForTemperature(4000.0,50.0);
    const auto wp4001=sony::whitePointForTemperature(4000.5,50.0);
    for(int c=0;c<3;++c) {
        check(std::abs(wp4000[c]-wp3999[c])<0.01);
        check(std::abs(wp4001[c]-wp4000[c])<0.01);
    }

    // Multi-brand Log spaces (Canon Log 2/3, Nikon N-Log, Fuji F-Log/F-Log2, Lumix V-Log, Apple Log).
    const std::vector<sony::Space> newLogSpaces{
        sony::Space::CanonLog2,
        sony::Space::CanonLog3,
        sony::Space::NLog,
        sony::Space::FLog,
        sony::Space::FLog2,
        sony::Space::VLog,
        sony::Space::AppleLog,
    };
    const sony::Pixel gray18Xyz = sony::decode({0.18, 0.18, 0.18}, sony::Space::Gamma24);
    for (sony::Space sp : newLogSpaces) {
        check(sony::isValidInputSpace(sp));
        check(sony::isLogSpace(sp));
        const sony::Pixel testSamples[] = {
            {0.02, 0.02, 0.02},
            {0.18, 0.18, 0.18},
            {0.45, 0.25, 0.15},
            {0.90, 0.90, 0.90},
        };
        for (const auto& s : testSamples) {
            const auto enc = sony::encode(s, sp);
            const auto dec = sony::decode(enc, sp);
            for (int c = 0; c < 3; ++c) {
                check(std::isfinite(enc[c]) && std::isfinite(dec[c]));
                check(std::abs(dec[c] - s[c]) < 1e-6);
            }
        }
        const auto midEnc = sony::encode({0.18 * 0.95047, 0.18, 0.18 * 1.08883}, sp);
        for (int c = 0; c < 3; ++c) {
            check(midEnc[c] > 0.25 && midEnc[c] < 0.65);
        }
        const auto compressed = sony::compressGamutLinear({0.8, 0.1, 0.02}, sp, 1.0);
        for (int c = 0; c < 3; ++c) check(std::isfinite(compressed[c]));
        const auto logRendered = sony::renderV2(gray18Xyz, cube, sp, sony::Space::Srgb, 1.0, 0.0, 1.0, 0.35);
        const auto srgbRendered = sony::renderV2(gray18Xyz, cube, sony::Space::Srgb, sony::Space::Srgb, 1.0, 0.0, 1.0, 0.35);
        double maxDiff = 0.0;
        for (int c = 0; c < 3; ++c) {
            check(std::isfinite(logRendered[c]));
            maxDiff = std::max(maxDiff, std::abs(logRendered[c] - srgbRendered[c]));
        }
        check(maxDiff > 0.02);
    }
    check(sony::isValidInputSpace(sony::Space::Srgb));
    check(sony::isValidInputSpace(sony::Space::Slog3));
    check(!sony::isValidInputSpace(sony::Space::Gamma24));
    check(!sony::isValidInputSpace(static_cast<sony::Space>(99)));

    // Wide-gamut Display P3 and Adobe RGB ICC JPEG conversion checks.
    {
        const auto dir = std::filesystem::current_path() / "lumenlut_icc_test";
        std::filesystem::create_directories(dir);
        const auto cubePath = (dir / "id.cube").string();
        std::ofstream(cubePath) << "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
        auto writeTaggedJpeg = [](const std::string& path, const std::string& desc, unsigned char r, unsigned char g, unsigned char b) {
            jpeg_compress_struct cinfo{};
            jpeg_error_mgr jerr{};
            cinfo.err = jpeg_std_error(&jerr);
            jpeg_create_compress(&cinfo);
            FILE* fp = fopen(path.c_str(), "wb");
            check(fp != nullptr);
            jpeg_stdio_dest(&cinfo, fp);
            cinfo.image_width = 8; cinfo.image_height = 8; cinfo.input_components = 3; cinfo.in_color_space = JCS_RGB;
            jpeg_set_defaults(&cinfo); jpeg_set_quality(&cinfo, 100, TRUE);
            for (int c = 0; c < 3; ++c) { cinfo.comp_info[c].h_samp_factor = 1; cinfo.comp_info[c].v_samp_factor = 1; }
            jpeg_start_compress(&cinfo, TRUE);
            if (!desc.empty()) {
                std::string marker("ICC_PROFILE\0\x01\x01", 14);
                marker += desc;
                jpeg_write_marker(&cinfo, JPEG_APP0 + 2, reinterpret_cast<const JOCTET*>(marker.data()), static_cast<unsigned>(marker.size()));
            }
            std::vector<unsigned char> row(8 * 3);
            for (int x = 0; x < 8; ++x) { row[x * 3] = r; row[x * 3 + 1] = g; row[x * 3 + 2] = b; }
            for (int y = 0; y < 8; ++y) { unsigned char* ptr = row.data(); jpeg_write_scanlines(&cinfo, &ptr, 1); }
            jpeg_finish_compress(&cinfo); jpeg_destroy_compress(&cinfo); fclose(fp);
        };
        std::atomic<bool> cancel{false};
        sony::ImageParameters p; p.version = sony::PipelineVersion::V2; p.maximumEdge = 8;
        const auto srgbGreen = (dir / "srgb_green.jpg").string();
        const auto p3Green = (dir / "p3_green.jpg").string();
        const auto adobeGreen = (dir / "adobe_green.jpg").string();
        const auto p3Gray = (dir / "p3_gray.jpg").string();
        const auto srgbGray = (dir / "srgb_gray.jpg").string();
        writeTaggedJpeg(srgbGreen, "", 0, 220, 0);
        writeTaggedJpeg(p3Green, "Display P3", 0, 220, 0);
        writeTaggedJpeg(adobeGreen, "Adobe RGB (1998)", 0, 220, 0);
        writeTaggedJpeg(srgbGray, "", 128, 128, 128);
        writeTaggedJpeg(p3Gray, "Display P3", 128, 128, 128);

        const auto pvSrgbG = sony::renderPreview(srgbGreen, cubePath, p, cancel);
        const auto pvP3G = sony::renderPreview(p3Green, cubePath, p, cancel);
        const auto pvAdobeG = sony::renderPreview(adobeGreen, cubePath, p, cancel);
        // Pure green in P3/Adobe RGB expands beyond sRGB green primary; red stays clamped or negative-clamped to 0, blue differs from plain sRGB.
        check(pvP3G.rgba[1] >= pvSrgbG.rgba[1]);
        check(std::abs(int(pvP3G.rgba[2]) - int(pvSrgbG.rgba[2])) <= 12);
        // Check a saturated red-orange to ensure gamut conversion shifts channels relative to untagged sRGB.
        const auto srgbRed = (dir / "srgb_red.jpg").string();
        const auto p3Red = (dir / "p3_red.jpg").string();
        const auto adobeRed = (dir / "adobe_red.jpg").string();
        writeTaggedJpeg(srgbRed, "", 200, 80, 40);
        writeTaggedJpeg(p3Red, "Display P3", 200, 80, 40);
        writeTaggedJpeg(adobeRed, "Adobe RGB (1998)", 200, 80, 40);
        const auto pvSrgbR = sony::renderPreview(srgbRed, cubePath, p, cancel);
        const auto pvP3R = sony::renderPreview(p3Red, cubePath, p, cancel);
        const auto pvAdobeR = sony::renderPreview(adobeRed, cubePath, p, cancel);
        check(std::abs(int(pvP3R.rgba[0]) - int(pvSrgbR.rgba[0])) >= 5);
        check(std::abs(int(pvAdobeR.rgba[0]) - int(pvSrgbR.rgba[0])) >= 5);

        const auto pvSrgbGr = sony::renderPreview(srgbGray, cubePath, p, cancel);
        const auto pvP3Gr = sony::renderPreview(p3Gray, cubePath, p, cancel);
        for (int c = 0; c < 3; ++c) {
            check(std::abs(int(pvP3Gr.rgba[c]) - int(pvSrgbGr.rgba[c])) <= 2);
        }
        (void)pvAdobeG;
        std::filesystem::remove_all(dir);
    }

    std::cout<<"Parser and pipeline checks passed\n";
}
