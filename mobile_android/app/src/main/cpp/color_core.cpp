#include "color_core.h"
#include <algorithm>
#include <cmath>
#include <set>
#include <sstream>
#include <stdexcept>
#include <string>
namespace sony {
namespace {
void finite(Pixel p) {
    for (double v : p) if (!std::isfinite(v)) throw std::invalid_argument("Nonfinite pixel");
}
double wrapAngleDiff(double a, double b) {
    constexpr double pi = 3.14159265358979323846;
    double d = std::fmod(a - b + pi, 2.0 * pi);
    if (d < 0.0) d += 2.0 * pi;
    return d - pi;
}
double smoothstepUnit(double edge0, double edge1, double x) {
    if (edge1 <= edge0) return x >= edge1 ? 1.0 : 0.0;
    const double t = std::clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}
double srgbToLinearScalar(double v) {
    v = std::clamp(v, 0.0, 1.0);
    return v <= 0.04045 ? v / 12.92 : std::pow((v + 0.055) / 1.055, 2.4);
}
double linearToSrgbScalar(double v) {
    v = std::clamp(v, 0.0, 1.0);
    return v <= 0.0031308 ? 12.92 * v : 1.055 * std::pow(v, 1.0 / 2.4) - 0.055;
}
Pixel srgbToOklabTriple(Pixel rgb) {
    const double lr = srgbToLinearScalar(rgb[0]), lg = srgbToLinearScalar(rgb[1]), lb = srgbToLinearScalar(rgb[2]);
    const double l_ = std::cbrt(std::max(0.0, 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb));
    const double m_ = std::cbrt(std::max(0.0, 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb));
    const double s_ = std::cbrt(std::max(0.0, 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb));
    return {
        std::clamp(0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_, 0.0, 1.0),
        1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
        0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086758033 * s_
    };
}
Pixel oklabToSrgbGamutSafe(double L, double a, double b) {
    const double ol = L + 0.3963377774 * a + 0.2158037573 * b;
    const double om = L - 0.1055613458 * a - 0.0638541728 * b;
    const double os = L - 0.0894841775 * a - 1.2914855480 * b;
    const double l3 = ol * ol * ol, m3 = om * om * om, s3 = os * os * os;
    double r = +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3;
    double g = -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3;
    double bl = -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3;
    const double neutral = std::clamp(L * L * L, 0.0, 1.0);
    double t = 1.0;
    for (double ch : {r, g, bl}) {
        if (ch < 0.0 && neutral > ch) t = std::min(t, neutral / (neutral - ch));
        else if (ch > 1.0 && ch > neutral) t = std::min(t, (1.0 - neutral) / (ch - neutral));
    }
    r = std::clamp(neutral + t * (r - neutral), 0.0, 1.0);
    g = std::clamp(neutral + t * (g - neutral), 0.0, 1.0);
    bl = std::clamp(neutral + t * (bl - neutral), 0.0, 1.0);
    return {linearToSrgbScalar(r), linearToSrgbScalar(g), linearToSrgbScalar(bl)};
}
Pixel multiply(const double m[3][3], Pixel p) {
    Pixel result{};
    for (int i=0;i<3;++i) for (int j=0;j<3;++j) result[i]+=m[i][j]*p[j];
    return result;
}
// Matrices match colour-science's existing Windows reference.
const double srgb[3][3]={{.4124,.3576,.1805},{.2126,.7152,.0722},{.0193,.1192,.9505}};
const double srgbInverse[3][3]={{3.240625477320053,-1.537207972210319,-.498628598698248},{-.968930714729319,1.875756060885241,.041517523842954},{.055710120445511,-.204021050598487,1.056995942254388}};
const double rec709[3][3]={{.41239079926595934,.35758433938387796,.1804807884018343},{.2126390058715103,.7151686787677559,.07219231536073371},{.019330818715591825,.11919477979462595,.9505321522496606}};
const double rec709Inverse[3][3]={{3.2409699419045226,-1.537383177570094,-.49861076029300344},{-.9692436362808798,1.8759675015077206,.04155505740717563},{.05563007969699364,-.20397695888897655,1.0569715142428786}};
const double cine[3][3]={{.599083920758,.248925516115,.102446490179},{.215075820116,.885068501744,-.10014432186},{-.032065849545,-.027658390679,1.14878199098}};
const double cineInverse[3][3]={{1.8467789693,-.525986123,-.210545211},{-.4441532629,1.2594429028,.1493999729},{.0408554212,.0156408893,.8682072487}};
}
Cube Cube::read(std::istream& stream) {
    Cube cube;
    std::set<std::string> headers;
    std::string line;
    while(std::getline(stream,line)) {
        if(line.compare(0,3,"\xef\xbb\xbf")==0) line.erase(0,3);
        line=line.substr(0,line.find('#'));
        std::istringstream row(line);
        std::string key;
        if(!(row>>key)) continue;
        if(key=="TITLE" || key=="LUT_3D_SIZE" || key=="DOMAIN_MIN" || key=="DOMAIN_MAX") {
            if(!cube.table.empty() || !headers.insert(key).second) throw std::invalid_argument("Repeated or misplaced CUBE header");
            if(key=="TITLE") continue;
            if(key=="LUT_3D_SIZE") {
                if(!(row>>cube.size) || cube.size<2 || cube.size>129) throw std::invalid_argument("CUBE size must be 2..129");
            } else {
                Pixel& value=key=="DOMAIN_MIN"?cube.minimum:cube.maximum;
                if(!(row>>value[0]>>value[1]>>value[2])) throw std::invalid_argument("Invalid domain");
                finite(value);
            }
        } else {
            if(!cube.size) throw std::invalid_argument("Missing 3D LUT size");
            std::istringstream values(line);
            Pixel value;
            if(!(values>>value[0]>>value[1]>>value[2])) throw std::invalid_argument("Expected RGB triple");
            finite(value);
            std::string extra;
            if(values>>extra) throw std::invalid_argument("Extra CUBE data");
            cube.table.push_back(value);
            if(cube.table.size()>static_cast<size_t>(cube.size)*cube.size*cube.size) throw std::invalid_argument("Excess CUBE rows");
            continue;
        }
        std::string extra;
        if(row>>extra) throw std::invalid_argument("Extra header data");
    }
    if(cube.table.size()!=static_cast<size_t>(cube.size)*cube.size*cube.size || !cube.size) throw std::invalid_argument("Wrong CUBE row count");
    for(int c=0;c<3;++c) if(!(cube.maximum[c]>cube.minimum[c])) throw std::invalid_argument("Invalid domain bounds");
    return cube;
}
Pixel Cube::apply(Pixel rgb) const {
    finite(rgb);
    std::array<int,3> low{},order{0,1,2};
    Pixel fraction;
    for(int c=0;c<3;++c) {
        double x=std::clamp((rgb[c]-minimum[c])/(maximum[c]-minimum[c]),0.0,1.0)*(size-1);
        low[c]=std::min(static_cast<int>(x),size-2);
        fraction[c]=x-low[c];
    }
    // Stable sorting network for three axes, without per-pixel heap allocation.
    if(fraction[order[1]]>fraction[order[0]]) std::swap(order[0],order[1]);
    if(fraction[order[2]]>fraction[order[1]]) std::swap(order[1],order[2]);
    if(fraction[order[1]]>fraction[order[0]]) std::swap(order[0],order[1]);
    auto vertex=[&](){return table.at((low[2]*size+low[1])*size+low[0]);};
    Pixel result=vertex(),previous=result;
    for(int axis:order) {
        ++low[axis];
        Pixel current=vertex();
        for(int c=0;c<3;++c) result[c]+=fraction[axis]*(current[c]-previous[c]);
        previous=current;
    }
    return result;
}
Pixel encode(Pixel xyz, Space space) {
    if(space!=Space::Srgb && space!=Space::Slog3 && space!=Space::Gamma24) throw std::invalid_argument("Unknown color space");
    finite(xyz);
    Pixel rgb=multiply(space==Space::Slog3?cineInverse:(space==Space::Gamma24?rec709Inverse:srgbInverse),xyz);
    for(double& v:rgb) {
        if(space==Space::Slog3) v=v>=.01125?(420+std::log10((v+.01)/.19)*261.5)/1023:(v*(171.2102946929-95)/.01125+95)/1023;
        else if(space==Space::Gamma24) v=std::pow(std::max(v,0.0),1/2.4);
        else v=v<=.0031308?12.92*v:1.055*std::pow(v,1/2.4)-.055;
    }
    return rgb;
}
Pixel decode(Pixel rgb, Space space) {
    if(space!=Space::Srgb && space!=Space::Slog3 && space!=Space::Gamma24) throw std::invalid_argument("Unknown color space");
    finite(rgb);
    for(double& v:rgb) {
        if(space==Space::Slog3) v=v>=171.2102946929/1023?std::pow(10,(v*1023-420)/261.5)*.19-.01:(v*1023-95)*.01125/(171.2102946929-95);
        else if(space==Space::Gamma24) v=std::pow(std::max(v,0.0),2.4);
        else v=v<=.04045?v/12.92:std::pow((v+.055)/1.055,2.4);
    }
    return multiply(space==Space::Slog3?cine:(space==Space::Gamma24?rec709:srgb),rgb);
}
Pixel decodeSrgb8(unsigned char red,unsigned char green,unsigned char blue) {
    static const auto linear=[] {
        std::array<double,256> values{};
        for(int i=0;i<256;++i) {
            const double v=i/255.0;
            values[i]=v<=.04045?v/12.92:std::pow((v+.055)/1.055,2.4);
        }
        return values;
    }();
    return multiply(srgb,{linear[red],linear[green],linear[blue]});
}
Pixel adjustTone(Pixel rgb,double contrast,double saturation) {
    if(!std::isfinite(contrast)||contrast<0.5||contrast>1.5||!std::isfinite(saturation)||saturation<0||saturation>2)
        throw std::invalid_argument("Invalid tone adjustments");
    finite(rgb);
    if(contrast==1 && saturation==1) return rgb;
    for(double& v:rgb) v=(v-.5)*contrast+.5;
    const double luma=.2126*rgb[0]+.7152*rgb[1]+.0722*rgb[2];
    for(double& v:rgb) v=std::clamp(luma+(v-luma)*saturation,0.0,1.0);
    return rgb;
}
std::optional<Matrix3> invertMatrix(const Matrix3& m) {
    const double a=m[0][0],b=m[0][1],c=m[0][2];
    const double d=m[1][0],e=m[1][1],f=m[1][2];
    const double g=m[2][0],h=m[2][1],i=m[2][2];
    const double c00=e*i-f*h, c01=-(d*i-f*g), c02=d*h-e*g;
    const double c10=-(b*i-c*h), c11=a*i-c*g, c12=-(a*h-b*g);
    const double c20=b*f-c*e, c21=-(a*f-c*d), c22=a*e-b*d;
    const double det=a*c00+b*c01+c*c02;
    if(!std::isfinite(det) || std::abs(det)<1e-12) return std::nullopt;
    const double invDet=1.0/det;
    return Matrix3{{
        {c00*invDet, c10*invDet, c20*invDet},
        {c01*invDet, c11*invDet, c21*invDet},
        {c02*invDet, c12*invDet, c22*invDet}
    }};
}
Pixel applyMatrix(const Matrix3& m, Pixel p) {
    Pixel result{};
    for(int i=0;i<3;++i) for(int j=0;j<3;++j) result[i]+=m[i][j]*p[j];
    return result;
}
Pixel whitePointForTemperature(double temperature, double tint) {
    if(!std::isfinite(temperature)||temperature<2000||temperature>10000||!std::isfinite(tint)||std::abs(tint)>100)
        throw std::invalid_argument("Invalid white balance");
    auto kangXy=[](double t) -> std::pair<double,double> {
        const double x=t<=4000 ? -.2661239e9/(t*t*t)-.2343580e6/(t*t)+.8776956e3/t+.179910
                               : -3.0258469e9/(t*t*t)+2.1070379e6/(t*t)+.2226347e3/t+.240390;
        const double y=t<=2222 ? -1.1063814*x*x*x-1.34811020*x*x+2.18555832*x-.20219683
                               : (t<=4000 ? -.9549476*x*x*x-1.37418593*x*x+2.09137015*x-.16748867
                                          : 3.0817580*x*x*x-5.87338670*x*x+3.75112997*x-.37001483);
        return {x,y};
    };
    auto [x,y]=kangXy(temperature);
    if(tint!=0.0) {
        auto toUv=[](double cx,double cy) -> std::pair<double,double> {
            const double denom=-2.0*cx+12.0*cy+3.0;
            return {4.0*cx/denom,6.0*cy/denom};
        };
        const double dt = (temperature >= 10000.0 || (temperature > 3999.0 && temperature <= 4000.0)) ? -1.0 : 1.0;
        const auto [x2,y2]=kangXy(temperature+dt);
        const auto [u0,v0]=toUv(x,y);
        const auto [u1,v1]=toUv(x2,y2);
        const double du=(u1-u0)*dt, dv=(v1-v0)*dt;
        const double len=std::hypot(dv,-du);
        if(len>1e-12) {
            const double duv=tint*0.0005;
            const double u=u0+duv*(dv/len);
            const double v=v0+duv*(-du/len);
            const double denom=2.0*u-8.0*v+4.0;
            if(std::abs(denom)>1e-9) {
                x=std::clamp(3.0*u/denom,0.01,0.85);
                y=std::clamp(2.0*v/denom,0.05,0.85);
            }
        }
    }
    const double z=std::max(0.01,1.0-x-y);
    return {x/y,1.0,z/y};
}
Pixel jpegReferenceWhite() {
    static const Pixel ref = whitePointForTemperature(6500.0, 0.0);
    return ref;
}
Matrix3 bradfordAdaptation(Pixel sourceWhite, Pixel destinationWhite) {
    finite(sourceWhite);
    finite(destinationWhite);
    for(int i=0;i<3;++i) {
        if(!(sourceWhite[i]>0.0) || !(destinationWhite[i]>0.0))
            throw std::invalid_argument("White point components must be positive");
    }
    if(sourceWhite==destinationWhite) return Matrix3{{{1,0,0},{0,1,0},{0,0,1}}};
    static const Matrix3 bradford{{
        { 0.8951,  0.2664, -0.1614},
        {-0.7502,  1.7135,  0.0367},
        { 0.0389, -0.0685,  1.0296}
    }};
    static const Matrix3 bradfordInv{{
        { 0.9869929054667123, -0.1470542564209901,  0.1599626516637512},
        { 0.4323052697233945,  0.5183602715367776,  0.0492912282128556},
        {-0.0085286645751773,  0.0400428216540849,  0.9684866957875502}
    }};
    const Pixel lmsSrc=applyMatrix(bradford,sourceWhite);
    const Pixel lmsDst=applyMatrix(bradford,destinationWhite);
    for(int i=0;i<3;++i) {
        if(std::abs(lmsSrc[i])<1e-12) throw std::invalid_argument("Degenerate source white");
    }
    const Pixel scale{lmsDst[0]/lmsSrc[0],lmsDst[1]/lmsSrc[1],lmsDst[2]/lmsSrc[2]};
    Matrix3 result{};
    for(int i=0;i<3;++i) {
        for(int j=0;j<3;++j) {
            result[i][j]=
                bradfordInv[i][0]*scale[0]*bradford[0][j]+
                bradfordInv[i][1]*scale[1]*bradford[1][j]+
                bradfordInv[i][2]*scale[2]*bradford[2][j];
        }
    }
    return result;
}
Pixel adjustTone(Pixel rgb,double contrast,double saturation,double vibrance,double colorDensity,PipelineVersion version) {
    if(version!=PipelineVersion::V1 && version!=PipelineVersion::V2)
        throw std::invalid_argument("Unknown pipeline version");
    if(!std::isfinite(vibrance)||vibrance<-1.0||vibrance>1.0||!std::isfinite(colorDensity)||colorDensity<0.0||colorDensity>1.0)
        throw std::invalid_argument("Invalid advanced tone adjustments");
    if(version==PipelineVersion::V1) return adjustTone(rgb,contrast,saturation);
    if(!std::isfinite(contrast)||contrast<0.5||contrast>1.5||!std::isfinite(saturation)||saturation<0||saturation>2)
        throw std::invalid_argument("Invalid tone adjustments");
    finite(rgb);
    if(contrast==1.0 && saturation==1.0 && vibrance==0.0 && colorDensity==0.0) return rgb;
    if(contrast>1.0) {
        const double k=(contrast-1.0)*9.6;
        if(k>1e-6) {
            const double s0=1.0/(1.0+std::exp(0.5*k));
            const double span=1.0-2.0*s0;
            for(double& v:rgb) {
                const double x=std::clamp(v,0.0,1.0);
                const double sx=1.0/(1.0+std::exp(-k*(x-0.5)));
                v=std::clamp((sx-s0)/span,0.0,1.0);
            }
        }
    } else if(contrast<1.0) {
        constexpr double twoPi=6.28318530717958647692;
        const double a=(1.0-contrast)*0.14;
        for(double& v:rgb) {
            const double x=std::clamp(v,0.0,1.0);
            v=std::clamp(x+a*std::sin(twoPi*x),0.0,1.0);
        }
    }
    if(saturation==1.0 && vibrance==0.0 && colorDensity==0.0) return rgb;
    auto srgbToLinear=[](double v) {
        v=std::clamp(v,0.0,1.0);
        return v<=0.04045 ? v/12.92 : std::pow((v+0.055)/1.055,2.4);
    };
    auto linearToSrgb=[](double v) {
        v=std::clamp(v,0.0,1.0);
        return v<=0.0031308 ? 12.92*v : 1.055*std::pow(v,1.0/2.4)-0.055;
    };
    const double lr=srgbToLinear(rgb[0]), lg=srgbToLinear(rgb[1]), lb=srgbToLinear(rgb[2]);
    const double l_=std::cbrt(std::max(0.0,0.4122214708*lr+0.5363325363*lg+0.0514459929*lb));
    const double m_=std::cbrt(std::max(0.0,0.2119034982*lr+0.6806995451*lg+0.1073969566*lb));
    const double s_=std::cbrt(std::max(0.0,0.0883024619*lr+0.2817188376*lg+0.6299787005*lb));
    double L=std::clamp(0.2104542553*l_+0.7936177850*m_-0.0040720468*s_,0.0,1.0);
    double a=1.9779984951*l_-2.4285922050*m_+0.4505937099*s_;
    double b=0.0259040371*l_+0.7827717662*m_-0.8086758033*s_;
    if(saturation==0.0) {
        const double mono=linearToSrgb(L*L*L);
        return {mono,mono,mono};
    }
    const double chroma=std::hypot(a,b);
    if(chroma>1e-8) {
        double vibScale=1.0;
        if(vibrance!=0.0) {
            const double lowChromaWeight=1.0-std::clamp(chroma/0.32,0.0,1.0);
            double skinProtect=1.0;
            if(vibrance>0.0) {
                const double dHue=wrapAngleDiff(std::atan2(b,a),0.85);
                skinProtect=1.0-0.65*std::exp(-(dHue*dHue)/(2.0*0.35*0.35));
            }
            vibScale=1.0+vibrance*(0.35+0.65*lowChromaWeight)*skinProtect;
        }
        const double chromaScale=std::max(0.0,saturation*vibScale);
        a*=chromaScale;
        b*=chromaScale;
        if(colorDensity>0.0) {
            const double newChroma=chroma*chromaScale;
            const double densityWeight=std::min(1.0,newChroma/0.22);
            L=std::clamp(L*(1.0-colorDensity*0.55*densityWeight*(1.0-0.30*L)),0.0,1.0);
        }
    }
    const double ol=L+0.3963377774*a+0.2158037573*b;
    const double om=L-0.1055613458*a-0.0638541728*b;
    const double os=L-0.0894841775*a-1.2914855480*b;
    const double l3=ol*ol*ol, m3=om*om*om, s3=os*os*os;
    double r=+4.0767416621*l3-3.3077115913*m3+0.2309699292*s3;
    double g=-1.2684380046*l3+2.6097574011*m3-0.3413193965*s3;
    double bl=-0.0041960863*l3-0.7034186147*m3+1.7076147010*s3;
    const double neutral=std::clamp(L*L*L,0.0,1.0);
    double t=1.0;
    for(double ch:{r,g,bl}) {
        if(ch<0.0 && neutral>ch) t=std::min(t,neutral/(neutral-ch));
        else if(ch>1.0 && ch>neutral) t=std::min(t,(1.0-neutral)/(ch-neutral));
    }
    r=std::clamp(neutral+t*(r-neutral),0.0,1.0);
    g=std::clamp(neutral+t*(g-neutral),0.0,1.0);
    bl=std::clamp(neutral+t*(bl-neutral),0.0,1.0);
    return {linearToSrgb(r),linearToSrgb(g),linearToSrgb(bl)};
}
Pixel render(Pixel xyz,const Cube& cube,Space input,Space output,double strength,double ev) {
    if(input!=Space::Srgb && input!=Space::Slog3) throw std::invalid_argument("Unsupported input space");
    if(output!=Space::Srgb && output!=Space::Gamma24) throw std::invalid_argument("Unsupported output space");
    if(!std::isfinite(strength)||strength<0||strength>1||!std::isfinite(ev)||std::abs(ev)>16) throw std::invalid_argument("Invalid rendering parameters");
    const double exposure=std::exp2(ev);
    for(double& v:xyz) v*=exposure;
    Pixel base=encode(xyz,Space::Srgb);
    if(strength==0) {
        for(double& v:base) v=std::clamp(v,0.0,1.0);
        return base;
    }
    Pixel look=cube.apply(input==Space::Srgb?base:encode(xyz,input));
    if(output!=Space::Srgb) look=encode(decode(look,output),Space::Srgb);
    for(int c=0;c<3;++c) base[c]=(1-strength)*std::clamp(base[c],0.0,1.0)+strength*std::clamp(look[c],0.0,1.0);
    return base;
}
Pixel compressGamutLinear(Pixel xyz, Space workingSpace, double strength) {
    finite(xyz);
    if(!std::isfinite(strength)||strength<0.0||strength>1.0)
        throw std::invalid_argument("Invalid gamut compression strength");
    if(strength<=1e-6) return xyz;
    const auto& toRgb = (workingSpace==Space::Slog3) ? cineInverse : (workingSpace==Space::Gamma24 ? rec709Inverse : srgbInverse);
    const auto& toXyz = (workingSpace==Space::Slog3) ? cine : (workingSpace==Space::Gamma24 ? rec709 : srgb);
    Pixel rgb=multiply(toRgb, xyz);
    const double ach=std::max({rgb[0],rgb[1],rgb[2]});
    if(ach<=1e-9) return {0.0,0.0,0.0};
    const double threshold=1.0-0.08*strength;
    const double span=1.0-threshold;
    bool changed=false;
    for(int c=0;c<3;++c) {
        const double dist=(ach-rgb[c])/ach;
        if(dist>threshold) {
            const double excess=(dist-threshold)/span;
            const double compressed=threshold+span*(excess/(1.0+excess));
            rgb[c]=ach*(1.0-compressed);
            changed=true;
        }
    }
    return changed ? multiply(toXyz, rgb) : xyz;
}
Pixel applyHighlightRolloff(Pixel linearRgb, double strength) {
    finite(linearRgb);
    if(!std::isfinite(strength)||strength<0.0||strength>1.0)
        throw std::invalid_argument("Invalid highlight rolloff strength");
    if(strength<=1e-6) {
        return {std::clamp(linearRgb[0],0.0,1.0), std::clamp(linearRgb[1],0.0,1.0), std::clamp(linearRgb[2],0.0,1.0)};
    }
    const double knee=0.88-0.28*strength;
    const double head=std::max(1e-6, 1.0-knee);
    const double peak=std::max({linearRgb[0],linearRgb[1],linearRgb[2],0.0});
    if(peak>knee) {
        const double luma=std::max(0.0, 0.2126*linearRgb[0]+0.7152*linearRgb[1]+0.0722*linearRgb[2]);
        const double over=(peak-knee)/((peak-knee)+head);
        const double desat=std::clamp(0.55*strength*over, 0.0, 0.75);
        for(double& ch:linearRgb) ch=ch+(luma-ch)*desat;
    }
    Pixel out{};
    for(int c=0;c<3;++c) {
        const double x=std::max(0.0, linearRgb[c]);
        if(x<=knee) out[c]=x;
        else {
            const double d=x-knee;
            out[c]=std::clamp(knee+head*(d/(d+head)), 0.0, 1.0);
        }
    }
    return out;
}
Pixel renderV2(Pixel xyz,const Cube& cube,Space input,Space output,double strength,double ev,double gamutCompression,double highlightRolloff) {
    if(input!=Space::Srgb && input!=Space::Slog3) throw std::invalid_argument("Unsupported input space");
    if(output!=Space::Srgb && output!=Space::Gamma24) throw std::invalid_argument("Unsupported output space");
    if(!std::isfinite(strength)||strength<0||strength>1||!std::isfinite(ev)||std::abs(ev)>16||
       !std::isfinite(gamutCompression)||gamutCompression<0||gamutCompression>1||
       !std::isfinite(highlightRolloff)||highlightRolloff<0||highlightRolloff>1)
        throw std::invalid_argument("Invalid rendering parameters");
    const double exposure=std::exp2(ev);
    for(double& v:xyz) v*=exposure;
    if(gamutCompression>0.0) xyz=compressGamutLinear(xyz, input, gamutCompression);
    const Pixel baseLin=applyHighlightRolloff(multiply(srgbInverse, xyz), highlightRolloff);
    const Pixel base{linearToSrgbScalar(baseLin[0]), linearToSrgbScalar(baseLin[1]), linearToSrgbScalar(baseLin[2])};
    if(strength==0.0) return base;
    Pixel look;
    if(input==Space::Srgb) {
        look=cube.apply(base);
        if(output!=Space::Srgb) look=encode(decode(look,output),Space::Srgb);
    } else {
        look=cube.apply(encode(xyz, Space::Slog3));
        if(highlightRolloff>0.0) {
            auto srgbToLinUnclamped=[](double v) {
                v=std::max(0.0, v);
                return v<=0.04045 ? v/12.92 : std::pow((v+0.055)/1.055, 2.4);
            };
            const Pixel lookLin=(output!=Space::Srgb)
                ? multiply(srgbInverse, decode(look, output))
                : Pixel{srgbToLinUnclamped(look[0]), srgbToLinUnclamped(look[1]), srgbToLinUnclamped(look[2])};
            const Pixel rolled=applyHighlightRolloff(lookLin, highlightRolloff);
            look={linearToSrgbScalar(rolled[0]), linearToSrgbScalar(rolled[1]), linearToSrgbScalar(rolled[2])};
        } else if(output!=Space::Srgb) {
            look=encode(decode(look,output),Space::Srgb);
        }
    }
    Pixel out{};
    for(int c=0;c<3;++c) out[c]=(1.0-strength)*base[c]+strength*std::clamp(look[c],0.0,1.0);
    return out;
}
Pixel applyMemoryHsl(Pixel srgb, const MemoryHsl& hsl) {
    finite(srgb);
    if(hsl.isNeutral()) return srgb;
    auto validateBand=[](const HslBand& b){
        if(!std::isfinite(b.hue)||b.hue<-1.0||b.hue>1.0||
           !std::isfinite(b.saturation)||b.saturation<-1.0||b.saturation>1.0||
           !std::isfinite(b.luminance)||b.luminance<-1.0||b.luminance>1.0)
            throw std::invalid_argument("Invalid HSL parameters");
    };
    validateBand(hsl.skin); validateBand(hsl.sky); validateBand(hsl.foliage);
    const Pixel lab=srgbToOklabTriple(srgb);
    double L=lab[0], a=lab[1], b=lab[2];
    const double chroma=std::hypot(a,b);
    const double chromaGuard=smoothstepUnit(0.015, 0.055, chroma);
    if(chromaGuard<=1e-6) return srgb;
    const double hue=std::atan2(b,a);
    constexpr double pi=3.14159265358979323846;
    auto bandWeight=[&](double center, double halfWidth) {
        const double d=std::abs(wrapAngleDiff(hue, center));
        if(d>=halfWidth) return 0.0;
        return 0.5*(1.0+std::cos(pi*d/halfWidth));
    };
    const double wSkin=bandWeight(0.84, 0.56);
    const double wFoliage=bandWeight(2.40, 0.70);
    const double wSky=bandWeight(-1.95, 0.72);
    const double totalW=wSkin+wFoliage+wSky;
    if(totalW<=1e-6) return srgb;
    const double norm=totalW>1.0 ? 1.0/totalW : 1.0;
    const double dHueRad=(wSkin*hsl.skin.hue + wFoliage*hsl.foliage.hue + wSky*hsl.sky.hue)*norm*0.436332*chromaGuard;
    const double satShift=(wSkin*hsl.skin.saturation + wFoliage*hsl.foliage.saturation + wSky*hsl.sky.saturation)*norm*0.65*chromaGuard;
    const double lumShift=(wSkin*hsl.skin.luminance + wFoliage*hsl.foliage.luminance + wSky*hsl.sky.luminance)*norm*0.18*chromaGuard;
    const double cosH=std::cos(dHueRad), sinH=std::sin(dHueRad);
    const double satMul=std::max(0.0, 1.0+satShift);
    const double ra=(a*cosH - b*sinH)*satMul;
    const double rb=(a*sinH + b*cosH)*satMul;
    L=std::clamp(L + lumShift*(1.0-0.30*std::abs(L-0.5)), 0.0, 1.0);
    return oklabToSrgbGamutSafe(L, ra, rb);
}
Pixel applyLocalHighlightsShadows(Pixel srgb, double baseLuma, double highlights, double shadows) {
    finite(srgb);
    if(!std::isfinite(highlights)||highlights<-1.0||highlights>1.0||
       !std::isfinite(shadows)||shadows<-1.0||shadows>1.0)
        throw std::invalid_argument("Invalid highlights/shadows parameters");
    if(std::abs(highlights)<=1e-6 && std::abs(shadows)<=1e-6) return srgb;
    const Pixel lab=srgbToOklabTriple(srgb);
    const double lRef=std::clamp(baseLuma, 0.0, 1.0);
    const double hiWeight=std::pow(smoothstepUnit(0.42, 0.95, lRef), 1.2);
    const double shWeight=std::pow(1.0-smoothstepUnit(0.04, 0.56, lRef), 1.2);
    const double deltaL=highlights*0.24*hiWeight*(1.0-lab[0]*0.35) +
                        shadows*0.28*shWeight*(1.0-lab[0]*0.50);
    const double newL=std::clamp(lab[0]+deltaL, 0.0, 1.0);
    const double chromaScale=std::clamp(1.0+0.12*deltaL, 0.75, 1.25);
    return oklabToSrgbGamutSafe(newL, lab[1]*chromaScale, lab[2]*chromaScale);
}
}
