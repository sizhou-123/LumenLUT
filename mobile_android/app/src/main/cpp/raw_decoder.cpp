#include "raw_decoder.h"
#include <algorithm>
#include <cctype>
#include <cmath>
#include <stdexcept>
namespace sony {
namespace {
void checked(int status) {
    if(status!=LIBRAW_SUCCESS) throw std::runtime_error(libraw_strerror(status));
}
std::string trimAscii(const char* rawStr) {
    if(!rawStr) return {};
    std::string s(rawStr);
    while(!s.empty() && (s.back()=='\0' || std::isspace(static_cast<unsigned char>(s.back())))) s.pop_back();
    size_t start=0;
    while(start<s.size() && std::isspace(static_cast<unsigned char>(s[start]))) ++start;
    return s.substr(start);
}
}
RawImage decodeRaw(const std::string& path, double temperature, double tint, const std::atomic<bool>* cancelled, bool draft, bool highlightRecovery) {
    if(!std::isfinite(temperature) || !std::isfinite(tint) || (temperature!=0 && (temperature<2000 || temperature>10000)) || std::abs(tint)>100) throw std::invalid_argument("Invalid white balance");
    LibRaw raw;
    if(cancelled) raw.set_progress_handler([](void* data,LibRaw_progress,int,int){return static_cast<const std::atomic<bool>*>(data)->load()?1:0;},const_cast<std::atomic<bool>*>(cancelled));
    auto& p=raw.imgdata.params;
    p.output_color=5; // LibRaw XYZ uses the D65 RGB-to-XYZ matrix.
    p.output_bps=16;
    p.gamm[0]=1;
    p.gamm[1]=1;
    p.no_auto_bright=1;
    p.adjust_maximum_thr=0;
    p.use_camera_wb=1;
    p.use_auto_wb=0;
    p.half_size=draft?1:0;
    p.user_qual=3; // AHD, matching rawpy's reference.
    if(highlightRecovery) {
        p.highlight=2; // Blend highlight recovery for overexposed channels without pre-halving exp_shift.
    }
    checked(raw.open_file(path.c_str()));
    if(temperature!=0) {
        const double t=temperature;
        const double x=t<=4000 ? -.2661239e9/(t*t*t)-.2343580e6/(t*t)+.8776956e3/t+.179910 : -3.0258469e9/(t*t*t)+2.1070379e6/(t*t)+.2226347e3/t+.240390;
        const double y=t<=2222 ? -1.1063814*x*x*x-1.34811020*x*x+2.18555832*x-.20219683 : (t<=4000 ? -.9549476*x*x*x-1.37418593*x*x+2.09137015*x-.16748867 : 3.0817580*x*x*x-5.87338670*x*x+3.75112997*x-.37001483);
        const double white[3]={x/y,1,(1-x-y)/y};
        bool matrixOk=true;
        float candidateMul[4]{};
        for(int channel=0;channel<3;++channel) {
            double response=0;
            for(int axis=0;axis<3;++axis) response+=raw.imgdata.color.cam_xyz[channel][axis]*white[axis];
            if(!(response>0) || !std::isfinite(response)) { matrixOk=false; break; }
            candidateMul[channel]=static_cast<float>(1/response);
        }
        if(matrixOk) {
            candidateMul[1]*=static_cast<float>(std::exp2(-tint/100));
            candidateMul[3]=candidateMul[1];
            for(int c=0;c<4;++c) p.user_mul[c]=candidateMul[c];
            p.use_camera_wb=0;
        } else {
            p.use_camera_wb=1;
        }
    }
    RawImage result;
    result.make=trimAscii(raw.imgdata.idata.make);
    result.model=trimAscii(raw.imgdata.idata.model);
    result.timestamp=raw.imgdata.other.timestamp;
    result.originalFlip=raw.imgdata.sizes.flip;
    if(raw.imgdata.color.cam_mul[0]>0 && raw.imgdata.color.cam_mul[1]>0 && raw.imgdata.color.cam_mul[2]>0) {
        Matrix3 camXyz{};
        for(int r=0;r<3;++r) for(int c=0;c<3;++c) camXyz[r][c]=raw.imgdata.color.cam_xyz[r][c];
        if(auto inv=invertMatrix(camXyz)) {
            const Pixel response{1.0/raw.imgdata.color.cam_mul[0], 1.0/raw.imgdata.color.cam_mul[1], 1.0/raw.imgdata.color.cam_mul[2]};
            Pixel white=applyMatrix(*inv,response);
            if(white[0]>0 && white[1]>0 && white[2]>0 && std::isfinite(white[0]) && std::isfinite(white[1]) && std::isfinite(white[2])) {
                result.asShotWhite={white[0]/white[1], 1.0, white[2]/white[1]};
            }
        }
    }
    checked(raw.unpack());
    checked(raw.dcraw_process());
    if(highlightRecovery) {
        double minPre=1.0;
        for(int c=0;c<4;++c) {
            const double pm=raw.imgdata.color.pre_mul[c];
            if(std::isfinite(pm) && pm>1e-6 && pm<minPre) minPre=pm;
        }
        const double scale=1.0/minPre;
        result.linearScale=std::isfinite(scale) ? std::clamp(scale,1.0,16.0) : 1.0;
    } else {
        result.linearScale=1.0;
    }
    int status=0;
    result.pixels.reset(raw.dcraw_make_mem_image(&status));
    checked(status);
    if(!result.pixels || result.pixels->colors!=3 || result.pixels->bits!=16) throw std::runtime_error("Expected linear XYZ16 image");
    return result;
}
}
