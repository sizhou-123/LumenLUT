#include <pybind11/pybind11.h>
namespace py = pybind11;
#ifdef WITH_SONY_SDK
void bind_device(py::module_&);
#endif
PYBIND11_MODULE(sony_crsdk_bridge, m) {
    m.doc() = "Sony LUT Studio Windows USB bridge";
#ifdef WITH_SONY_SDK
    m.attr("sdk_enabled") = true;
    bind_device(m);
#else
    m.attr("sdk_enabled") = false;
    m.def("open_usb", [] {
        throw std::runtime_error("UNVERIFIED_ON_HARDWARE: rebuild with official Sony CrSDK");
    });
#endif
}
