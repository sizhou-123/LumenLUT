#include "baked_lut.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <future>
#include <stdexcept>
#include <utility>

namespace sony {
namespace {

// Only used for lattice coordinates. Exact evaluations keep the original
// XYZ16 values, including negative RGB and recoverable values above white.
float encodedCoordinate(double linear) {
    constexpr int steps = 8192;
    static const auto table = [] {
        std::array<float, steps+1> t{};
        for (int i=0; i<=steps; ++i) {
            const double v = double(i)/steps;
            t[i] = float(v <= .0031308 ? 12.92*v : 1.055*std::pow(v,1./2.4)-.055);
        }
        return t;
    }();
    const double u = linear * steps;
    const int i = std::min(int(u), steps-1);
    return table[i] + float(u-i)*(table[i+1]-table[i]);
}
} // namespace

BakedColorLut BakedColorLut::bake(
    int gridSize,
    double rawScale,
    std::function<Pixel(Pixel)> evalFn,
    int workers,
    const std::atomic<bool>& cancelled
) {
    if (gridSize < 2 || gridSize > 129) {
        throw std::invalid_argument("Invalid baked LUT size");
    }
    BakedColorLut baked;
    baked.size_ = gridSize;
    if (!std::isfinite(rawScale) || rawScale < 0. || !evalFn)
        throw std::invalid_argument("Invalid baked LUT transform");
    baked.rawScale_ = rawScale;
    baked.exact_ = std::move(evalFn);
    const size_t totalNodes = static_cast<size_t>(gridSize) * gridSize * gridSize;
    baked.table_.resize(totalNodes);

    const double denom = static_cast<double>(gridSize - 1);
    const int workerCount = std::clamp(workers, 1, 8);

    auto bakeSlice = [&](int bStart, int bEnd) {
        for (int ib = bStart; ib < bEnd; ++ib) {
            if (cancelled.load()) throw std::runtime_error("Cancelled");
            const double sb = static_cast<double>(ib) / denom;
            for (int ig = 0; ig < gridSize; ++ig) {
                const double sg = static_cast<double>(ig) / denom;
                for (int ir = 0; ir < gridSize; ++ir) {
                    const Pixel encoded{ir/denom, sg, sb};
                    const Pixel out = baked.exact_(rawScale>0 ? decode(encoded,Space::Srgb) : encoded);
                    const size_t idx = (static_cast<size_t>(ib) * gridSize + ig) * gridSize + ir;
                    baked.table_[idx] = {float(std::clamp(out[0],0.,1.)), float(std::clamp(out[1],0.,1.)),
                                         float(std::clamp(out[2],0.,1.)), 0.f};
                }
            }
        }
    };

    if (workerCount == 1 || gridSize < 16) {
        bakeSlice(0, gridSize);
    } else {
        std::vector<std::future<void>> tasks;
        tasks.reserve(workerCount);
        for (int i = 0; i < workerCount; ++i) {
            const int b0 = gridSize * i / workerCount;
            const int b1 = gridSize * (i + 1) / workerCount;
            tasks.push_back(std::async(std::launch::async, bakeSlice, b0, b1));
        }
        for (auto& t : tasks) t.get();
    }
    baked.measureCurvature(cancelled);
    return baked;
}

void BakedColorLut::measureCurvature(const std::atomic<bool>& cancelled) {
    const int n = size_;
    if (n < 3) return;
    // All seven edge directions of the six tetrahedra, including diagonals
    // so a cross-channel term isn't invisible. Use one-sided differences
    // on grid faces. A shared vertex weight keeps cell transitions continuous.
    const int strides[] = {1, n, n*n, 1+n, 1+n*n, n+n*n, 1+n+n*n};
    for (int z=0; z<n; ++z) {
        if (cancelled.load()) throw std::runtime_error("Cancelled");
        for (int y=0; y<n; ++y) for (int x=0; x<n; ++x) {
            const int i=(z*n+y)*n+x;
            const int j=(std::clamp(z,1,n-2)*n + std::clamp(y,1,n-2))*n + std::clamp(x,1,n-2);
            const auto& center=table_[j];
            float peak=0.f;
            for (int d : strides) {
                const auto& m=table_[j-d];
                const auto& p=table_[j+d];
                peak=std::max({peak, std::abs(m.r+p.r-2.f*center.r), std::abs(m.g+p.g-2.f*center.g),
                               std::abs(m.b+p.b-2.f*center.b)});
            }
            table_[i].curvature=std::min(18.f,255.f*peak);
        }
    }
}

Pixel BakedColorLut::lookup(float r, float g, float b, Pixel original) const {
    const int n=size_;
    const float scale=float(n-1);
    const float x=r*scale, y=g*scale, z=b*scale;
    const int ix=std::min(int(x),n-2), iy=std::min(int(y),n-2), iz=std::min(int(z),n-2);
    struct Axis { float f; int stride; };
    Axis u{x-ix,1}, v{y-iy,n}, w{z-iz,n*n};
    if (v.f>u.f) std::swap(u,v);
    if (w.f>v.f) std::swap(v,w);
    if (v.f>u.f) std::swap(u,v);
    const Node* base=table_.data()+(iz*n+iy)*n+ix;
    const Node& a=base[0];
    const Node& p=base[u.stride];
    const Node& q=base[u.stride+v.stride];
    const Node& d=base[1+n+n*n];
    auto mix = [&](float av, float pv, float qv, float dv) {
        return av+u.f*(pv-av)+v.f*(qv-pv)+w.f*(dv-qv);
    };
    // Score in 8-bit levels of second difference, not output error. For
    // a quadratic, the edge midpoint error is one eighth of this score.
    constexpr float refineStart=5.f, refineFull=9.f;
    float risk=mix(a.curvature,p.curvature,q.curvature,d.curvature);
    if (rawScale_>0.) {
        // Outside the RGB cube we evaluate exactly. Fade the last quarter
        // cell to that same result to avoid seams at white or channel zero.
        const float edge=std::min({x,y,z,scale-x,scale-y,scale-z});
        risk=std::max(risk,refineFull-4.f*(refineFull-refineStart)*edge);
    }
    if (risk>=refineFull) return exact_(original);
    Pixel result{mix(a.r,p.r,q.r,d.r),mix(a.g,p.g,q.g,d.g),mix(a.b,p.b,q.b,d.b)};
    if (risk>refineStart) {
        const Pixel exact=exact_(original);
        const double t=(risk-refineStart)/(refineFull-refineStart);
        const double alpha=t*t*(3.-2.*t);
        for (int i=0; i<3; ++i) result[i]+=alpha*(exact[i]-result[i]);
    }
    return result;
}

Pixel BakedColorLut::applyUnitFloat(float r, float g, float b) const {
    r=std::clamp(r,0.f,1.f);
    g=std::clamp(g,0.f,1.f);
    b=std::clamp(b,0.f,1.f);
    return lookup(r,g,b,{r,g,b});
}

Pixel BakedColorLut::applyRgb8(unsigned char r, unsigned char g, unsigned char b) const {
    constexpr float f=1.f/255.f;
    return lookup(r*f,g*f,b*f,{r/255.,g/255.,b/255.});
}

Pixel BakedColorLut::applyRaw16(unsigned short x, unsigned short y, unsigned short z) const {
    const Pixel xyz{x/65535.*rawScale_, y/65535.*rawScale_, z/65535.*rawScale_};
    const Pixel c=xyzToLinearSrgb(xyz);
    for (double ch:c) if (ch<0. || ch>1.) return exact_(xyz);
    return lookup(encodedCoordinate(c[0]),encodedCoordinate(c[1]),encodedCoordinate(c[2]),xyz);
}

}  // namespace sony
