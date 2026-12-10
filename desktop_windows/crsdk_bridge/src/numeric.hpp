#pragma once
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <span>
#include <vector>

struct Layout {
    unsigned width{};
    bool signed_value{};
    bool range{};
};

// SDK scalar slots are 64-bit; only the declared low bytes belong to the value.
inline int64_t numeric(uint64_t bits, Layout layout) {
    if (!layout.width || layout.width>4) return static_cast<int64_t>(bits);
    const uint64_t modulus=uint64_t{1}<<(8*layout.width);
    const int64_t value=static_cast<int64_t>(bits & (modulus-1));
    return layout.signed_value && static_cast<uint64_t>(value)>=modulus/2
        ? value-static_cast<int64_t>(modulus) : value;
}
inline std::vector<int64_t> options(std::span<const uint8_t> bytes, Layout layout) {
    if (!layout.width || layout.width>4 || bytes.empty() || bytes.size()%layout.width ||
        bytes.size()/layout.width>65536) return {};
    std::vector<int64_t> values;
    for(size_t i=0;i<bytes.size();i+=layout.width) {
        uint64_t bits=0;
        std::memcpy(&bits,bytes.data()+i,layout.width);
        values.push_back(numeric(bits,layout));
    }
    if (!layout.range) {
        std::sort(values.begin(),values.end());
        values.erase(std::unique(values.begin(),values.end()),values.end());
        return values;
    }
    if(values.size()!=3) return {};
    const auto low=values[0],high=values[1],step=values[2];
    if(step<=0 || high<low || (high-low)/step>=65536) return {};
    values.clear();
    for(auto v=low;v<=high;v+=step) values.push_back(v);
    return values;
}
