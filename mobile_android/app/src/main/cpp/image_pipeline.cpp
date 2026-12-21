#include "image_pipeline.h"
#include "baked_lut.h"
#include "film_effects.h"
#include "raw_decoder.h"
#include "pipeline_cache.h"
#include "guided_filter.h"
#include "scene_masks.h"
#include <optional>
#include <future>
#include <thread>
#include <jpeglib.h>
#include <csetjmp>
#include <cstdio>
#include <fstream>
#include <memory>
#include <vector>
#include <cmath>
#include <stdexcept>
#include <algorithm>
#include <ctime>
#include <cstring>
namespace sony {
namespace {
struct JpegError { jpeg_error_mgr base; jmp_buf jump; char message[JMSG_LENGTH_MAX]; };
void jpegFailure(j_common_ptr info) {
    auto* error=reinterpret_cast<JpegError*>(info->err);
    info->err->format_message(info,error->message);
    longjmp(error->jump,1);
}
void checkCancel(const std::atomic<bool>& cancelled) {
    if(cancelled.load()) throw std::runtime_error("Cancelled");
}
std::pair<int, int> mapDisplayToRaw(int dx,int dy,int width,int height,int orientation) {
    int sx=dx,sy=dy;
    switch(orientation) {
        case 2:sx=width-1-dx;break;
        case 3:sx=width-1-dx;sy=height-1-dy;break;
        case 4:sy=height-1-dy;break;
        case 5:sx=dy;sy=dx;break;
        case 6:sx=dy;sy=height-1-dx;break;
        case 7:sx=width-1-dy;sy=height-1-dx;break;
        case 8:sx=width-1-dy;sy=dx;break;
    }
    return {sx, sy};
}
size_t orientedOffset(int dx,int dy,int width,int height,int orientation) {
    const auto [sx, sy] = mapDisplayToRaw(dx, dy, width, height, orientation);
    return (static_cast<size_t>(sy)*width+sx)*3;
}
const std::array<double,256>& srgb8ToLinearTable() {
    static const auto table=[] {
        std::array<double,256> values{};
        for(int i=0;i<256;++i) {
            const double v=i/255.0;
            values[i]=v<=0.04045 ? v/12.92 : std::pow((v+0.055)/1.055,2.4);
        }
        return values;
    }();
    return table;
}
unsigned char linearToSrgb8(double v) {
    v=std::clamp(v,0.0,1.0);
    const double encoded=v<=0.0031308 ? 12.92*v : 1.055*std::pow(v,1.0/2.4)-0.055;
    return static_cast<unsigned char>(std::clamp(std::lround(encoded*255.0),0L,255L));
}
void sampleAreaRgb8(const unsigned char* rgb,int x,int y,int width,int height,int displayWidth,int displayHeight,int outWidth,int outHeight,int orientation,unsigned char out[3]) {
    if(outWidth>=displayWidth && outHeight>=displayHeight) {
        const size_t off=orientedOffset(std::min(displayWidth-1,x),std::min(displayHeight-1,y),width,height,orientation);
        std::copy_n(rgb+off,3,out);
        return;
    }
    const double scaleX=static_cast<double>(displayWidth)/outWidth;
    const double scaleY=static_cast<double>(displayHeight)/outHeight;
    const double sx0=x*scaleX, sx1=std::min<double>(displayWidth,(x+1)*scaleX);
    const double sy0=y*scaleY, sy1=std::min<double>(displayHeight,(y+1)*scaleY);
    const int ix0=std::clamp(static_cast<int>(std::floor(sx0)),0,displayWidth-1);
    const int ix1=std::clamp(static_cast<int>(std::ceil(sx1))-1,ix0,displayWidth-1);
    const int iy0=std::clamp(static_cast<int>(std::floor(sy0)),0,displayHeight-1);
    const int iy1=std::clamp(static_cast<int>(std::ceil(sy1))-1,iy0,displayHeight-1);
    const auto& toLin=srgb8ToLinearTable();
    double acc[3]{0,0,0}, wsum=0;
    for(int dy=iy0;dy<=iy1;++dy) {
        const double wy=std::min<double>(dy+1,sy1)-std::max<double>(dy,sy0);
        if(wy<=0) continue;
        for(int dx=ix0;dx<=ix1;++dx) {
            const double wx=std::min<double>(dx+1,sx1)-std::max<double>(dx,sx0);
            if(wx<=0) continue;
            const double w=wx*wy;
            const size_t off=orientedOffset(dx,dy,width,height,orientation);
            acc[0]+=w*toLin[rgb[off]];
            acc[1]+=w*toLin[rgb[off+1]];
            acc[2]+=w*toLin[rgb[off+2]];
            wsum+=w;
        }
    }
    const double inv=wsum>0 ? 1.0/wsum : 1.0;
    for(int c=0;c<3;++c) out[c]=linearToSrgb8(acc[c]*inv);
}
void sampleAreaXyz16(const unsigned short* xyz,int x,int y,int width,int height,int displayWidth,int displayHeight,int outWidth,int outHeight,int orientation,unsigned short out[3]) {
    if(outWidth>=displayWidth && outHeight>=displayHeight) {
        const size_t off=orientedOffset(std::min(displayWidth-1,x),std::min(displayHeight-1,y),width,height,orientation);
        std::copy_n(xyz+off,3,out);
        return;
    }
    const double scaleX=static_cast<double>(displayWidth)/outWidth;
    const double scaleY=static_cast<double>(displayHeight)/outHeight;
    const double sx0=x*scaleX, sx1=std::min<double>(displayWidth,(x+1)*scaleX);
    const double sy0=y*scaleY, sy1=std::min<double>(displayHeight,(y+1)*scaleY);
    const int ix0=std::clamp(static_cast<int>(std::floor(sx0)),0,displayWidth-1);
    const int ix1=std::clamp(static_cast<int>(std::ceil(sx1))-1,ix0,displayWidth-1);
    const int iy0=std::clamp(static_cast<int>(std::floor(sy0)),0,displayHeight-1);
    const int iy1=std::clamp(static_cast<int>(std::ceil(sy1))-1,iy0,displayHeight-1);
    double acc[3]{0,0,0}, wsum=0;
    for(int dy=iy0;dy<=iy1;++dy) {
        const double wy=std::min<double>(dy+1,sy1)-std::max<double>(dy,sy0);
        if(wy<=0) continue;
        for(int dx=ix0;dx<=ix1;++dx) {
            const double wx=std::min<double>(dx+1,sx1)-std::max<double>(dx,sx0);
            if(wx<=0) continue;
            const double w=wx*wy;
            const size_t off=orientedOffset(dx,dy,width,height,orientation);
            acc[0]+=w*xyz[off];
            acc[1]+=w*xyz[off+1];
            acc[2]+=w*xyz[off+2];
            wsum+=w;
        }
    }
    const double inv=wsum>0 ? 1.0/wsum : 1.0;
    for(int c=0;c<3;++c) out[c]=static_cast<unsigned short>(std::clamp(std::lround(acc[c]*inv),0L,65535L));
}
void downsampleRowsSeparable(const unsigned char* rgb,const unsigned short* xyz,bool isJpeg,int width,int height,int displayWidth,int displayHeight,int outWidth,int outHeight,int orientation,int firstY,int lastY,unsigned char* outRgb,unsigned short* outXyz,const std::atomic<bool>& cancelled) {
    if(outWidth>=displayWidth && outHeight>=displayHeight) {
        for(int y=firstY;y<lastY;++y) {
            checkCancel(cancelled);
            for(int x=0;x<outWidth;++x) {
                const size_t off=orientedOffset(std::min(displayWidth-1,x),std::min(displayHeight-1,y),width,height,orientation);
                const size_t dst=(static_cast<size_t>(y)*outWidth+x)*3;
                if(isJpeg) std::copy_n(rgb+off,3,outRgb+dst);
                else std::copy_n(xyz+off,3,outXyz+dst);
            }
        }
        return;
    }
    const double scaleX=static_cast<double>(displayWidth)/outWidth;
    const double scaleY=static_cast<double>(displayHeight)/outHeight;
    const auto& toLin=srgb8ToLinearTable();
    std::vector<int> ix0(outWidth), ix1(outWidth);
    std::vector<double> sx0(outWidth), sx1(outWidth);
    for(int x=0;x<outWidth;++x) {
        sx0[x]=x*scaleX; sx1[x]=std::min<double>(displayWidth,(x+1)*scaleX);
        ix0[x]=std::clamp(static_cast<int>(std::floor(sx0[x])),0,displayWidth-1);
        ix1[x]=std::clamp(static_cast<int>(std::ceil(sx1[x]))-1,ix0[x],displayWidth-1);
    }
    std::vector<double> horizRow(static_cast<size_t>(outWidth)*3);
    std::vector<double> accRow(static_cast<size_t>(outWidth)*3);
    int cachedSrcY=-1;
    auto computeHoriz=[&](int dy) {
        if(dy==cachedSrcY) return;
        cachedSrcY=dy;
        for(int x=0;x<outWidth;++x) {
            double c0=0,c1=0,c2=0,wsum=0;
            for(int dx=ix0[x];dx<=ix1[x];++dx) {
                const double wx=std::min<double>(dx+1,sx1[x])-std::max<double>(dx,sx0[x]);
                if(wx<=0) continue;
                const size_t off=orientedOffset(dx,dy,width,height,orientation);
                if(isJpeg) {
                    c0+=wx*toLin[rgb[off]]; c1+=wx*toLin[rgb[off+1]]; c2+=wx*toLin[rgb[off+2]];
                } else {
                    c0+=wx*xyz[off]; c1+=wx*xyz[off+1]; c2+=wx*xyz[off+2];
                }
                wsum+=wx;
            }
            const double inv=wsum>0 ? 1.0/wsum : 1.0;
            const size_t hOff=static_cast<size_t>(x)*3;
            horizRow[hOff]=c0*inv; horizRow[hOff+1]=c1*inv; horizRow[hOff+2]=c2*inv;
        }
    };
    for(int y=firstY;y<lastY;++y) {
        checkCancel(cancelled);
        const double sy0=y*scaleY, sy1=std::min<double>(displayHeight,(y+1)*scaleY);
        const int iy0=std::clamp(static_cast<int>(std::floor(sy0)),0,displayHeight-1);
        const int iy1=std::clamp(static_cast<int>(std::ceil(sy1))-1,iy0,displayHeight-1);
        std::fill(accRow.begin(),accRow.end(),0.0);
        double wySum=0;
        for(int dy=iy0;dy<=iy1;++dy) {
            const double wy=std::min<double>(dy+1,sy1)-std::max<double>(dy,sy0);
            if(wy<=0) continue;
            computeHoriz(dy);
            for(size_t i=0;i<accRow.size();++i) accRow[i]+=wy*horizRow[i];
            wySum+=wy;
        }
        const double invY=wySum>0 ? 1.0/wySum : 1.0;
        const size_t rowDst=static_cast<size_t>(y)*outWidth*3;
        if(isJpeg) {
            for(size_t i=0;i<accRow.size();++i) outRgb[rowDst+i]=linearToSrgb8(accRow[i]*invY);
        } else {
            for(size_t i=0;i<accRow.size();++i) outXyz[rowDst+i]=static_cast<unsigned short>(std::clamp(std::lround(accRow[i]*invY),0L,65535L));
        }
    }
}
std::vector<unsigned char> rawExif(const RawImage& raw,int width,int height) {
    std::vector<unsigned char> data(6+8+2+4*12+4+2+4*12+4,0);
    std::memcpy(data.data(),"Exif\0\0II",8);
    auto put16=[&](size_t p,unsigned v){data[p]=v&255;data[p+1]=(v>>8)&255;};
    auto put32=[&](size_t p,unsigned v){for(int i=0;i<4;++i)data[p+i]=(v>>(8*i))&255;};
    put16(8,42);put32(10,8);put16(14,4);
    auto entry=[&](size_t p,unsigned tag,unsigned type,unsigned count,unsigned value){put16(p,tag);put16(p+2,type);put32(p+4,count);put32(p+8,value);};
    auto ascii=[&](const std::string& value){unsigned offset=data.size()-6;data.insert(data.end(),value.begin(),value.end());data.push_back(0);return offset;};
    const std::string makeStr = raw.make.empty() ? std::string("Camera") : raw.make;
    entry(16,271,2,static_cast<unsigned>(makeStr.size()+1),ascii(makeStr));
    entry(28,272,2,static_cast<unsigned>(raw.model.size()+1),ascii(raw.model));
    entry(40,274,3,1,1);
    const unsigned exifOffset=8+2+4*12+4;
    entry(52,34665,4,1,exifOffset);
    const size_t exif=6+exifOffset;put16(exif,raw.timestamp>0?4:3);
    char time[20]="1970:01:01 00:00:00";
    if(raw.timestamp>0) {const auto* utc=std::localtime(&raw.timestamp);if(utc)std::strftime(time,sizeof(time),"%Y:%m:%d %H:%M:%S",utc);}
    size_t position=exif+2;
    if(raw.timestamp>0) {entry(position,36867,2,20,ascii(time));position+=12;}
    entry(position,40961,3,1,1);
    entry(position+12,40962,4,1,width);entry(position+24,40963,4,1,height);
    return data;
}
std::vector<unsigned char> readProfile(const std::string& path) {
    std::ifstream file(path,std::ios::binary);
    if(!file) throw std::runtime_error("Missing sRGB ICC profile");
    return {std::istreambuf_iterator<char>(file),std::istreambuf_iterator<char>()};
}
bool isJpegFile(const std::string& source) {
    auto input=std::unique_ptr<FILE,decltype(&fclose)>(fopen(source.c_str(),"rb"),fclose);
    if(!input) throw std::runtime_error("Cannot open photo");
    unsigned char magic[2];
    if(fread(magic,1,2,input.get())!=2) throw std::runtime_error("Empty photo");
    return magic[0]==255 && magic[1]==216;
}
JpegColorProfile detectJpegColorProfile(jpeg_decompress_struct& decoder) {
    std::string combined;
    for(auto* marker=decoder.marker_list;marker;marker=marker->next) {
        if(marker->marker==JPEG_APP0+2 && marker->data_length>=14 && std::memcmp(marker->data,"ICC_PROFILE",11)==0) {
            combined.append(reinterpret_cast<const char*>(marker->data+14),marker->data_length-14);
        }
    }
    if(combined.empty()) return JpegColorProfile::Srgb;
    auto containsAsciiOrUtf16=[&](const char* needle) {
        if(combined.find(needle)!=std::string::npos) return true;
        std::string utf16;
        utf16.reserve(std::strlen(needle)*2);
        for(const char* p=needle;*p;++p) { utf16.push_back('\0'); utf16.push_back(*p); }
        return combined.find(utf16)!=std::string::npos;
    };
    const bool isSrgb=containsAsciiOrUtf16("sRGB");
    if(!isSrgb && (containsAsciiOrUtf16("Display P3") || containsAsciiOrUtf16("DisplayP3") || containsAsciiOrUtf16("DCI-P3") || containsAsciiOrUtf16("P3-D65") || containsAsciiOrUtf16("P3D65"))) {
        return JpegColorProfile::DisplayP3;
    }
    if(!isSrgb && (containsAsciiOrUtf16("Adobe RGB") || containsAsciiOrUtf16("AdobeRGB"))) {
        return JpegColorProfile::AdobeRgb;
    }
    return JpegColorProfile::Srgb;
}
void decodeJpegBuffer(const std::string& source,int maximumEdge,bool draft,const std::atomic<bool>& cancelled,std::vector<unsigned char>& rgb,int& width,int& height,int* fullWidthOut=nullptr,int* fullHeightOut=nullptr) {
    auto input=std::unique_ptr<FILE,decltype(&fclose)>(fopen(source.c_str(),"rb"),fclose);
    if(!input) throw std::runtime_error("Cannot open photo");
    jpeg_decompress_struct decoder{};
    JpegError error{};
    decoder.err=jpeg_std_error(&error.base);
    error.base.error_exit=jpegFailure;
    if(setjmp(error.jump)) {jpeg_destroy_decompress(&decoder);throw std::runtime_error(error.message);}
    jpeg_create_decompress(&decoder);
    jpeg_stdio_src(&decoder,input.get());
    jpeg_save_markers(&decoder,JPEG_APP0+2,65535);
    jpeg_read_header(&decoder,TRUE);
    const JpegColorProfile profile=detectJpegColorProfile(decoder);
    if(decoder.image_width==0 || decoder.image_height==0 || static_cast<size_t>(decoder.image_width)*decoder.image_height>100000000) {jpeg_destroy_decompress(&decoder);throw std::runtime_error("Photo dimensions unsupported");}
    if(fullWidthOut) *fullWidthOut=static_cast<int>(decoder.image_width);
    if(fullHeightOut) *fullHeightOut=static_cast<int>(decoder.image_height);
    decoder.out_color_space=JCS_RGB;
    if(draft && maximumEdge>0) {
        decoder.scale_num=1;
        for(int divisor:{8,4,2}) {
            if(std::max(decoder.image_width,decoder.image_height)>=static_cast<unsigned>(maximumEdge*divisor)) {
                decoder.scale_denom=divisor;break;
            }
        }
    }
    jpeg_start_decompress(&decoder);
    width=decoder.output_width;height=decoder.output_height;
    if(width<=0 || height<=0 || static_cast<size_t>(width)*height>100000000) {
        jpeg_destroy_decompress(&decoder);throw std::runtime_error("Photo dimensions unsupported");
    }
    rgb.resize(static_cast<size_t>(width)*height*3);
    while(decoder.output_scanline<decoder.output_height) {
        if(cancelled.load()) {jpeg_destroy_decompress(&decoder);throw std::runtime_error("Cancelled");}
        auto* row=rgb.data()+static_cast<size_t>(decoder.output_scanline)*width*3;
        jpeg_read_scanlines(&decoder,&row,1);
    }
    jpeg_finish_decompress(&decoder);jpeg_destroy_decompress(&decoder);
    if(profile!=JpegColorProfile::Srgb) {
        convertJpegRgbToSrgb(rgb.data(),static_cast<size_t>(width)*height,profile);
    }
}
void decodeJpegCropBuffer(
    const std::string& source,
    int orientation,
    const ViewportCrop& crop,
    const std::atomic<bool>& cancelled,
    std::vector<unsigned char>& cropRgb,
    int& rawCropW,
    int& rawCropH,
    int& dispW,
    int& dispH,
    int& cropDispW,
    int& cropDispH,
    double& actualU0,
    double& actualV0,
    double& actualU1,
    double& actualV1
) {
    auto input=std::unique_ptr<FILE,decltype(&fclose)>(fopen(source.c_str(),"rb"),fclose);
    if(!input) throw std::runtime_error("Cannot open photo");
    jpeg_decompress_struct decoder{};
    JpegError error{};
    decoder.err=jpeg_std_error(&error.base);
    error.base.error_exit=jpegFailure;
    if(setjmp(error.jump)) {jpeg_destroy_decompress(&decoder);throw std::runtime_error(error.message);}
    jpeg_create_decompress(&decoder);
    jpeg_stdio_src(&decoder,input.get());
    jpeg_save_markers(&decoder,JPEG_APP0+2,65535);
    jpeg_read_header(&decoder,TRUE);
    const JpegColorProfile profile=detectJpegColorProfile(decoder);
    if(decoder.image_width==0 || decoder.image_height==0 || static_cast<size_t>(decoder.image_width)*decoder.image_height>100000000) {
        jpeg_destroy_decompress(&decoder);throw std::runtime_error("Photo dimensions unsupported");
    }
    decoder.out_color_space=JCS_RGB;
    jpeg_start_decompress(&decoder);
    const int rawW=static_cast<int>(decoder.output_width);
    const int rawH=static_cast<int>(decoder.output_height);
    dispW=orientation>=5?rawH:rawW;
    dispH=orientation>=5?rawW:rawH;
    const int dx0=std::clamp(static_cast<int>(std::floor(crop.u0*dispW)),0,dispW-1);
    const int dx1=std::clamp(static_cast<int>(std::ceil(crop.u1*dispW))-1,dx0,dispW-1);
    const int dy0=std::clamp(static_cast<int>(std::floor(crop.v0*dispH)),0,dispH-1);
    const int dy1=std::clamp(static_cast<int>(std::ceil(crop.v1*dispH))-1,dy0,dispH-1);
    cropDispW=dx1-dx0+1;
    cropDispH=dy1-dy0+1;
    actualU0=static_cast<double>(dx0)/dispW;
    actualV0=static_cast<double>(dy0)/dispH;
    actualU1=static_cast<double>(dx1+1)/dispW;
    actualV1=static_cast<double>(dy1+1)/dispH;

    const auto [sxA, syA]=mapDisplayToRaw(dx0,dy0,rawW,rawH,orientation);
    const auto [sxB, syB]=mapDisplayToRaw(dx1,dy1,rawW,rawH,orientation);
    const int rawX0=std::min(sxA,sxB), rawX1=std::max(sxA,sxB);
    const int rawY0=std::min(syA,syB), rawY1=std::max(syA,syB);
    rawCropW=rawX1-rawX0+1;
    rawCropH=rawY1-rawY0+1;

    cropRgb.resize(static_cast<size_t>(rawCropW)*rawCropH*3);
    std::vector<unsigned char> scanRow(static_cast<size_t>(rawW)*3);
    while(static_cast<int>(decoder.output_scanline)<=rawY1 && decoder.output_scanline<decoder.output_height) {
        if(cancelled.load()) {jpeg_abort_decompress(&decoder);jpeg_destroy_decompress(&decoder);throw std::runtime_error("Cancelled");}
        const int curY=static_cast<int>(decoder.output_scanline);
        unsigned char* ptr=scanRow.data();
        jpeg_read_scanlines(&decoder,&ptr,1);
        if(curY>=rawY0 && curY<=rawY1) {
            std::memcpy(cropRgb.data()+static_cast<size_t>(curY-rawY0)*rawCropW*3,scanRow.data()+static_cast<size_t>(rawX0)*3,static_cast<size_t>(rawCropW)*3);
        }
    }
    jpeg_abort_decompress(&decoder);
    jpeg_destroy_decompress(&decoder);
    if(profile!=JpegColorProfile::Srgb) {
        convertJpegRgbToSrgb(cropRgb.data(),static_cast<size_t>(rawCropW)*rawCropH,profile);
    }
}
Pixel rawXyzToAnalysisSrgb(const Pixel& xyz) {
    static const Matrix3 xyzToSrgbLin{{
        { 3.240625477320053, -1.537207972210319, -0.498628598698248},
        {-0.968930714729319,  1.875756060885241,  0.041517523842954},
        { 0.055710120445511, -0.204021050598487,  1.056995942254388}
    }};
    const Pixel lin=applyHighlightRolloff(applyMatrix(xyzToSrgbLin,xyz),0.35);
    return {
        lin[0]<=0.0031308 ? 12.92*std::max(0.0,lin[0]) : 1.055*std::pow(std::min(1.0,lin[0]),1.0/2.4)-0.055,
        lin[1]<=0.0031308 ? 12.92*std::max(0.0,lin[1]) : 1.055*std::pow(std::min(1.0,lin[1]),1.0/2.4)-0.055,
        lin[2]<=0.0031308 ? 12.92*std::max(0.0,lin[2]) : 1.055*std::pow(std::min(1.0,lin[2]),1.0/2.4)-0.055
    };
}
std::vector<unsigned char> buildAnalysisRgb8(
    const unsigned char* rgbData, const unsigned short* xyzData, bool isJpeg,
    int width, int height, int displayWidth, int displayHeight, int orientation,
    double linearScale, int& outAw, int& outAh
) {
    const int maxDim=std::max(displayWidth,displayHeight);
    const double s=maxDim>320 ? 320.0/static_cast<double>(maxDim) : 1.0;
    outAw=std::max(8,static_cast<int>(std::round(displayWidth*s)));
    outAh=std::max(8,static_cast<int>(std::round(displayHeight*s)));
    std::vector<unsigned char> buf(static_cast<size_t>(outAw)*outAh*3);
    for(int y=0;y<outAh;++y) {
        for(int x=0;x<outAw;++x) {
            const size_t dstOff=(static_cast<size_t>(y)*outAw+x)*3;
            if(isJpeg) {
                sampleAreaRgb8(rgbData,x,y,width,height,displayWidth,displayHeight,outAw,outAh,orientation,buf.data()+dstOff);
            } else {
                unsigned short sampled[3];
                sampleAreaXyz16(xyzData,x,y,width,height,displayWidth,displayHeight,outAw,outAh,orientation,sampled);
                const Pixel xyz{
                    sampled[0]/65535.0*linearScale,
                    sampled[1]/65535.0*linearScale,
                    sampled[2]/65535.0*linearScale
                };
                const Pixel analysisSrgb=rawXyzToAnalysisSrgb(xyz);
                for(int c=0;c<3;++c) buf[dstOff+c]=static_cast<unsigned char>(std::clamp(std::lround(analysisSrgb[c]*255.0),0L,255L));
            }
        }
    }
    return buf;
}
std::shared_ptr<const SceneAnalysisBundle> loadOrComputeSceneAnalysis(
    const std::string& source,
    const FileIdentity& fileId,
    int orientation,
    const unsigned char* rgbData,
    const unsigned short* xyzData,
    bool jpeg,
    int width,
    int height,
    int displayWidth,
    int displayHeight,
    int effectiveOrient,
    double linearScale,
    const std::atomic<bool>& cancelled
) {
    const SceneCacheKey skey{fileId, orientation};
    if(auto cached=findSceneAnalysis(skey)) return cached;
    int aw=0, ah=0;
    std::vector<unsigned char> analysisRgb;
    if(rgbData || xyzData) {
        analysisRgb=buildAnalysisRgb8(rgbData,xyzData,jpeg,width,height,displayWidth,displayHeight,effectiveOrient,linearScale,aw,ah);
    } else {
        std::vector<unsigned char> tmpRgb;
        RawImage tmpRaw;
        int w=0, h=0;
        if(jpeg) {
            decodeJpegBuffer(source,320,true,cancelled,tmpRgb,w,h);
        } else {
            tmpRaw=decodeRaw(source,0.0,0.0,&cancelled,true,true);
            w=tmpRaw.pixels->width; h=tmpRaw.pixels->height;
        }
        checkCancel(cancelled);
        const int effOr=jpeg?orientation:1;
        const int dw=effOr>=5?h:w, dh=effOr>=5?w:h;
        const auto* rXyz=tmpRaw.pixels?reinterpret_cast<const unsigned short*>(tmpRaw.pixels->data):nullptr;
        analysisRgb=buildAnalysisRgb8(tmpRgb.data(),rXyz,jpeg,w,h,dw,dh,effOr,jpeg?1.0:tmpRaw.linearScale,aw,ah);
    }
    auto computed=std::make_shared<SceneAnalysisBundle>(analyzeSceneRgb8(analysisRgb.data(),aw,ah));
    storeSceneAnalysis(skey,computed);
    return computed;
}

std::shared_ptr<const PreviewImage> loadOrCachePreviewFrame(
    const std::string& source,
    const FileIdentity& fileId,
    bool jpeg,
    int maximumEdge,
    int orientationParam,
    double temperature,
    double tint,
    bool draft,
    bool v2,
    int workerCount,
    const std::atomic<bool>& cancelled
) {
    const PreviewKey key{fileId,maximumEdge,orientationParam,v2?0.0:temperature,v2?0.0:tint,draft,v2 && !jpeg};
    if(auto cached=findPreview(key)) return cached;
    RawImage raw;
    std::vector<unsigned char> rgb;
    int width=0, height=0, rawFullW=0, rawFullH=0;
    if(jpeg) {
        decodeJpegBuffer(source,maximumEdge,draft,cancelled,rgb,width,height,&rawFullW,&rawFullH);
    } else {
        raw=decodeRaw(source,v2?0.0:temperature,v2?0.0:tint,&cancelled,draft,v2);
        width=raw.pixels->width; height=raw.pixels->height;
        rawFullW=draft?width*2:width; rawFullH=draft?height*2:height;
    }
    checkCancel(cancelled);
    const int orient=jpeg?orientationParam:1;
    const int displayWidth=orient>=5?height:width;
    const int displayHeight=orient>=5?width:height;
    const double scale=maximumEdge>0?std::min(1.0,static_cast<double>(maximumEdge)/std::max(displayWidth,displayHeight)):1.0;
    const int outWidth=std::max(1,static_cast<int>(displayWidth*scale));
    const int outHeight=std::max(1,static_cast<int>(displayHeight*scale));
    auto frame=std::make_shared<PreviewImage>();
    frame->width=outWidth; frame->height=outHeight;
    frame->fullWidth=orient>=5?rawFullH:rawFullW;
    frame->fullHeight=orient>=5?rawFullW:rawFullH;
    frame->jpeg=jpeg;
    frame->model=raw.model; frame->timestamp=raw.timestamp;
    frame->asShotWhite=raw.asShotWhite;
    frame->linearScale=raw.linearScale;
    const size_t values=static_cast<size_t>(outWidth)*outHeight*3;
    if(jpeg) frame->rgb.resize(values); else frame->xyz.resize(values);
    const auto* rawXyz=raw.pixels?reinterpret_cast<const unsigned short*>(raw.pixels->data):nullptr;
    auto sampleRows=[&](int first,int last) {
        downsampleRowsSeparable(rgb.data(),rawXyz,jpeg,width,height,displayWidth,displayHeight,outWidth,outHeight,orient,first,last,frame->rgb.data(),frame->xyz.data(),cancelled);
    };
    if(workerCount==1) {
        sampleRows(0,outHeight);
    } else {
        std::vector<std::future<void>> tasks;
        for(int i=0;i<workerCount;++i) {
            const int begin=outHeight*i/workerCount;
            const int end=outHeight*(i+1)/workerCount;
            tasks.push_back(std::async(std::launch::async,sampleRows,begin,end));
        }
        for(auto& task:tasks) task.get();
    }
    checkCancel(cancelled);
    if(!(identifyFile(source)==key.source)) throw std::runtime_error("Photo changed while decoding");
    storePreview(key,frame);
    return frame;
}

std::shared_ptr<const TileImage> loadOrCacheTileImage(
    const std::string& source,
    const FileIdentity& fileId,
    bool jpeg,
    int orientationParam,
    bool v2,
    double temperature,
    double tint,
    const ViewportCrop& crop,
    int workerCount,
    const std::atomic<bool>& cancelled
) {
    if(!(crop.u0>=0.0 && crop.u1<=1.0 && crop.u0<crop.u1 && crop.v0>=0.0 && crop.v1<=1.0 && crop.v0<crop.v1)) {
        throw std::invalid_argument("Invalid viewport crop");
    }
    const int maxTileEdge=std::clamp(crop.maxTileEdge,64,2048);
    const double keyTemp=v2?0.0:temperature;
    const double keyTint=v2?0.0:tint;
    const TileCacheKey tkey{
        fileId, orientationParam, v2 && !jpeg, keyTemp, keyTint,
        static_cast<int>(std::lround(crop.u0*1000.0)),
        static_cast<int>(std::lround(crop.v0*1000.0)),
        static_cast<int>(std::lround(crop.u1*1000.0)),
        static_cast<int>(std::lround(crop.v1*1000.0)),
        maxTileEdge
    };
    if(auto cached=findTile(tkey)) return cached;

    auto tile=std::make_shared<TileImage>();
    tile->jpeg=jpeg;
    if(jpeg) {
        std::vector<unsigned char> cropRgb;
        int rawCropW=0, rawCropH=0, dispW=0, dispH=0, cropDispW=0, cropDispH=0;
        double aU0=0, aV0=0, aU1=1, aV1=1;
        decodeJpegCropBuffer(source,orientationParam,crop,cancelled,cropRgb,rawCropW,rawCropH,dispW,dispH,cropDispW,cropDispH,aU0,aV0,aU1,aV1);
        const double tileScale=std::min(1.0,static_cast<double>(maxTileEdge)/std::max(cropDispW,cropDispH));
        const int tileW=std::max(1,static_cast<int>(std::lround(cropDispW*tileScale)));
        const int tileH=std::max(1,static_cast<int>(std::lround(cropDispH*tileScale)));
        tile->width=tileW; tile->height=tileH;
        tile->fullWidth=dispW; tile->fullHeight=dispH;
        tile->actualU0=aU0; tile->actualV0=aV0; tile->actualU1=aU1; tile->actualV1=aV1;
        tile->rgb.resize(static_cast<size_t>(tileW)*tileH*3);
        auto sampleRows=[&](int first,int last) {
            downsampleRowsSeparable(cropRgb.data(),nullptr,true,rawCropW,rawCropH,cropDispW,cropDispH,tileW,tileH,orientationParam,first,last,tile->rgb.data(),nullptr,cancelled);
        };
        if(workerCount==1) {
            sampleRows(0,tileH);
        } else {
            std::vector<std::future<void>> tasks;
            for(int i=0;i<workerCount;++i) {
                tasks.push_back(std::async(std::launch::async,sampleRows,tileH*i/workerCount,tileH*(i+1)/workerCount));
            }
            for(auto& t:tasks) t.get();
        }
    } else {
        RawImage raw=decodeRaw(source,keyTemp,keyTint,&cancelled,false,v2);
        checkCancel(cancelled);
        const int dispW=raw.pixels->width, dispH=raw.pixels->height;
        const int dx0=std::clamp(static_cast<int>(std::floor(crop.u0*dispW)),0,dispW-1);
        const int dx1=std::clamp(static_cast<int>(std::ceil(crop.u1*dispW))-1,dx0,dispW-1);
        const int dy0=std::clamp(static_cast<int>(std::floor(crop.v0*dispH)),0,dispH-1);
        const int dy1=std::clamp(static_cast<int>(std::ceil(crop.v1*dispH))-1,dy0,dispH-1);
        const int cropDispW=dx1-dx0+1, cropDispH=dy1-dy0+1;
        const double tileScale=std::min(1.0,static_cast<double>(maxTileEdge)/std::max(cropDispW,cropDispH));
        const int tileW=std::max(1,static_cast<int>(std::lround(cropDispW*tileScale)));
        const int tileH=std::max(1,static_cast<int>(std::lround(cropDispH*tileScale)));
        std::vector<unsigned short> cropXyz(static_cast<size_t>(cropDispW)*cropDispH*3);
        const auto* rawData=reinterpret_cast<const unsigned short*>(raw.pixels->data);
        for(int y=0;y<cropDispH;++y) {
            std::memcpy(cropXyz.data()+static_cast<size_t>(y)*cropDispW*3,
                rawData+(static_cast<size_t>(dy0+y)*dispW+dx0)*3,
                static_cast<size_t>(cropDispW)*3*sizeof(unsigned short));
        }
        raw.pixels.reset();
        tile->width=tileW; tile->height=tileH;
        tile->fullWidth=dispW; tile->fullHeight=dispH;
        tile->actualU0=static_cast<double>(dx0)/dispW;
        tile->actualV0=static_cast<double>(dy0)/dispH;
        tile->actualU1=static_cast<double>(dx1+1)/dispW;
        tile->actualV1=static_cast<double>(dy1+1)/dispH;
        tile->asShotWhite=raw.asShotWhite;
        tile->linearScale=raw.linearScale;
        tile->xyz.resize(static_cast<size_t>(tileW)*tileH*3);
        auto sampleRows=[&](int first,int last) {
            downsampleRowsSeparable(nullptr,cropXyz.data(),false,cropDispW,cropDispH,cropDispW,cropDispH,tileW,tileH,1,first,last,nullptr,tile->xyz.data(),cancelled);
        };
        if(workerCount==1) {
            sampleRows(0,tileH);
        } else {
            std::vector<std::future<void>> tasks;
            for(int i=0;i<workerCount;++i) {
                tasks.push_back(std::async(std::launch::async,sampleRows,tileH*i/workerCount,tileH*(i+1)/workerCount));
            }
            for(auto& t:tasks) t.get();
        }
    }
    checkCancel(cancelled);
    storeTile(tkey,tile);
    return tile;
}

GuidedField buildPostLutGuidedField(
    const unsigned char* rgbData,
    const unsigned short* xyzData,
    bool jpeg,
    int srcRawW,
    int srcRawH,
    int srcW,
    int srcH,
    int srcOrient,
    int outWidth,
    int outHeight,
    double linearScale,
    bool applyBradfordWb,
    const Matrix3& wbMatrix,
    const Cube& cube,
    const ImageParameters& p,
    const BakedColorLut* preGuidedBaked
) {
    const int maxG=std::max(outWidth,outHeight);
    const double gScale=maxG>512 ? 512.0/static_cast<double>(maxG) : 1.0;
    const int gw=std::max(8,static_cast<int>(std::round(outWidth*gScale)));
    const int gh=std::max(8,static_cast<int>(std::round(outHeight*gScale)));
    std::vector<float> lumaBuf(static_cast<size_t>(gw)*gh);
    for(int gy=0;gy<gh;++gy) {
        for(int gx=0;gx<gw;++gx) {
            Pixel postLut;
            if(jpeg) {
                unsigned char sampled[3];
                sampleAreaRgb8(rgbData,gx,gy,srcRawW,srcRawH,srcW,srcH,gw,gh,srcOrient,sampled);
                if(preGuidedBaked && !preGuidedBaked->empty()) {
                    postLut=preGuidedBaked->applyRgb8(sampled[0],sampled[1],sampled[2]);
                } else {
                    Pixel xyz=decodeSrgb8(sampled[0],sampled[1],sampled[2]);
                    if(applyBradfordWb) xyz=applyMatrix(wbMatrix,xyz);
                    postLut=renderV2(xyz,cube,p.input,p.output,p.strength,p.ev,p.gamutCompression,p.highlightRolloff);
                }
            } else {
                unsigned short sampled[3];
                sampleAreaXyz16(xyzData,gx,gy,srcRawW,srcRawH,srcW,srcH,gw,gh,srcOrient,sampled);
                if(preGuidedBaked && !preGuidedBaked->empty()) {
                    postLut=preGuidedBaked->applyRaw16(sampled[0],sampled[1],sampled[2]);
                } else {
                    Pixel xyz{sampled[0]/65535.0*linearScale,sampled[1]/65535.0*linearScale,sampled[2]/65535.0*linearScale};
                    if(applyBradfordWb) xyz=applyMatrix(wbMatrix,xyz);
                    postLut=renderV2(xyz,cube,p.input,p.output,p.strength,p.ev,p.gamutCompression,p.highlightRolloff);
                }
            }
            const double l=0.2126*std::clamp(postLut[0],0.0,1.0)+0.7152*std::clamp(postLut[1],0.0,1.0)+0.0722*std::clamp(postLut[2],0.0,1.0);
            lumaBuf[static_cast<size_t>(gy)*gw+gx]=static_cast<float>(l);
        }
    }
    const int gRadius=std::max(3,std::max(gw,gh)/40);
    return buildGuidedField(lumaBuf.data(),gw,gh,gRadius,0.015f);
}

void validateStageBParams(const ImageParameters& p) {
    adjustTone({0,0,0},p.contrast,p.saturation,p.vibrance,p.colorDensity,p.version);
    if(p.version==PipelineVersion::V2) {
        if(!std::isfinite(p.highlightRolloff)||p.highlightRolloff<0||p.highlightRolloff>1||
           !std::isfinite(p.gamutCompression)||p.gamutCompression<0||p.gamutCompression>1||
           !std::isfinite(p.highlights)||p.highlights<-1||p.highlights>1||
           !std::isfinite(p.shadows)||p.shadows<-1||p.shadows>1)
            throw std::invalid_argument("Invalid Stage B parameters");
        applyMemoryHsl({0.5,0.5,0.5},p.hsl);
        validateFilmEffects(p.film);
    }
}

OpticalGlowField buildImageOpticalGlowField(
    const unsigned char* rgbData,
    const unsigned short* xyzData,
    bool jpeg,
    int srcRawW,
    int srcRawH,
    int srcW,
    int srcH,
    int srcOrient,
    int outWidth,
    int outHeight,
    double linearScale,
    bool applyBradfordWb,
    const Matrix3& wbMatrix,
    const Cube& cube,
    const ImageParameters& p,
    const BakedColorLut* globalBaked,
    const BakedColorLut* preGuidedBaked,
    const BakedColorLut* postGuidedBaked,
    const GuidedField& guidedField,
    bool needGuided,
    bool needPostTone,
    const std::vector<PreparedMaskLayer>& preparedMasks,
    const SceneAnalysisBundle* sceneBundle,
    const std::atomic<bool>& cancelled
) {
    if (!p.film.hasGlowPass()) return OpticalGlowField{};
    const int maxDim = std::max(outWidth, outHeight);
    const double gScale = maxDim > 512 ? 512.0 / static_cast<double>(maxDim) : 1.0;
    const int gw = std::max(8, static_cast<int>(std::round(outWidth * gScale)));
    const int gh = std::max(8, static_cast<int>(std::round(outHeight * gScale)));
    std::vector<float> gradedSrgb(static_cast<size_t>(gw) * gh * 3, 0.0f);
    const size_t activeMaskCount = std::min<size_t>(p.masks.size(), 8);
    const bool needAutoMasks = sceneBundle != nullptr;

    for (int gy = 0; gy < gh; ++gy) {
        if ((gy & 15) == 0) checkCancel(cancelled);
        const double vCoord = gh > 1 ? static_cast<double>(gy) / (gh - 1) : 0.5;
        for (int gx = 0; gx < gw; ++gx) {
            const double uCoord = gw > 1 ? static_cast<double>(gx) / (gw - 1) : 0.5;
            unsigned char rgb8[3]{0, 0, 0};
            unsigned short raw16[3]{0, 0, 0};
            if (jpeg) {
                sampleAreaRgb8(rgbData, gx, gy, srcRawW, srcRawH, srcW, srcH, gw, gh, srcOrient, rgb8);
            } else {
                sampleAreaXyz16(xyzData, gx, gy, srcRawW, srcRawH, srcW, srcH, gw, gh, srcOrient, raw16);
            }

            Pixel pixel;
            double cachedBaseLuma = 0.0;
            bool hasCachedBaseLuma = false;
            if (globalBaked && !globalBaked->empty() && !needGuided) {
                pixel = jpeg ? globalBaked->applyRgb8(rgb8[0], rgb8[1], rgb8[2]) : globalBaked->applyRaw16(raw16[0], raw16[1], raw16[2]);
            } else if (preGuidedBaked && !preGuidedBaked->empty() && needGuided) {
                pixel = jpeg ? preGuidedBaked->applyRgb8(rgb8[0], rgb8[1], rgb8[2]) : preGuidedBaked->applyRaw16(raw16[0], raw16[1], raw16[2]);
                const float pixelLuma = static_cast<float>(std::clamp(0.2126 * pixel[0] + 0.7152 * pixel[1] + 0.0722 * pixel[2], 0.0, 1.0));
                const double baseLuma = static_cast<double>(sampleGuidedValue(guidedField, uCoord, vCoord, pixelLuma));
                cachedBaseLuma = baseLuma;
                hasCachedBaseLuma = true;
                if (std::abs(p.highlights) > 1e-6 || std::abs(p.shadows) > 1e-6) {
                    pixel = applyLocalHighlightsShadows(pixel, baseLuma, p.highlights, p.shadows);
                }
                if (needPostTone && postGuidedBaked && !postGuidedBaked->empty()) {
                    pixel = postGuidedBaked->applyUnitFloat(static_cast<float>(pixel[0]), static_cast<float>(pixel[1]), static_cast<float>(pixel[2]));
                }
            } else {
                Pixel xyz = jpeg
                    ? decodeSrgb8(rgb8[0], rgb8[1], rgb8[2])
                    : Pixel{raw16[0] / 65535.0 * linearScale, raw16[1] / 65535.0 * linearScale, raw16[2] / 65535.0 * linearScale};
                if (applyBradfordWb) xyz = applyMatrix(wbMatrix, xyz);
                pixel = renderV2(xyz, cube, p.input, p.output, p.strength, p.ev, p.gamutCompression, p.highlightRolloff);
                const float pixelLuma = static_cast<float>(std::clamp(0.2126 * pixel[0] + 0.7152 * pixel[1] + 0.0722 * pixel[2], 0.0, 1.0));
                const double baseLuma = needGuided ? static_cast<double>(sampleGuidedValue(guidedField, uCoord, vCoord, pixelLuma)) : static_cast<double>(pixelLuma);
                cachedBaseLuma = baseLuma;
                hasCachedBaseLuma = needGuided;
                if (std::abs(p.highlights) > 1e-6 || std::abs(p.shadows) > 1e-6) {
                    pixel = applyLocalHighlightsShadows(pixel, baseLuma, p.highlights, p.shadows);
                }
                if (needPostTone) {
                    pixel = adjustTone(pixel, p.contrast, p.saturation, p.vibrance, p.colorDensity, PipelineVersion::V2);
                    if (!p.hsl.isNeutral()) pixel = applyMemoryHsl(pixel, p.hsl);
                }
            }

            if (activeMaskCount > 0) {
                const double baseLuma = hasCachedBaseLuma
                    ? cachedBaseLuma
                    : std::clamp(0.2126 * pixel[0] + 0.7152 * pixel[1] + 0.0722 * pixel[2], 0.0, 1.0);
                Pixel origGuide{0.0, 0.0, 0.0};
                if (needAutoMasks) {
                    if (jpeg) origGuide = {rgb8[0] / 255.0, rgb8[1] / 255.0, rgb8[2] / 255.0};
                    else origGuide = rawXyzToAnalysisSrgb({raw16[0] / 65535.0 * linearScale, raw16[1] / 65535.0 * linearScale, raw16[2] / 65535.0 * linearScale});
                }
                for (size_t mi = 0; mi < activeMaskCount && mi < preparedMasks.size(); ++mi) {
                    if (!preparedMasks[mi].active) continue;
                    const auto& m = p.masks[mi];
                    float w = 0.0f;
                    if (m.isAuto()) {
                        const int kIdx = static_cast<int>(m.kind);
                        if (sceneBundle && kIdx >= 0 && kIdx < 6) {
                            w = sampleMaskColorGuided(sceneBundle->autoMasks[kIdx], uCoord, vCoord,
                                static_cast<float>(origGuide[0]), static_cast<float>(origGuide[1]), static_cast<float>(origGuide[2]), m.feather);
                        }
                    } else {
                        w = evaluateGeometricMask(m, uCoord, vCoord);
                    }
                    if (m.inverted) w = 1.0f - w;
                    pixel = applyPreparedMaskLayer(pixel, baseLuma, w, preparedMasks[mi]);
                }
            }

            const size_t off = (static_cast<size_t>(gy) * gw + gx) * 3;
            gradedSrgb[off + 0] = static_cast<float>(std::clamp(pixel[0], 0.0, 1.0));
            gradedSrgb[off + 1] = static_cast<float>(std::clamp(pixel[1], 0.0, 1.0));
            gradedSrgb[off + 2] = static_cast<float>(std::clamp(pixel[2], 0.0, 1.0));
        }
    }

    return buildOpticalGlowField(gradedSrgb, gw, gh, p.film, cancelled);
}
}
uint16_t floatToHalf(float value) {
    if(std::isnan(value)) return 0;
    value=std::clamp(value,-65504.0f,65504.0f);
    uint32_t bits=0;
    std::memcpy(&bits,&value,sizeof(bits));
    const uint32_t sign=(bits>>16)&0x8000u;
    int exp=static_cast<int>((bits>>23)&0xffu)-127;
    uint32_t mant=bits&0x7fffffu;
    if(exp>15) return static_cast<uint16_t>(sign|0x7bffu);
    if(exp>=-14) {
        mant+=0x00001000u;
        if(mant&0x00800000u) {
            mant=0;
            ++exp;
            if(exp>15) return static_cast<uint16_t>(sign|0x7bffu);
        }
        return static_cast<uint16_t>(sign|(static_cast<uint32_t>(exp+15)<<10)|(mant>>13));
    }
    if(exp>=-25) {
        const uint32_t shift=static_cast<uint32_t>(-1-exp);
        const uint32_t fullMant=0x00800000u|mant;
        const uint32_t roundBit=1u<<(shift-1);
        const uint32_t rounded=(fullMant+(roundBit-1)+((fullMant>>shift)&1u))>>shift;
        return static_cast<uint16_t>(sign|rounded);
    }
    return static_cast<uint16_t>(sign);
}

static void renderImage(const std::string& source,const std::string& lut,const std::string& destination,const std::string& profile,const ImageParameters& p,const std::atomic<bool>& cancelled,PreviewPixels* preview) {
    checkCancel(cancelled);
    if(p.maximumEdge<0 || p.orientation<1 || p.orientation>8) throw std::invalid_argument("Invalid dimensions or orientation");
    if(p.jpegQuality<1 || p.jpegQuality>100) throw std::invalid_argument("Invalid JPEG quality");
    if(!std::isfinite(p.temperature) || !std::isfinite(p.tint) || (p.temperature!=0 && (p.temperature<2000 || p.temperature>10000)) || std::abs(p.tint)>100)
        throw std::invalid_argument("Invalid white balance");
    validateStageBParams(p);
    const bool v2=(p.version==PipelineVersion::V2);
    const auto cube=cachedCube(lut);
    const bool jpeg=isJpegFile(source);
    if(jpeg && p.input!=Space::Srgb) throw std::invalid_argument("JPEG requires sRGB LUT input");
    const FileIdentity fileId=identifyFile(source);
    const int workerCount=std::clamp(p.workers,1,static_cast<int>(std::max(1u,std::min(4u,std::thread::hardware_concurrency()))));

    std::shared_ptr<const PreviewImage> prepared;
    RawImage raw;
    std::vector<unsigned char> rgb;
    int width=0,height=0;
    if(p.maximumEdge>0) {
        prepared=loadOrCachePreviewFrame(source,fileId,jpeg,p.maximumEdge,p.orientation,p.temperature,p.tint,p.draft,v2,workerCount,cancelled);
        width=prepared->width; height=prepared->height;
        raw.model=prepared->model; raw.timestamp=prepared->timestamp;
        raw.asShotWhite=prepared->asShotWhite; raw.linearScale=prepared->linearScale;
    } else if(jpeg) {
        decodeJpegBuffer(source,p.maximumEdge,p.draft,cancelled,rgb,width,height);
    } else {
        raw=decodeRaw(source,v2?0.0:p.temperature,v2?0.0:p.tint,&cancelled,p.draft,v2);
        width=raw.pixels->width;height=raw.pixels->height;
    }
    checkCancel(cancelled);
    const int orientation=prepared?1:(jpeg?p.orientation:1);
    const int displayWidth=orientation>=5?height:width;
    const int displayHeight=orientation>=5?width:height;
    const double scale=p.maximumEdge>0?std::min(1.0,static_cast<double>(p.maximumEdge)/std::max(displayWidth,displayHeight)):1.0;
    const int outWidth=std::max(1,static_cast<int>(displayWidth*scale)),outHeight=std::max(1,static_cast<int>(displayHeight*scale));
    const auto* rgbData=prepared?prepared->rgb.data():rgb.data();
    const auto* xyzData=prepared?prepared->xyz.data():(raw.pixels?reinterpret_cast<const unsigned short*>(raw.pixels->data):nullptr);
    const double linearScale=prepared?prepared->linearScale:(jpeg?1.0:raw.linearScale);
    const bool applyBradfordWb=v2 && p.temperature!=0.0;
    const Matrix3 wbMatrix=applyBradfordWb
        ? bradfordAdaptation(whitePointForTemperature(p.temperature,p.tint),jpeg?jpegReferenceWhite():raw.asShotWhite)
        : Matrix3{{{1,0,0},{0,1,0},{0,0,1}}};

    const size_t activeMaskCount=v2 ? std::min<size_t>(p.masks.size(),8) : 0;
    const int effectiveOverlayIdx=(v2 && preview!=nullptr && p.overlayMaskIndex>=0 && static_cast<size_t>(p.overlayMaskIndex)<activeMaskCount) ? p.overlayMaskIndex : -1;
    bool needGuided=v2 && (std::abs(p.highlights)>1e-6 || std::abs(p.shadows)>1e-6);
    bool needAutoMasks=false;
    for(size_t mi=0;mi<activeMaskCount;++mi) {
        const auto& m=p.masks[mi];
        if((m.enabled && (std::abs(m.highlights)>1e-6 || std::abs(m.shadows)>1e-6)) && !m.isNeutral()) needGuided=true;
        if(m.isAuto() && ((m.enabled && !m.isNeutral()) || static_cast<int>(mi)==effectiveOverlayIdx)) needAutoMasks=true;
    }

    // Stage C1: pre-bake point-wise color pipeline into a single tetrahedral 3D LUT on large images/exports.
    const size_t totalPixels=static_cast<size_t>(outWidth)*static_cast<size_t>(outHeight);
    const bool useBaked=v2 && p.enableBakedLut && totalPixels>=262144;
    const int bakedSize=totalPixels>=8000000 ? 65 : (totalPixels>=500000 ? 49 : 33);
    const bool needPostTone=v2 && (
        std::abs(p.contrast-1.0)>1e-9 || std::abs(p.saturation-1.0)>1e-9 ||
        std::abs(p.vibrance)>1e-9 || std::abs(p.colorDensity)>1e-9 || !p.hsl.isNeutral());
    BakedColorLut globalBaked, preGuidedBaked, postGuidedBaked;
    if(useBaked) {
        // The LUT retains its transform for edge refinement. Capture all
        // block-local values by value, including the pre-tone transform.
        auto preTone=[&,jpeg,applyBradfordWb,wbMatrix](Pixel in) -> Pixel {
            Pixel xyz=jpeg ? decode(in,Space::Srgb) : in;
            if(applyBradfordWb) xyz=applyMatrix(wbMatrix,xyz);
            return renderV2(xyz,*cube,p.input,p.output,p.strength,p.ev,p.gamutCompression,p.highlightRolloff);
        };
        const double rawScale=jpeg ? 0. : linearScale;
        if(!needGuided) {
            globalBaked=BakedColorLut::bake(bakedSize,rawScale,[&,preTone,needPostTone](const Pixel& in) {
                Pixel px=preTone(in);
                if(needPostTone) {
                    px=adjustTone(px,p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V2);
                    if(!p.hsl.isNeutral()) px=applyMemoryHsl(px,p.hsl);
                }
                return px;
            },workerCount,cancelled);
        } else {
            preGuidedBaked=BakedColorLut::bake(bakedSize,rawScale,preTone,workerCount,cancelled);
            if(needPostTone) {
                const int postSize=totalPixels>=8000000 ? 49 : 33;
                postGuidedBaked=BakedColorLut::bake(postSize,0.,[&](const Pixel& srgbIn) {
                    Pixel px=adjustTone(srgbIn,p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V2);
                    if(!p.hsl.isNeutral()) px=applyMemoryHsl(px,p.hsl);
                    return px;
                },workerCount,cancelled);
            }
        }
    }

    GuidedField guidedField;
    if(needGuided) {
        const int srcW=prepared?outWidth:displayWidth;
        const int srcH=prepared?outHeight:displayHeight;
        const int srcRawW=prepared?outWidth:width;
        const int srcRawH=prepared?outHeight:height;
        const int srcOrient=prepared?1:orientation;
        guidedField=buildPostLutGuidedField(
            rgbData,xyzData,jpeg,srcRawW,srcRawH,srcW,srcH,srcOrient,
            outWidth,outHeight,linearScale,applyBradfordWb,wbMatrix,*cube,p,
            useBaked?&preGuidedBaked:nullptr);
    }

    std::shared_ptr<const SceneAnalysisBundle> sceneBundle;
    if(needAutoMasks) {
        sceneBundle=prepared
            ? loadOrComputeSceneAnalysis(source,fileId,p.orientation,rgbData,xyzData,jpeg,outWidth,outHeight,outWidth,outHeight,1,linearScale,cancelled)
            : loadOrComputeSceneAnalysis(source,fileId,p.orientation,rgbData,xyzData,jpeg,width,height,displayWidth,displayHeight,orientation,linearScale,cancelled);
    }

    const int tileRows=128;
    std::vector<PreparedMaskLayer> preparedMasks;
    preparedMasks.reserve(activeMaskCount);
    for(size_t mi=0;mi<activeMaskCount;++mi) preparedMasks.push_back(prepareMaskLayer(p.masks[mi]));

    OpticalGlowField opticalGlow;
    if(v2 && p.film.hasGlowPass()) {
        const int srcW=prepared?outWidth:displayWidth;
        const int srcH=prepared?outHeight:displayHeight;
        const int srcRawW=prepared?outWidth:width;
        const int srcRawH=prepared?outHeight:height;
        const int srcOrient=prepared?1:orientation;
        opticalGlow=buildImageOpticalGlowField(
            rgbData,xyzData,jpeg,srcRawW,srcRawH,srcW,srcH,srcOrient,
            outWidth,outHeight,linearScale,applyBradfordWb,wbMatrix,*cube,p,
            useBaked?&globalBaked:nullptr,useBaked?&preGuidedBaked:nullptr,useBaked?&postGuidedBaked:nullptr,
            guidedField,needGuided,needPostTone,preparedMasks,sceneBundle.get(),cancelled);
    }
    const double fullAspect=static_cast<double>(outWidth)/std::max(1,outHeight);
    std::vector<unsigned char> tile(static_cast<size_t>(outWidth)*std::min(tileRows,outHeight)*3);
    const bool directFullRes=!prepared && outWidth>=displayWidth && outHeight>=displayHeight;
    // JPEG neighbours often share exactly the same 24-bit input. Keep only
    // the point transform, before all spatial adjustments, in a worker-private
    // direct-mapped cache. No reuse across renders or parameter changes.
    struct RgbEntry { unsigned key=0; Pixel color{}; };
    constexpr int rgbCacheBits=12;
    std::vector<std::vector<RgbEntry>> rgbCaches;
    if (jpeg && useBaked) {
        rgbCaches.resize(workerCount);
        for (auto& cache:rgbCaches) cache.resize(1u<<rgbCacheBits);
    }
    auto colorRows=[&](int first,int last,int tileStart,int worker) {
        auto lookupRgb=[&](const BakedColorLut& table,const unsigned char* rgb) {
            const unsigned key=1u+((unsigned(rgb[0])<<16) | (unsigned(rgb[1])<<8) | rgb[2]);
            auto& entry=rgbCaches[worker][(key*2654435761u)>>(32-rgbCacheBits)];
            if(entry.key!=key) {
                entry.color=table.applyRgb8(rgb[0],rgb[1],rgb[2]);
                entry.key=key;
            }
            return entry.color;
        };
        for(int y=first;y<last;++y) {
            checkCancel(cancelled);
            auto* row=tile.data()+static_cast<size_t>(y-tileStart)*outWidth*3;
            const double vCoord=outHeight>1 ? static_cast<double>(y)/(outHeight-1) : 0.5;
            const double vCenter=(static_cast<double>(y)+0.5)/std::max(1,outHeight);
            for(int x=0;x<outWidth;++x) {
                unsigned char rgb8[3]{0,0,0};
                unsigned short raw16[3]{0,0,0};
                if(prepared) {
                    const size_t offset=(static_cast<size_t>(y)*outWidth+x)*3;
                    if(jpeg) std::copy_n(rgbData+offset,3,rgb8);
                    else std::copy_n(xyzData+offset,3,raw16);
                } else if(directFullRes) {
                    const size_t off=orientedOffset(x,y,width,height,orientation);
                    if(jpeg) std::copy_n(rgbData+off,3,rgb8);
                    else std::copy_n(xyzData+off,3,raw16);
                } else if(jpeg) {
                    sampleAreaRgb8(rgbData,x,y,width,height,displayWidth,displayHeight,outWidth,outHeight,orientation,rgb8);
                } else {
                    sampleAreaXyz16(xyzData,x,y,width,height,displayWidth,displayHeight,outWidth,outHeight,orientation,raw16);
                }

                Pixel pixel;
                if(!v2) {
                    const Pixel xyz=jpeg
                        ? decodeSrgb8(rgb8[0],rgb8[1],rgb8[2])
                        : Pixel{raw16[0]/65535.0*linearScale,raw16[1]/65535.0*linearScale,raw16[2]/65535.0*linearScale};
                    pixel=adjustTone(render(xyz,*cube,p.input,p.output,p.strength,p.ev),p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V1);
                } else {
                    const double uCoord=outWidth>1 ? static_cast<double>(x)/(outWidth-1) : 0.5;
                    double cachedBaseLuma=0.0;
                    bool hasCachedBaseLuma=false;
                    if(useBaked && !needGuided) {
                        pixel=jpeg ? lookupRgb(globalBaked,rgb8) : globalBaked.applyRaw16(raw16[0],raw16[1],raw16[2]);
                    } else if(useBaked && needGuided) {
                        pixel=jpeg ? lookupRgb(preGuidedBaked,rgb8) : preGuidedBaked.applyRaw16(raw16[0],raw16[1],raw16[2]);
                        const float pixelLuma=static_cast<float>(std::clamp(0.2126*pixel[0]+0.7152*pixel[1]+0.0722*pixel[2],0.0,1.0));
                        const double baseLuma=static_cast<double>(sampleGuidedValue(guidedField,uCoord,vCoord,pixelLuma));
                        cachedBaseLuma=baseLuma;
                        hasCachedBaseLuma=true;
                        if(std::abs(p.highlights)>1e-6 || std::abs(p.shadows)>1e-6) {
                            pixel=applyLocalHighlightsShadows(pixel,baseLuma,p.highlights,p.shadows);
                        }
                        if(needPostTone) {
                            pixel=postGuidedBaked.applyUnitFloat(static_cast<float>(pixel[0]),static_cast<float>(pixel[1]),static_cast<float>(pixel[2]));
                        }
                    } else {
                        Pixel xyz=jpeg
                            ? decodeSrgb8(rgb8[0],rgb8[1],rgb8[2])
                            : Pixel{raw16[0]/65535.0*linearScale,raw16[1]/65535.0*linearScale,raw16[2]/65535.0*linearScale};
                        if(applyBradfordWb) xyz=applyMatrix(wbMatrix,xyz);
                        pixel=renderV2(xyz,*cube,p.input,p.output,p.strength,p.ev,p.gamutCompression,p.highlightRolloff);
                        const float pixelLuma=static_cast<float>(std::clamp(0.2126*pixel[0]+0.7152*pixel[1]+0.0722*pixel[2],0.0,1.0));
                        const double baseLuma=needGuided ? static_cast<double>(sampleGuidedValue(guidedField,uCoord,vCoord,pixelLuma)) : static_cast<double>(pixelLuma);
                        cachedBaseLuma=baseLuma;
                        hasCachedBaseLuma=needGuided;
                        if(std::abs(p.highlights)>1e-6 || std::abs(p.shadows)>1e-6) {
                            pixel=applyLocalHighlightsShadows(pixel,baseLuma,p.highlights,p.shadows);
                        }
                        if(needPostTone) {
                            pixel=adjustTone(pixel,p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V2);
                            if(!p.hsl.isNeutral()) pixel=applyMemoryHsl(pixel,p.hsl);
                        }
                    }
                    float overlayWeight=0.0f;
                    if(activeMaskCount>0) {
                        const double baseLuma=hasCachedBaseLuma
                            ? cachedBaseLuma
                            : std::clamp(0.2126*pixel[0]+0.7152*pixel[1]+0.0722*pixel[2],0.0,1.0);
                        Pixel origGuide{0.0,0.0,0.0};
                        if(needAutoMasks) {
                            if(jpeg) origGuide={rgb8[0]/255.0,rgb8[1]/255.0,rgb8[2]/255.0};
                            else origGuide=rawXyzToAnalysisSrgb({raw16[0]/65535.0*linearScale,raw16[1]/65535.0*linearScale,raw16[2]/65535.0*linearScale});
                        }
                        for(size_t mi=0;mi<activeMaskCount;++mi) {
                            const auto& m=p.masks[mi];
                            const bool isOv=static_cast<int>(mi)==effectiveOverlayIdx;
                            if(!isOv && !preparedMasks[mi].active) continue;
                            float w=0.0f;
                            if(m.isAuto()) {
                                const int kIdx=static_cast<int>(m.kind);
                                if(sceneBundle && kIdx>=0 && kIdx<6) {
                                    w=sampleMaskColorGuided(sceneBundle->autoMasks[kIdx],uCoord,vCoord,
                                        static_cast<float>(origGuide[0]),static_cast<float>(origGuide[1]),static_cast<float>(origGuide[2]),m.feather);
                                }
                            } else {
                                w=evaluateGeometricMask(m,uCoord,vCoord);
                            }
                            if(m.inverted) w=1.0f-w;
                            if(isOv) overlayWeight=w;
                            if(preparedMasks[mi].active) pixel=applyPreparedMaskLayer(pixel,baseLuma,w,preparedMasks[mi]);
                        }
                    }
                    if(!p.film.isNeutral()) {
                        const double uCenter=(static_cast<double>(x)+0.5)/std::max(1,outWidth);
                        pixel=applyFilmEffectsPixel(pixel,uCenter,vCenter,fullAspect,opticalGlow,p.film);
                    }
                    if(effectiveOverlayIdx>=0 && overlayWeight>0.01f) {
                        const double a=std::clamp(static_cast<double>(overlayWeight)*0.45,0.0,0.45);
                        constexpr Pixel overlayTint{0.851,0.388,0.169};
                        for(int c=0;c<3;++c) pixel[c]=(1.0-a)*pixel[c]+a*overlayTint[c];
                    }
                }
                for(int ch=0;ch<3;++ch) row[x*3+ch]=static_cast<unsigned char>(std::lround(std::clamp(pixel[ch],0.0,1.0)*255));
            }
        }
    };
    auto process=[&](auto consume) {
        for(int first=0;first<outHeight;first+=tileRows) {
            checkCancel(cancelled);
            const int last=std::min(first+tileRows,outHeight);
            // Futures are joined even if launch, rendering or cancellation throws.
            {
                std::vector<std::future<void>> tasks;
                for(int i=0;i<workerCount;++i) {
                    const int begin=first+(last-first)*i/workerCount;
                    const int end=first+(last-first)*(i+1)/workerCount;
                    if(workerCount==1) colorRows(begin,end,first,i);
                    else tasks.push_back(std::async(std::launch::async,colorRows,begin,end,first,i));
                }
                for(auto& task:tasks) task.get();
            }
            checkCancel(cancelled);
            for(int y=first;y<last;++y) consume(y,tile.data()+static_cast<size_t>(y-first)*outWidth*3);
        }
    };
    if(preview) {
        preview->width=outWidth;preview->height=outHeight;
        preview->rgba.resize(static_cast<size_t>(outWidth)*outHeight*4);
        process([&](int y,const unsigned char* row) {
            auto* dst=preview->rgba.data()+static_cast<size_t>(y)*outWidth*4;
            for(int x=0;x<outWidth;++x) {
                std::copy_n(row+x*3,3,dst+x*4);dst[x*4+3]=255;
            }
        });
        return;
    }
    auto icc=readProfile(profile);
    if(icc.empty() || icc.size()>65000) throw std::runtime_error("Invalid ICC profile");
    std::vector<unsigned char> marker={'I','C','C','_','P','R','O','F','I','L','E',0,1,1};
    marker.insert(marker.end(),icc.begin(),icc.end());
    const auto exif=jpeg?std::vector<unsigned char>{}:rawExif(raw,outWidth,outHeight);
    auto output=std::unique_ptr<FILE,decltype(&fclose)>(fopen(destination.c_str(),"wb"),fclose);
    if(!output) throw std::runtime_error("Cannot write JPEG");
    jpeg_compress_struct encoder{};
    JpegError error{};
    encoder.err=jpeg_std_error(&error.base);error.base.error_exit=jpegFailure;
    if(setjmp(error.jump)) {jpeg_destroy_compress(&encoder);throw std::runtime_error(error.message);}
    jpeg_create_compress(&encoder);jpeg_stdio_dest(&encoder,output.get());
    encoder.image_width=outWidth;encoder.image_height=outHeight;encoder.input_components=3;encoder.in_color_space=JCS_RGB;
    jpeg_set_defaults(&encoder);jpeg_set_quality(&encoder,p.jpegQuality,TRUE);
    for(int c=0;c<3;++c){encoder.comp_info[c].h_samp_factor=1;encoder.comp_info[c].v_samp_factor=1;}
    jpeg_start_compress(&encoder,TRUE);jpeg_write_marker(&encoder,JPEG_APP0+2,marker.data(),marker.size());
    if(!exif.empty()) jpeg_write_marker(&encoder,JPEG_APP0+1,exif.data(),exif.size());
    try {
        process([&](int,unsigned char* row) {jpeg_write_scanlines(&encoder,&row,1);});
        jpeg_finish_compress(&encoder);
        if (fflush(output.get()) != 0) throw std::runtime_error("Cannot flush JPEG output");
    } catch(...) {jpeg_destroy_compress(&encoder);throw;}
    jpeg_destroy_compress(&encoder);
}
void renderFile(const std::string& source,const std::string& lut,const std::string& destination,const std::string& profile,const ImageParameters& p,const std::atomic<bool>& cancelled) {
    if(p.draft) throw std::invalid_argument("Draft processing is preview-only");
    renderImage(source,lut,destination,profile,p,cancelled,nullptr);
}
PreviewPixels renderPreview(const std::string& source,const std::string& lut,const ImageParameters& p,const std::atomic<bool>& cancelled) {
    if(p.maximumEdge<1 || p.maximumEdge>1600) throw std::invalid_argument("Preview edge must be 1..1600");
    PreviewPixels result;
    renderImage(source,lut,"","",p,cancelled,&result);
    return result;
}
std::vector<DetectedRegion> analyzePhotoScene(const std::string& source,int orientation,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(orientation<1 || orientation>8) throw std::invalid_argument("Invalid orientation");
    const FileIdentity fileId=identifyFile(source);
    const bool jpeg=isJpegFile(source);
    auto bundle=loadOrComputeSceneAnalysis(source,fileId,orientation,nullptr,nullptr,jpeg,0,0,0,0,1,1.0,cancelled);
    return bundle->detected;
}

PreviewPixels renderPreviewTile(const std::string& source,const std::string& lut,const ImageParameters& p,const ViewportCrop& crop,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(p.orientation<1 || p.orientation>8) throw std::invalid_argument("Invalid orientation");
    if(!std::isfinite(p.temperature) || !std::isfinite(p.tint) || (p.temperature!=0 && (p.temperature<2000 || p.temperature>10000)) || std::abs(p.tint)>100)
        throw std::invalid_argument("Invalid white balance");
    validateStageBParams(p);
    const bool v2=(p.version==PipelineVersion::V2);
    const auto cube=cachedCube(lut);
    const bool jpeg=isJpegFile(source);
    if(jpeg && p.input!=Space::Srgb) throw std::invalid_argument("JPEG requires sRGB LUT input");
    const FileIdentity fileId=identifyFile(source);
    const int workerCount=std::clamp(p.workers,1,static_cast<int>(std::max(1u,std::min(4u,std::thread::hardware_concurrency()))));
    const auto tile=loadOrCacheTileImage(source,fileId,jpeg,p.orientation,v2,p.temperature,p.tint,crop,workerCount,cancelled);

    const bool applyBradfordWb=v2 && p.temperature!=0.0;
    const Matrix3 wbMatrix=applyBradfordWb
        ? bradfordAdaptation(whitePointForTemperature(p.temperature,p.tint),jpeg?jpegReferenceWhite():tile->asShotWhite)
        : Matrix3{{{1,0,0},{0,1,0},{0,0,1}}};

    const size_t activeMaskCount=v2 ? std::min<size_t>(p.masks.size(),8) : 0;
    const int effectiveOverlayIdx=(v2 && p.overlayMaskIndex>=0 && static_cast<size_t>(p.overlayMaskIndex)<activeMaskCount) ? p.overlayMaskIndex : -1;
    bool needGuided=v2 && (std::abs(p.highlights)>1e-6 || std::abs(p.shadows)>1e-6);
    bool needAutoMasks=false;
    for(size_t mi=0;mi<activeMaskCount;++mi) {
        const auto& m=p.masks[mi];
        if((m.enabled && (std::abs(m.highlights)>1e-6 || std::abs(m.shadows)>1e-6)) && !m.isNeutral()) needGuided=true;
        if(m.isAuto() && ((m.enabled && !m.isNeutral()) || static_cast<int>(mi)==effectiveOverlayIdx)) needAutoMasks=true;
    }

    std::vector<PreparedMaskLayer> preparedMasks;
    preparedMasks.reserve(activeMaskCount);
    for(size_t mi=0;mi<activeMaskCount;++mi) preparedMasks.push_back(prepareMaskLayer(p.masks[mi]));

    GuidedField guidedField;
    std::shared_ptr<const SceneAnalysisBundle> sceneBundle;
    OpticalGlowField opticalGlow;
    const bool needTileGlow=v2 && p.film.hasGlowPass();
    if(needGuided || needAutoMasks || needTileGlow) {
        const auto fullBase=loadOrCachePreviewFrame(source,fileId,jpeg,800,p.orientation,v2?0.0:p.temperature,v2?0.0:p.tint,false,v2,workerCount,cancelled);
        const auto* fRgb=jpeg?fullBase->rgb.data():nullptr;
        const auto* fXyz=jpeg?nullptr:fullBase->xyz.data();
        if(needGuided) {
            guidedField=buildPostLutGuidedField(
                fRgb,fXyz,jpeg,fullBase->width,fullBase->height,fullBase->width,fullBase->height,1,
                fullBase->width,fullBase->height,fullBase->linearScale,applyBradfordWb,wbMatrix,*cube,p,nullptr);
        }
        if(needAutoMasks) {
            sceneBundle=loadOrComputeSceneAnalysis(
                source,fileId,p.orientation,fRgb,fXyz,jpeg,
                fullBase->width,fullBase->height,fullBase->width,fullBase->height,1,fullBase->linearScale,cancelled);
        }
        if(needTileGlow) {
            const bool needPostTone=std::abs(p.contrast-1.0)>1e-9 || std::abs(p.saturation-1.0)>1e-9 ||
                std::abs(p.vibrance)>1e-9 || std::abs(p.colorDensity)>1e-9 || !p.hsl.isNeutral();
            opticalGlow=buildImageOpticalGlowField(
                fRgb,fXyz,jpeg,fullBase->width,fullBase->height,fullBase->width,fullBase->height,1,
                fullBase->width,fullBase->height,fullBase->linearScale,applyBradfordWb,wbMatrix,*cube,p,
                nullptr,nullptr,nullptr,guidedField,needGuided,needPostTone,preparedMasks,sceneBundle.get(),cancelled);
        }
    }

    const double fullAspect=static_cast<double>(tile->fullWidth)/std::max(1,tile->fullHeight);

    PreviewPixels out;
    out.width=tile->width; out.height=tile->height;
    out.rgba.resize(static_cast<size_t>(tile->width)*tile->height*4);
    const double uSpan=tile->actualU1-tile->actualU0;
    const double vSpan=tile->actualV1-tile->actualV0;

    auto renderTileRows=[&](int first,int last) {
        for(int y=first;y<last;++y) {
            checkCancel(cancelled);
            const double vCoord=std::clamp(tile->actualV0+((y+0.5)/tile->height)*vSpan,0.0,1.0);
            auto* dst=out.rgba.data()+static_cast<size_t>(y)*tile->width*4;
            for(int x=0;x<tile->width;++x) {
                const size_t off=(static_cast<size_t>(y)*tile->width+x)*3;
                Pixel xyz, origGuide{0.0,0.0,0.0};
                if(jpeg) {
                    if(needAutoMasks) origGuide={tile->rgb[off]/255.0,tile->rgb[off+1]/255.0,tile->rgb[off+2]/255.0};
                    xyz=decodeSrgb8(tile->rgb[off],tile->rgb[off+1],tile->rgb[off+2]);
                } else {
                    xyz={tile->xyz[off]/65535.0*tile->linearScale,tile->xyz[off+1]/65535.0*tile->linearScale,tile->xyz[off+2]/65535.0*tile->linearScale};
                    if(needAutoMasks) origGuide=rawXyzToAnalysisSrgb(xyz);
                }
                Pixel pixel;
                if(!v2) {
                    pixel=adjustTone(render(xyz,*cube,p.input,p.output,p.strength,p.ev),p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V1);
                } else {
                    if(applyBradfordWb) xyz=applyMatrix(wbMatrix,xyz);
                    pixel=renderV2(xyz,*cube,p.input,p.output,p.strength,p.ev,p.gamutCompression,p.highlightRolloff);
                    const double uCoord=std::clamp(tile->actualU0+((x+0.5)/tile->width)*uSpan,0.0,1.0);
                    const float pixelLuma=static_cast<float>(std::clamp(0.2126*pixel[0]+0.7152*pixel[1]+0.0722*pixel[2],0.0,1.0));
                    const double baseLuma=needGuided ? static_cast<double>(sampleGuidedValue(guidedField,uCoord,vCoord,pixelLuma)) : static_cast<double>(pixelLuma);
                    if(std::abs(p.highlights)>1e-6 || std::abs(p.shadows)>1e-6) {
                        pixel=applyLocalHighlightsShadows(pixel,baseLuma,p.highlights,p.shadows);
                    }
                    pixel=adjustTone(pixel,p.contrast,p.saturation,p.vibrance,p.colorDensity,PipelineVersion::V2);
                    if(!p.hsl.isNeutral()) pixel=applyMemoryHsl(pixel,p.hsl);
                    float overlayWeight=0.0f;
                    for(size_t mi=0;mi<activeMaskCount;++mi) {
                        const auto& m=p.masks[mi];
                        const bool isOv=static_cast<int>(mi)==effectiveOverlayIdx;
                        if(!isOv && !preparedMasks[mi].active) continue;
                        float w=0.0f;
                        if(m.isAuto()) {
                            const int kIdx=static_cast<int>(m.kind);
                            if(sceneBundle && kIdx>=0 && kIdx<6) {
                                w=sampleMaskColorGuided(sceneBundle->autoMasks[kIdx],uCoord,vCoord,
                                    static_cast<float>(origGuide[0]),static_cast<float>(origGuide[1]),static_cast<float>(origGuide[2]),m.feather);
                            }
                        } else {
                            w=evaluateGeometricMask(m,uCoord,vCoord);
                        }
                        if(m.inverted) w=1.0f-w;
                        if(isOv) overlayWeight=w;
                        if(preparedMasks[mi].active) pixel=applyPreparedMaskLayer(pixel,baseLuma,w,preparedMasks[mi]);
                    }
                    if(!p.film.isNeutral()) {
                        pixel=applyFilmEffectsPixel(pixel,uCoord,vCoord,fullAspect,opticalGlow,p.film);
                    }
                    if(effectiveOverlayIdx>=0 && overlayWeight>0.01f) {
                        const double a=std::clamp(static_cast<double>(overlayWeight)*0.45,0.0,0.45);
                        constexpr Pixel overlayTint{0.851,0.388,0.169};
                        for(int c=0;c<3;++c) pixel[c]=(1.0-a)*pixel[c]+a*overlayTint[c];
                    }
                }
                for(int ch=0;ch<3;++ch) dst[x*4+ch]=static_cast<unsigned char>(std::lround(std::clamp(pixel[ch],0.0,1.0)*255));
                dst[x*4+3]=255;
            }
        }
    };
    if(workerCount==1) {
        renderTileRows(0,tile->height);
    } else {
        std::vector<std::future<void>> tasks;
        for(int i=0;i<workerCount;++i) {
            tasks.push_back(std::async(std::launch::async,renderTileRows,tile->height*i/workerCount,tile->height*(i+1)/workerCount));
        }
        for(auto& t:tasks) t.get();
    }
    return out;
}

GpuFrameData extractGpuPreviewFrame(const std::string& source,int edge,int orientation,bool v2,bool draft,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(edge<1 || edge>1600 || orientation<1 || orientation>8) throw std::invalid_argument("Invalid GPU frame parameters");
    const FileIdentity fileId=identifyFile(source);
    const bool jpeg=isJpegFile(source);
    const int workerCount=static_cast<int>(std::max(1u,std::min(4u,std::thread::hardware_concurrency())));
    const auto frame=loadOrCachePreviewFrame(source,fileId,jpeg,edge,orientation,0.0,0.0,draft,v2,workerCount,cancelled);
    GpuFrameData out;
    out.width=frame->width; out.height=frame->height;
    out.fullWidth=frame->fullWidth>0?frame->fullWidth:frame->width;
    out.fullHeight=frame->fullHeight>0?frame->fullHeight:frame->height;
    out.isRaw=!jpeg;
    out.asShotWhite=frame->asShotWhite;
    out.linearScale=frame->linearScale;
    const size_t pxCount=static_cast<size_t>(frame->width)*frame->height;
    if(jpeg) {
        out.bytes.resize(pxCount*4);
        for(size_t i=0;i<pxCount;++i) {
            out.bytes[i*4+0]=frame->rgb[i*3+0];
            out.bytes[i*4+1]=frame->rgb[i*3+1];
            out.bytes[i*4+2]=frame->rgb[i*3+2];
            out.bytes[i*4+3]=255;
        }
    } else {
        out.bytes.resize(pxCount*8);
        auto* dst=reinterpret_cast<uint16_t*>(out.bytes.data());
        const uint16_t oneHalf=floatToHalf(1.0f);
        const float scale=static_cast<float>(frame->linearScale/65535.0);
        for(size_t i=0;i<pxCount;++i) {
            dst[i*4+0]=floatToHalf(frame->xyz[i*3+0]*scale);
            dst[i*4+1]=floatToHalf(frame->xyz[i*3+1]*scale);
            dst[i*4+2]=floatToHalf(frame->xyz[i*3+2]*scale);
            dst[i*4+3]=oneHalf;
        }
    }
    return out;
}

GpuFrameData extractGpuDetailTile(const std::string& source,int orientation,bool v2,const ViewportCrop& crop,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(orientation<1 || orientation>8) throw std::invalid_argument("Invalid orientation");
    const FileIdentity fileId=identifyFile(source);
    const bool jpeg=isJpegFile(source);
    const int workerCount=static_cast<int>(std::max(1u,std::min(4u,std::thread::hardware_concurrency())));
    const auto tile=loadOrCacheTileImage(source,fileId,jpeg,orientation,v2,0.0,0.0,crop,workerCount,cancelled);
    GpuFrameData out;
    out.width=tile->width; out.height=tile->height;
    out.fullWidth=tile->fullWidth; out.fullHeight=tile->fullHeight;
    out.isRaw=!jpeg;
    out.actualU0=tile->actualU0; out.actualV0=tile->actualV0;
    out.actualU1=tile->actualU1; out.actualV1=tile->actualV1;
    out.asShotWhite=tile->asShotWhite;
    out.linearScale=tile->linearScale;
    const size_t pxCount=static_cast<size_t>(tile->width)*tile->height;
    if(jpeg) {
        out.bytes.resize(pxCount*4);
        for(size_t i=0;i<pxCount;++i) {
            out.bytes[i*4+0]=tile->rgb[i*3+0];
            out.bytes[i*4+1]=tile->rgb[i*3+1];
            out.bytes[i*4+2]=tile->rgb[i*3+2];
            out.bytes[i*4+3]=255;
        }
    } else {
        out.bytes.resize(pxCount*8);
        auto* dst=reinterpret_cast<uint16_t*>(out.bytes.data());
        const uint16_t oneHalf=floatToHalf(1.0f);
        const float scale=static_cast<float>(tile->linearScale/65535.0);
        for(size_t i=0;i<pxCount;++i) {
            dst[i*4+0]=floatToHalf(tile->xyz[i*3+0]*scale);
            dst[i*4+1]=floatToHalf(tile->xyz[i*3+1]*scale);
            dst[i*4+2]=floatToHalf(tile->xyz[i*3+2]*scale);
            dst[i*4+3]=oneHalf;
        }
    }
    return out;
}

GpuLutData extractGpuLut(const std::string& lutPath) {
    const auto cube=cachedCube(lutPath);
    GpuLutData out;
    out.size=cube->size;
    for(int c=0;c<3;++c) {
        out.minimum[c]=static_cast<float>(cube->minimum[c]);
        out.maximum[c]=static_cast<float>(cube->maximum[c]);
    }
    out.rgba.resize(cube->table.size()*4);
    for(size_t i=0;i<cube->table.size();++i) {
        out.rgba[i*4+0]=static_cast<float>(cube->table[i][0]);
        out.rgba[i*4+1]=static_cast<float>(cube->table[i][1]);
        out.rgba[i*4+2]=static_cast<float>(cube->table[i][2]);
        out.rgba[i*4+3]=1.0f;
    }
    return out;
}

GpuGuidedData extractGpuGuidedField(const std::string& source,const std::string& lutPath,const ImageParameters& p,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(p.orientation<1 || p.orientation>8) throw std::invalid_argument("Invalid orientation");
    const bool v2=(p.version==PipelineVersion::V2);
    const bool jpeg=isJpegFile(source);
    if(jpeg && p.input!=Space::Srgb) throw std::invalid_argument("JPEG requires sRGB LUT input");
    const auto cube=cachedCube(lutPath);
    const FileIdentity fileId=identifyFile(source);
    const int workerCount=static_cast<int>(std::max(1u,std::min(4u,std::thread::hardware_concurrency())));
    const int edge=(p.maximumEdge>0 && p.maximumEdge<=1600) ? p.maximumEdge : 800;
    const auto frame=loadOrCachePreviewFrame(source,fileId,jpeg,edge,p.orientation,0.0,0.0,false,v2,workerCount,cancelled);
    const bool applyBradfordWb=v2 && p.temperature!=0.0;
    const Matrix3 wbMatrix=applyBradfordWb
        ? bradfordAdaptation(whitePointForTemperature(p.temperature,p.tint),jpeg?jpegReferenceWhite():frame->asShotWhite)
        : Matrix3{{{1,0,0},{0,1,0},{0,0,1}}};
    const GuidedField field=buildPostLutGuidedField(
        jpeg?frame->rgb.data():nullptr, jpeg?nullptr:frame->xyz.data(), jpeg,
        frame->width,frame->height,frame->width,frame->height,1,
        frame->width,frame->height,frame->linearScale,applyBradfordWb,wbMatrix,*cube,p,nullptr);
    GpuGuidedData out;
    out.width=field.width; out.height=field.height;
    const size_t n=static_cast<size_t>(field.width)*field.height;
    out.rgba16f.resize(n*4);
    const uint16_t zeroHalf=floatToHalf(0.0f);
    const uint16_t oneHalf=floatToHalf(1.0f);
    for(size_t i=0;i<n;++i) {
        out.rgba16f[i*4+0]=floatToHalf(field.a[i]);
        out.rgba16f[i*4+1]=floatToHalf(field.b[i]);
        out.rgba16f[i*4+2]=zeroHalf;
        out.rgba16f[i*4+3]=oneHalf;
    }
    return out;
}

GpuMaskGuideData extractGpuSceneMasks(const std::string& source,int orientation,const std::atomic<bool>& cancelled) {
    checkCancel(cancelled);
    if(orientation<1 || orientation>8) throw std::invalid_argument("Invalid orientation");
    const FileIdentity fileId=identifyFile(source);
    const bool jpeg=isJpegFile(source);
    const auto bundle=loadOrComputeSceneAnalysis(source,fileId,orientation,nullptr,nullptr,jpeg,0,0,0,0,1,1.0,cancelled);
    GpuMaskGuideData out;
    out.width=bundle->width; out.height=bundle->height;
    const size_t layerPx=static_cast<size_t>(bundle->width)*bundle->height;
    out.layersRgba16f.resize(12*layerPx*4,0);
    const uint16_t zeroHalf=floatToHalf(0.0f);
    const uint16_t oneHalf=floatToHalf(1.0f);
    for(size_t k=0;k<6;++k) {
        const auto& m=bundle->autoMasks[k];
        out.lowCut[k]=static_cast<float>(m.lowCut);
        out.highCut[k]=static_cast<float>(m.highCut);
        uint16_t* dst=out.layersRgba16f.data()+k*layerPx*4;
        if(!m.colorGuide.empty() && m.colorGuide.width==bundle->width && m.colorGuide.height==bundle->height) {
            for(size_t i=0;i<layerPx;++i) {
                dst[i*4+0]=floatToHalf(m.colorGuide.aR[i]);
                dst[i*4+1]=floatToHalf(m.colorGuide.aG[i]);
                dst[i*4+2]=floatToHalf(m.colorGuide.aB[i]);
                dst[i*4+3]=floatToHalf(m.colorGuide.b[i]);
            }
        } else if(!m.alpha.empty()) {
            for(size_t i=0;i<layerPx;++i) {
                dst[i*4+0]=zeroHalf;
                dst[i*4+1]=zeroHalf;
                dst[i*4+2]=zeroHalf;
                dst[i*4+3]=floatToHalf(m.alpha[i]);
            }
        }
        uint16_t* coarseDst=out.layersRgba16f.data()+(k+6)*layerPx*4;
        if(!m.alpha.empty() && m.alpha.size()>=layerPx) {
            for(size_t i=0;i<layerPx;++i) {
                coarseDst[i*4+0]=floatToHalf(m.alpha[i]);
                coarseDst[i*4+1]=zeroHalf;
                coarseDst[i*4+2]=zeroHalf;
                coarseDst[i*4+3]=oneHalf;
            }
        }
    }
    return out;
}

}
