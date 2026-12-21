#include <jni.h>
#include "color_core.h"
#include "raw_decoder.h"
#include "pipeline_cache.h"
#include <sstream>
extern "C" JNIEXPORT jstring JNICALL
Java_studio_sonylut_android_NativeCore_version(JNIEnv* env,jobject) {
    return env->NewStringUTF(LibRaw::version());
}
extern "C" JNIEXPORT jdoubleArray JNICALL
Java_studio_sonylut_android_NativeCore_renderPixel(JNIEnv* env,jobject,jstring text,jdoubleArray xyz,jint input,jint output,jdouble strength,jdouble ev) {
    try {
        if(!text || !xyz || env->GetArrayLength(xyz)!=3 || !sony::isValidInputSpace(static_cast<sony::Space>(input)) || (output!=0 && output!=2)) throw std::invalid_argument("Invalid pixel or explicit LUT spaces");
        const char* chars=env->GetStringUTFChars(text,nullptr);
        if(!chars) return nullptr;
        std::string data(chars);
        env->ReleaseStringUTFChars(text,chars);
        std::istringstream stream(data);
        auto cube=sony::Cube::read(stream);
        sony::Pixel value;
        env->GetDoubleArrayRegion(xyz,0,3,value.data());
        value=sony::render(value,cube,static_cast<sony::Space>(input),static_cast<sony::Space>(output),strength,ev);
        auto result=env->NewDoubleArray(3);
        if(result) env->SetDoubleArrayRegion(result,0,3,value.data());
        return result;
    } catch(const std::exception& error) {
        env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"),error.what());
        return nullptr;
    }
}

// M1 diagnostics retain full-resolution data only on the native heap.
extern "C" JNIEXPORT jintArray JNICALL
Java_studio_sonylut_android_NativeCore_inspectRaw(JNIEnv* env,jobject,jstring path) {
    try {
        if(!path) throw std::invalid_argument("Missing private RAW path");
        const char* chars=env->GetStringUTFChars(path,nullptr);
        if(!chars) return nullptr;
        std::string filename(chars);
        env->ReleaseStringUTFChars(path,chars);
        auto image=sony::decodeRaw(filename);
        jint values[3]={image.pixels->width,image.pixels->height,image.originalFlip};
        auto result=env->NewIntArray(3);
        if(result) env->SetIntArrayRegion(result,0,3,values);
        return result;
    } catch(const std::exception& error) {
        env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

#include "image_pipeline.h"
#include <android/bitmap.h>
#include <cstring>
#include <map>
#include <mutex>
namespace {
std::mutex jobsMutex;
std::map<jlong,std::shared_ptr<std::atomic<bool>>> jobs;
jlong nextJob=1;
std::shared_ptr<std::atomic<bool>> findJob(jlong id) {
    std::lock_guard<std::mutex> lock(jobsMutex);
    const auto found=jobs.find(id);
    if(found==jobs.end()) throw std::invalid_argument("Unknown rendering job");
    return found->second;
}
std::string stringValue(JNIEnv* env,jstring value) {
    if(!value) throw std::invalid_argument("Missing path");
    const char* chars=env->GetStringUTFChars(value,nullptr);
    if(!chars) throw std::runtime_error("Cannot read path");
    std::string result(chars);env->ReleaseStringUTFChars(value,chars);return result;
}
void applyStageBFromJni(JNIEnv* env, jdoubleArray phaseBArr, jdoubleArray maskArr, sony::ImageParameters& p) {
    if(phaseBArr) {
        const jsize len=env->GetArrayLength(phaseBArr);
        if(len>=13) {
            jdouble vals[13]{};
            env->GetDoubleArrayRegion(phaseBArr,0,13,vals);
            p.highlightRolloff=vals[0];
            p.gamutCompression=vals[1];
            p.highlights=vals[2];
            p.shadows=vals[3];
            p.hsl.skin={vals[4],vals[5],vals[6]};
            p.hsl.sky={vals[7],vals[8],vals[9]};
            p.hsl.foliage={vals[10],vals[11],vals[12]};
        }
        if(len>=24) {
            jdouble dvals[11]{};
            env->GetDoubleArrayRegion(phaseBArr,13,11,dvals);
            const int dtype=static_cast<int>(std::lround(dvals[0]));
            p.film.diffusionType=(dtype>=0 && dtype<=3)
                ? static_cast<sony::DiffusionType>(dtype)
                : sony::DiffusionType::None;
            p.film.diffusionStrength=dvals[1];
            p.film.diffusionRadius=dvals[2];
            p.film.diffusionThreshold=dvals[3];
            p.film.diffusionWarmth=dvals[4];
            p.film.halationStrength=dvals[5];
            p.film.halationRadius=dvals[6];
            p.film.grainAmount=dvals[7];
            p.film.grainSize=dvals[8];
            p.film.grainRoughness=dvals[9];
            p.film.grainColor=dvals[10];
        }
    }
    if(maskArr) {
        const jsize len=env->GetArrayLength(maskArr);
        const int stride=16;
        const int count=std::min(8, static_cast<int>(len/stride));
        if(count>0) {
            std::vector<jdouble> buf(static_cast<size_t>(count)*stride);
            env->GetDoubleArrayRegion(maskArr,0,count*stride,buf.data());
            p.masks.reserve(count);
            for(int i=0;i<count;++i) {
                const jdouble* m=buf.data()+static_cast<size_t>(i)*stride;
                sony::MaskLayer layer;
                const int kindVal=static_cast<int>(std::lround(m[0]));
                if(kindVal<0 || kindVal>7) continue;
                layer.kind=static_cast<sony::MaskKind>(kindVal);
                layer.enabled=m[1]>0.5;
                layer.inverted=m[2]>0.5;
                layer.opacity=std::clamp(m[3],0.0,1.0);
                layer.feather=std::clamp(m[4],0.05,1.0);
                layer.x0=std::clamp(m[5],0.0,1.0);
                layer.y0=std::clamp(m[6],0.0,1.0);
                layer.x1=std::clamp(m[7],0.0,1.0);
                layer.y1=std::clamp(m[8],0.0,1.0);
                layer.exposure=std::clamp(m[9],-4.0,4.0);
                layer.contrast=std::clamp(m[10],0.5,1.5);
                layer.saturation=std::clamp(m[11],0.0,2.0);
                layer.highlights=std::clamp(m[12],-1.0,1.0);
                layer.shadows=std::clamp(m[13],-1.0,1.0);
                layer.temperature=std::clamp(m[14],-100.0,100.0);
                layer.tint=std::clamp(m[15],-100.0,100.0);
                p.masks.push_back(layer);
            }
        }
    }
}
}
extern "C" JNIEXPORT jlong JNICALL Java_studio_sonylut_android_NativeCore_createJob(JNIEnv*,jobject) {
    std::lock_guard<std::mutex> lock(jobsMutex);const auto id=nextJob++;jobs[id]=std::make_shared<std::atomic<bool>>(false);return id;
}
extern "C" JNIEXPORT void JNICALL Java_studio_sonylut_android_NativeCore_cancelJob(JNIEnv*,jobject,jlong id) {
    std::lock_guard<std::mutex> lock(jobsMutex);auto found=jobs.find(id);if(found!=jobs.end()) found->second->store(true);
}
extern "C" JNIEXPORT void JNICALL Java_studio_sonylut_android_NativeCore_releaseJob(JNIEnv*,jobject,jlong id) {
    std::lock_guard<std::mutex> lock(jobsMutex);jobs.erase(id);
}
extern "C" JNIEXPORT void JNICALL Java_studio_sonylut_android_NativeCore_prepareLut(JNIEnv* env,jobject,jstring path) {
    try { sony::cachedCube(stringValue(env,path)); }
    catch(const std::exception& error) {env->ThrowNew(env->FindClass("java/io/IOException"),error.what());}
}
extern "C" JNIEXPORT jobject JNICALL Java_studio_sonylut_android_NativeCore_renderPreview(JNIEnv* env,jobject,jlong id,jstring source,jstring lut,jint input,jint output,jdouble strength,jdouble ev,jint edge,jint orientation,jdouble temperature,jdouble tint,jdouble contrast,jdouble saturation,jboolean draft,jint version,jdouble vibrance,jdouble colorDensity,jdoubleArray phaseBParams,jdoubleArray maskParams,jint overlayMaskIndex) {
    try {
        sony::ImageParameters p;p.input=static_cast<sony::Space>(input);p.output=static_cast<sony::Space>(output);
        p.strength=strength;p.ev=ev;p.maximumEdge=edge;p.orientation=orientation;p.temperature=temperature;p.tint=tint;
        p.contrast=contrast;p.saturation=saturation;p.draft=draft;
        p.version=static_cast<sony::PipelineVersion>(version);p.vibrance=vibrance;p.colorDensity=colorDensity;
        p.overlayMaskIndex=overlayMaskIndex;
        applyStageBFromJni(env,phaseBParams,maskParams,p);
        auto cancelled=findJob(id);
        const auto pixels=sony::renderPreview(stringValue(env,source),stringValue(env,lut),p,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        auto bitmapClass=env->FindClass("android/graphics/Bitmap");
        auto configClass=env->FindClass("android/graphics/Bitmap$Config");
        auto configField=env->GetStaticFieldID(configClass,"ARGB_8888","Landroid/graphics/Bitmap$Config;");
        auto config=env->GetStaticObjectField(configClass,configField);
        auto create=env->GetStaticMethodID(bitmapClass,"createBitmap","(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
        auto bitmap=env->CallStaticObjectMethod(bitmapClass,create,pixels.width,pixels.height,config);
        if(env->ExceptionCheck() || !bitmap) return nullptr;
        AndroidBitmapInfo info{};
        if(AndroidBitmap_getInfo(env,bitmap,&info)!=ANDROID_BITMAP_RESULT_SUCCESS || info.format!=ANDROID_BITMAP_FORMAT_RGBA_8888)
            throw std::runtime_error("Invalid preview bitmap");
        void* address=nullptr;
        if(AndroidBitmap_lockPixels(env,bitmap,&address)!=ANDROID_BITMAP_RESULT_SUCCESS) throw std::runtime_error("Cannot access preview bitmap");
        for(int y=0;y<pixels.height;++y)
            std::memcpy(static_cast<unsigned char*>(address)+static_cast<size_t>(y)*info.stride,pixels.rgba.data()+static_cast<size_t>(y)*pixels.width*4,pixels.width*4);
        AndroidBitmap_unlockPixels(env,bitmap);
        return bitmap;
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}
extern "C" JNIEXPORT void JNICALL Java_studio_sonylut_android_NativeCore_renderFile(JNIEnv* env,jobject,jlong id,jstring source,jstring lut,jstring destination,jstring profile,jint input,jint output,jdouble strength,jdouble ev,jint edge,jint orientation,jdouble temperature,jdouble tint,jint quality,jdouble contrast,jdouble saturation,jint version,jdouble vibrance,jdouble colorDensity,jdoubleArray phaseBParams,jdoubleArray maskParams) {
    try {
        sony::ImageParameters p;p.input=static_cast<sony::Space>(input);p.output=static_cast<sony::Space>(output);p.strength=strength;p.ev=ev;p.maximumEdge=edge;p.orientation=orientation;p.temperature=temperature;p.tint=tint;p.jpegQuality=quality;p.contrast=contrast;p.saturation=saturation;p.version=static_cast<sony::PipelineVersion>(version);p.vibrance=vibrance;p.colorDensity=colorDensity;
        applyStageBFromJni(env,phaseBParams,maskParams,p);
        p.overlayMaskIndex=-1;
        auto cancelled=findJob(id);
        sony::renderFile(stringValue(env,source),stringValue(env,lut),stringValue(env,destination),stringValue(env,profile),p,*cancelled);
    } catch(const std::exception& error) {env->ThrowNew(env->FindClass("java/io/IOException"),error.what());}
}
extern "C" JNIEXPORT jdoubleArray JNICALL Java_studio_sonylut_android_NativeCore_analyzeSceneMasks(JNIEnv* env,jobject,jlong id,jstring source,jint orientation) {
    try {
        auto cancelled=findJob(id);
        const auto regions=sony::analyzePhotoScene(stringValue(env,source),orientation,*cancelled);
        std::vector<jdouble> packed;
        packed.reserve(regions.size()*3);
        for(const auto& r:regions) {
            packed.push_back(static_cast<jdouble>(static_cast<int>(r.kind)));
            packed.push_back(r.coverage);
            packed.push_back(r.confidence);
        }
        auto result=env->NewDoubleArray(static_cast<jsize>(packed.size()));
        if(result && !packed.empty()) env->SetDoubleArrayRegion(result,0,static_cast<jsize>(packed.size()),packed.data());
        return result;
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

namespace {
jobject makeBitmapFromPixels(JNIEnv* env, const sony::PreviewPixels& pixels) {
    auto bitmapClass=env->FindClass("android/graphics/Bitmap");
    auto configClass=env->FindClass("android/graphics/Bitmap$Config");
    auto configField=env->GetStaticFieldID(configClass,"ARGB_8888","Landroid/graphics/Bitmap$Config;");
    auto config=env->GetStaticObjectField(configClass,configField);
    auto create=env->GetStaticMethodID(bitmapClass,"createBitmap","(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
    auto bitmap=env->CallStaticObjectMethod(bitmapClass,create,pixels.width,pixels.height,config);
    if(env->ExceptionCheck() || !bitmap) return nullptr;
    AndroidBitmapInfo info{};
    if(AndroidBitmap_getInfo(env,bitmap,&info)!=ANDROID_BITMAP_RESULT_SUCCESS || info.format!=ANDROID_BITMAP_FORMAT_RGBA_8888)
        throw std::runtime_error("Invalid preview bitmap");
    void* address=nullptr;
    if(AndroidBitmap_lockPixels(env,bitmap,&address)!=ANDROID_BITMAP_RESULT_SUCCESS) throw std::runtime_error("Cannot access preview bitmap");
    for(int y=0;y<pixels.height;++y)
        std::memcpy(static_cast<unsigned char*>(address)+static_cast<size_t>(y)*info.stride,pixels.rgba.data()+static_cast<size_t>(y)*pixels.width*4,pixels.width*4);
    AndroidBitmap_unlockPixels(env,bitmap);
    return bitmap;
}

jobjectArray packGpuFrameResult(JNIEnv* env, const sony::GpuFrameData& frame) {
    auto objClass=env->FindClass("java/lang/Object");
    auto out=env->NewObjectArray(3,objClass,nullptr);
    if(!out) return nullptr;
    jint metaVals[6]={frame.width,frame.height,frame.fullWidth,frame.fullHeight,frame.isRaw?1:0,frame.isRaw?8:4};
    auto metaArr=env->NewIntArray(6);
    if(!metaArr) return nullptr;
    env->SetIntArrayRegion(metaArr,0,6,metaVals);

    jdouble colorVals[8]={frame.asShotWhite[0],frame.asShotWhite[1],frame.asShotWhite[2],frame.linearScale,frame.actualU0,frame.actualV0,frame.actualU1,frame.actualV1};
    auto colorArr=env->NewDoubleArray(8);
    if(!colorArr) return nullptr;
    env->SetDoubleArrayRegion(colorArr,0,8,colorVals);

    const jsize byteLen=static_cast<jsize>(frame.bytes.size());
    auto byteArr=env->NewByteArray(byteLen);
    if(!byteArr) return nullptr;
    if(byteLen>0) env->SetByteArrayRegion(byteArr,0,byteLen,reinterpret_cast<const jbyte*>(frame.bytes.data()));

    env->SetObjectArrayElement(out,0,metaArr);
    env->SetObjectArrayElement(out,1,colorArr);
    env->SetObjectArrayElement(out,2,byteArr);
    return out;
}
}

extern "C" JNIEXPORT jobject JNICALL Java_studio_sonylut_android_NativeCore_renderPreviewTile(
    JNIEnv* env,jobject,jlong id,jstring source,jstring lut,jint input,jint output,
    jdouble strength,jdouble ev,jint orientation,jdouble temperature,jdouble tint,
    jdouble contrast,jdouble saturation,jint version,jdouble vibrance,jdouble colorDensity,
    jdoubleArray phaseBParams,jdoubleArray maskParams,jint overlayMaskIndex,
    jdouble u0,jdouble v0,jdouble u1,jdouble v1,jint maxTileEdge
) {
    try {
        sony::ImageParameters p;
        p.input=static_cast<sony::Space>(input);
        p.output=static_cast<sony::Space>(output);
        p.strength=strength; p.ev=ev; p.orientation=orientation;
        p.temperature=temperature; p.tint=tint;
        p.contrast=contrast; p.saturation=saturation;
        p.version=static_cast<sony::PipelineVersion>(version);
        p.vibrance=vibrance; p.colorDensity=colorDensity;
        p.overlayMaskIndex=overlayMaskIndex;
        applyStageBFromJni(env,phaseBParams,maskParams,p);
        sony::ViewportCrop crop{u0,v0,u1,v1,maxTileEdge};
        auto cancelled=findJob(id);
        const auto pixels=sony::renderPreviewTile(stringValue(env,source),stringValue(env,lut),p,crop,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        return makeBitmapFromPixels(env,pixels);
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_studio_sonylut_android_NativeCore_extractGpuBaseFrame(
    JNIEnv* env,jobject,jlong id,jstring source,jint edge,jint orientation,jboolean v2,jboolean draft
) {
    try {
        auto cancelled=findJob(id);
        const auto frame=sony::extractGpuPreviewFrame(stringValue(env,source),edge,orientation,v2!=JNI_FALSE,draft!=JNI_FALSE,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        return packGpuFrameResult(env,frame);
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_studio_sonylut_android_NativeCore_extractGpuDetailTile(
    JNIEnv* env,jobject,jlong id,jstring source,jint orientation,jboolean v2,
    jdouble u0,jdouble v0,jdouble u1,jdouble v1,jint maxTileEdge
) {
    try {
        auto cancelled=findJob(id);
        const sony::ViewportCrop crop{u0,v0,u1,v1,maxTileEdge};
        const auto frame=sony::extractGpuDetailTile(stringValue(env,source),orientation,v2!=JNI_FALSE,crop,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        return packGpuFrameResult(env,frame);
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_studio_sonylut_android_NativeCore_extractGpuLut(
    JNIEnv* env,jobject,jstring lut
) {
    try {
        const auto data=sony::extractGpuLut(stringValue(env,lut));
        auto objClass=env->FindClass("java/lang/Object");
        auto out=env->NewObjectArray(3,objClass,nullptr);
        if(!out) return nullptr;
        jint sizeVal[1]={data.size};
        auto sizeArr=env->NewIntArray(1);
        env->SetIntArrayRegion(sizeArr,0,1,sizeVal);
        jfloat bounds[6]={data.minimum[0],data.minimum[1],data.minimum[2],data.maximum[0],data.maximum[1],data.maximum[2]};
        auto boundsArr=env->NewFloatArray(6);
        env->SetFloatArrayRegion(boundsArr,0,6,bounds);
        const jsize fLen=static_cast<jsize>(data.rgba.size());
        auto rgbaArr=env->NewFloatArray(fLen);
        if(fLen>0) env->SetFloatArrayRegion(rgbaArr,0,fLen,data.rgba.data());
        env->SetObjectArrayElement(out,0,sizeArr);
        env->SetObjectArrayElement(out,1,boundsArr);
        env->SetObjectArrayElement(out,2,rgbaArr);
        return out;
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_studio_sonylut_android_NativeCore_extractGpuGuidedField(
    JNIEnv* env,jobject,jlong id,jstring source,jstring lut,jint input,jint output,
    jdouble strength,jdouble ev,jint edge,jint orientation,jdouble temperature,jdouble tint,
    jint version,jdoubleArray phaseBParams
) {
    try {
        sony::ImageParameters p;
        p.input=static_cast<sony::Space>(input);
        p.output=static_cast<sony::Space>(output);
        p.strength=strength; p.ev=ev; p.maximumEdge=edge; p.orientation=orientation;
        p.temperature=temperature; p.tint=tint;
        p.version=static_cast<sony::PipelineVersion>(version);
        applyStageBFromJni(env,phaseBParams,nullptr,p);
        auto cancelled=findJob(id);
        const auto field=sony::extractGpuGuidedField(stringValue(env,source),stringValue(env,lut),p,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        auto objClass=env->FindClass("java/lang/Object");
        auto out=env->NewObjectArray(2,objClass,nullptr);
        jint dims[2]={field.width,field.height};
        auto dimsArr=env->NewIntArray(2);
        env->SetIntArrayRegion(dimsArr,0,2,dims);
        const jsize byteLen=static_cast<jsize>(field.rgba16f.size()*sizeof(uint16_t));
        auto byteArr=env->NewByteArray(byteLen);
        if(byteLen>0) env->SetByteArrayRegion(byteArr,0,byteLen,reinterpret_cast<const jbyte*>(field.rgba16f.data()));
        env->SetObjectArrayElement(out,0,dimsArr);
        env->SetObjectArrayElement(out,1,byteArr);
        return out;
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL Java_studio_sonylut_android_NativeCore_extractGpuSceneMasks(
    JNIEnv* env,jobject,jlong id,jstring source,jint orientation
) {
    try {
        auto cancelled=findJob(id);
        const auto masks=sony::extractGpuSceneMasks(stringValue(env,source),orientation,*cancelled);
        if(cancelled->load()) throw std::runtime_error("Cancelled");
        auto objClass=env->FindClass("java/lang/Object");
        auto out=env->NewObjectArray(4,objClass,nullptr);
        jint dims[2]={masks.width,masks.height};
        auto dimsArr=env->NewIntArray(2);
        env->SetIntArrayRegion(dimsArr,0,2,dims);
        auto lowArr=env->NewFloatArray(6);
        env->SetFloatArrayRegion(lowArr,0,6,masks.lowCut.data());
        auto highArr=env->NewFloatArray(6);
        env->SetFloatArrayRegion(highArr,0,6,masks.highCut.data());
        const jsize byteLen=static_cast<jsize>(masks.layersRgba16f.size()*sizeof(uint16_t));
        auto byteArr=env->NewByteArray(byteLen);
        if(byteLen>0) env->SetByteArrayRegion(byteArr,0,byteLen,reinterpret_cast<const jbyte*>(masks.layersRgba16f.data()));
        env->SetObjectArrayElement(out,0,dimsArr);
        env->SetObjectArrayElement(out,1,lowArr);
        env->SetObjectArrayElement(out,2,highArr);
        env->SetObjectArrayElement(out,3,byteArr);
        return out;
    } catch(const std::exception& error) {
        if(!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/io/IOException"),error.what());
        return nullptr;
    }
}
