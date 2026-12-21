#pragma once
#include "color_core.h"
#include <libraw/libraw.h>
#include <memory>
#include <string>
#include <atomic>
namespace sony {
struct RawImage {
    std::unique_ptr<libraw_processed_image_t, void(*)(libraw_processed_image_t*)> pixels{nullptr, LibRaw::dcraw_clear_mem};
    std::string make;
    std::string model;
    int originalFlip = 0;
    time_t timestamp=0;
    Pixel asShotWhite = d65White;
    double linearScale = 1.0;
};
RawImage decodeRaw(const std::string& path, double temperature=0, double tint=0, const std::atomic<bool>* cancelled=nullptr, bool draft=false, bool highlightRecovery=false);
}
