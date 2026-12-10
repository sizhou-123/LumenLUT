// Built only with the separately licensed Windows SDK. All codes come from its headers.
#include <windows.h>
#include <algorithm>
#include <thread>
#include <string_view>
#include "numeric.hpp"
#include <pybind11/pybind11.h>
#include <pybind11/stl.h>
#include <filesystem>
#include <condition_variable>
#include <cstring>
#include <map>
#include <memory>
#include <mutex>
#include <set>
#include <sstream>
#include <iomanip>
#include "CameraRemote_SDK.h"
#include "IDeviceCallback.h"
#include "ICrCameraObjectInfo.h"
#include "CrDeviceProperty.h"
namespace py = pybind11;
namespace fs = std::filesystem;
using namespace SCRSDK;
using namespace std::chrono_literals;

static const std::map<unsigned, std::string> names = {
#include "catalog.inc"
};
static void check(CrError e, const char* stage) {
    if (e != CrError_None) throw std::runtime_error(std::string(stage)+" SDK error "+std::to_string(e));
}

struct Callback : IDeviceCallback {
    std::mutex lock;
    std::condition_variable cv;
    int status = 0;
    std::set<fs::path> files;
    std::vector<std::pair<std::string,unsigned>> events;
    void event(const char* type, unsigned code) {
        std::lock_guard guard(lock);
        if(events.size()<64) events.emplace_back(type,code);
        if(std::string_view(type)!="OnWarning") status=-1;
        cv.notify_all();
    }
    void signal(int state) {
        std::lock_guard guard(lock); status=state; cv.notify_all();
    }
    void downloaded(const CrChar* file) {
        std::lock_guard guard(lock);
        if (file) files.insert(fs::path(file).filename());
        cv.notify_all();
    }
#include "callbacks.inc"
};

class Usb {
    Callback cb;
    HANDLE exclusive=nullptr;
    CrDeviceHandle device{};
    std::string id;
    bool initialized=false;
    void connect() {
        exclusive=CreateMutexW(nullptr,FALSE,L"Local\\SonyLutStudioCrSdkSession");
        if(!exclusive || GetLastError()==ERROR_ALREADY_EXISTS)
            throw std::runtime_error("Another Sony LUT Studio session is active");
        if (!Init()) throw std::runtime_error("CrSDK Init failed");
        initialized=true;
        ICrEnumCameraObjectInfo* raw=nullptr;
        check(EnumCameraObjects(&raw,3),"enumeration");
        if (!raw) throw std::runtime_error("No USB camera list");
        auto release=[](ICrEnumCameraObjectInfo* p){p->Release();};
        std::unique_ptr<ICrEnumCameraObjectInfo,decltype(release)> cameras(raw,release);
        decltype(raw->GetCameraObjectInfo(0)) selected=nullptr;
        for (unsigned i=0;i<raw->GetCount();++i) {
            auto p=raw->GetCameraObjectInfo(i);
            if (!p || !p->GetModel() || !p->GetConnectionTypeName()) continue;
            if (std::wstring(p->GetModel())!=L"ILCE-7CM2" ||
                std::wstring(p->GetConnectionTypeName())!=L"USB") continue;
            if (selected) throw std::runtime_error("Connect only one ILCE-7CM2");
            selected=p;
        }
        if (!selected) throw std::runtime_error("No USB ILCE-7CM2 in PC Remote mode");
        std::ostringstream identity;
        if (!selected->GetId() || !selected->GetIdSize()) throw std::runtime_error("Missing device ID");
        for (unsigned i=0;i<selected->GetIdSize();++i)
            identity<<std::hex<<std::setw(2)<<std::setfill('0')<<unsigned(selected->GetId()[i]);
        id=identity.str();
        // The enumeration returns a const object. Use a mutable SDK-owned copy for Connect.
        auto release_info=[](ICrCameraObjectInfo* info){info->Release();};
        std::unique_ptr<ICrCameraObjectInfo,decltype(release_info)> connection_info(
            CreateCameraObjectInfo(
                selected->GetName(),selected->GetModel(),selected->GetUsbPid(),
                selected->GetIdType(),selected->GetIdSize(),selected->GetId(),
                selected->GetConnectionTypeName(),selected->GetAdaptorName(),
                selected->GetPairingNecessity(),selected->GetSSHsupport()),
            release_info);
        if(!connection_info) throw std::runtime_error("Could not create USB camera connection info");
        check(Connect(connection_info.get(),&cb,&device,CrSdkControlMode_Remote,CrReconnecting_OFF),"connect");
        std::unique_lock guard(cb.lock);
        if (!cb.cv.wait_for(guard,15s,[&]{return cb.status!=0;}) || cb.status!=1)
            throw std::runtime_error("USB connection failed or timed out");
    }
    void online() {
        std::lock_guard guard(cb.lock);
        if (!device || cb.status!=1) throw std::runtime_error("Camera disconnected");
    }
    template<class F> void properties(F f) {
        online();
        CrDeviceProperty* p=nullptr;
        CrInt32 count=0;
        check(GetDeviceProperties(device,&p,&count),"enumerate properties");
        auto release=[&](CrDeviceProperty* ptr){ReleaseDeviceProperties(device,ptr);};
        std::unique_ptr<CrDeviceProperty,decltype(release)> array(p,release);
        for (int i=0;i<count;++i) {
            auto it=names.find(p[i].GetCode());
            if (it!=names.end()) f(it->second,p[i]);
        }
    }
    static Layout layout(CrDataType type) {
        switch(type) {
        case CrDataType_Int8Range: return {1,true,true};
        case CrDataType_Int16Range: return {2,true,true};
        case CrDataType_Int32Range: return {4,true,true};
        case CrDataType_UInt8Range: return {1,false,true};
        case CrDataType_UInt16Range: return {2,false,true};
        case CrDataType_UInt32Range: return {4,false,true};
        case CrDataType_Int8Array: return {1,true,false};
        case CrDataType_Int16Array: return {2,true,false};
        case CrDataType_Int32Array: return {4,true,false};
        case CrDataType_UInt8Array: return {1,false,false};
        case CrDataType_UInt16Array: return {2,false,false};
        case CrDataType_UInt32Array: return {4,false,false};
        default: return {};
        }
    }
    static std::vector<int64_t> allowed(CrDeviceProperty& p) {
        if(!p.GetValues()) return {};
        return options({p.GetValues(),p.GetValueSize()},layout(p.GetValueType()));
    }
public:
    Usb(){try{connect();}catch(...){close();throw;}}
    ~Usb(){close();}
    void close(){
        if(device){
            const auto result=Disconnect(device);
            if(result==CrError_None){
                std::unique_lock guard(cb.lock);
                cb.cv.wait_for(guard,5s,[&]{return cb.status<0;});
            }
            ReleaseDevice(device);
            device=0;
        }
        if(initialized){Release();initialized=false;}
        if(exclusive){CloseHandle(exclusive);exclusive=nullptr;}
    }
    py::dict observe(){
        py::dict props, state;
        std::map<std::string,uint64_t> read;
        std::wstring firmware=L"UNKNOWN";
        properties([&](const auto& key,CrDeviceProperty& p){
            py::dict row;
            row["code"]=p.GetCode();
            row["read"]=p.IsGetEnableCurrentValue();
            row["write"]=p.IsSetEnableCurrentValue();
            if(p.IsGetEnableCurrentValue()){
                if(p.GetValueType()==CrDataType_STR) {
                    auto str=p.GetCurrentStr();
                    if(str && str[0]>0 && str[0]<=256 && str[str[0]]==0){
                        std::wstring value(str+1,str+str[0]);
                        row["value"]=value;
                        if(key=="firmware") firmware=value;
                    }
                } else {
                    read[key]=p.GetCurrentValue();
                    row["value"]=numeric(read[key],layout(p.GetValueType()));
                }
            }
            row["allowed"]=allowed(p);
            props[py::str(key)]=row;
        });
        auto is=[&](const char* k,uint64_t v){return read.contains(k)&&read.at(k)==v;};
        bool still=is("exposure_mode",CrExposure_M_Manual)||is("exposure_mode",CrExposure_P_Auto)
                 ||is("exposure_mode",CrExposure_A_AperturePriority)||is("exposure_mode",CrExposure_S_ShutterSpeedPriority);
        state["static_ok"]=still && is("format",CrFileType_RawJpeg) && is("space",CrColorSpace_SRGB)
                            && is("hlg",CrHLGStillImage_Off);
        state["mode"]=!read.contains("pp_slot")?"UNKNOWN":is("pp_slot",CrPictureProfile_Off)?"CREATIVE_LOOK":
            (read.at("pp_slot")>=CrPictureProfile_Number1 && read.at("pp_slot")<=CrPictureProfile_Number11)?"PP":"UNKNOWN";
        state["monochrome"]=!read.contains("look_base")||is("look_base",CrCreativeLook_BlackWhite)||is("look_base",CrCreativeLook_Sepia);
        state["single_shot"]=is("drive",CrDrive_Single);
        state["host_pair"]=is("transfer",CrPropertyRAWJPCSaveImage_RAWAndJPEG) &&
            (is("destination",CrStillImageStoreDestination_HostPC)||is("destination",CrStillImageStoreDestination_HostPCAndMemoryCard));
        state["camera_id"]=id;state["camera_model"]="ILCE-7CM2";state["firmware"]=firmware;
        state["origin"]="HARDWARE_VERIFIED";state["properties"]=props;
        return state;
    }
    void set(const std::string& key,int64_t value){
        bool done=false;
        properties([&](const auto& name,CrDeviceProperty& p){
            if(name!=key) return;
            auto options=allowed(p);
            if(!p.IsGetEnableCurrentValue() || !p.IsSetEnableCurrentValue() ||
               std::find(options.begin(),options.end(),value)==options.end()) return;
            CrDeviceProperty request;
            request.SetCode(p.GetCode());
            request.SetValueType(p.GetValueType());
            request.SetCurrentValue(static_cast<CrInt64u>(value));
            check(SetDeviceProperty(device,&request),"set property");done=true;
        });
        if(!done) throw std::runtime_error("Property unavailable or value outside live list");
    }
    std::vector<std::wstring> capture(const std::wstring& folder){
        auto state=observe();
        if(!state["static_ok"].cast<bool>()||!state["host_pair"].cast<bool>())
            throw std::runtime_error("Select still RAW+JPEG, sRGB and RAW+JPEG PC transfer to host");
        auto path=fs::absolute(folder).wstring();
        if(!state["single_shot"].cast<bool>())
            throw std::runtime_error("Select verified Single Shooting drive mode");
        // Use the camera filename, as in Sony's RemoteCli sample.
        std::wstring prefix;
        check(SetSaveInfo(device,path.data(),prefix.data(),-1),"host destination");
        {std::lock_guard guard(cb.lock);cb.files.clear();cb.events.clear();}
        auto props=state["properties"].cast<py::dict>();
        bool autofocus=false;
        if(props.contains("focus_mode")){
            auto focus=props["focus_mode"].cast<py::dict>();
            if(focus.contains("value")){
                int value=focus["value"].cast<int>();
                autofocus=value==CrFocus_AF_S||value==CrFocus_AF_C;
            }
        }
        CrDeviceProperty half;
        half.SetCode(CrDeviceProperty_S1);
        half.SetValueType(CrDataType_UInt16);
        auto release_half=[&]{
            half.SetCurrentValue(CrLockIndicator_Unlocked);
            return SetDeviceProperty(device,&half);
        };
        if(autofocus){
            half.SetCurrentValue(CrLockIndicator_Locked);
            check(SetDeviceProperty(device,&half),"shutter half press");
        }
        try{
            if(autofocus) std::this_thread::sleep_for(500ms);
            online();
            check(SendCommand(device,CrCommandId_Release,CrCommandParam_Down),"shutter down");
            std::this_thread::sleep_for(35ms);
            check(SendCommand(device,CrCommandId_Release,CrCommandParam_Up),"shutter up");
        }catch(...){
            if(autofocus) release_half();
            throw;
        }
        if(autofocus){
            std::this_thread::sleep_for(1s);
            check(release_half(),"shutter half release");
        }
        std::unique_lock guard(cb.lock);
        fs::path arw,jpg;
        auto ready=[&]{
            if(cb.status!=1) return true;
            for(auto& a:cb.files) for(auto& j:cb.files){
                if(a.stem()==j.stem() && !_wcsicmp(a.extension().c_str(),L".arw") &&
                   !_wcsicmp(j.extension().c_str(),L".jpg") && fs::is_regular_file(fs::path(path)/a)
                   && fs::is_regular_file(fs::path(path)/j) && fs::file_size(fs::path(path)/a)>0
                   && fs::file_size(fs::path(path)/j)>0){arw=a;jpg=j;return true;}
            }
            return false;
        };
        if(!cb.cv.wait_for(guard,60s,ready)||cb.status!=1||arw.empty()){
            std::ostringstream details;
            details<<"Incomplete RAW/JPEG transfer. Download callbacks: "<<cb.files.size();
            for(const auto& [type,code]:cb.events) details<<"; "<<type<<"=0x"<<std::hex<<code;
            throw std::runtime_error(details.str());
        }
        return {(fs::path(path)/arw).wstring(),(fs::path(path)/jpg).wstring()};
    }
};
void bind_device(py::module_& m){
    py::class_<Usb>(m,"UsbSession").def("observe",&Usb::observe).def("_set",&Usb::set)
        .def("_capture",&Usb::capture).def("close",&Usb::close);
    m.def("open_usb",[]{return std::make_unique<Usb>();});
}







