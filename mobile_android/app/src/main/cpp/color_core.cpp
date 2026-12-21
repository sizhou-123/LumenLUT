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
// At fixed OKLab L and hue, each linear channel is cubic in chroma.
// Test in linear light, before the transfer function can hide excursions.
Pixel linearAtChroma(double L, const Pixel& d, double t) {
    const double l=L+t*d[0], m=L+t*d[1], s=L+t*d[2];
    const double l3=l*l*l, m3=m*m*m, s3=s*s*s;
    return { 4.0767416621*l3 - 3.3077115913*m3 + 0.2309699292*s3,
            -1.2684380046*l3 + 2.6097574011*m3 - 0.3413193965*s3,
            -0.0041960863*l3 - 0.7034186147*m3 + 1.7076147010*s3};
}

double gamutMargin(Pixel c, double blueRelief) {
    return std::min({c[0]+blueRelief*c[1], c[1], c[2], 1.-c[0], 1.-c[1], 1.-c[2]});
}
} // namespace

Pixel oklabToSrgbGamutSafe(double L, double a, double b) {
    L = std::clamp(L, 0., 1.);
    if (L == 0. || L == 1.) return {L,L,L};
    const Pixel d{.3963377774*a + .2158037573*b, -.1055613458*a - .0638541728*b,
                  -.0894841775*a - 1.2914855480*b};
    Pixel rgb = linearAtChroma(L,d,1.);
    if (gamutMargin(rgb,0.) < -1e-7) {
        // Near pure blue the red channel dips just below zero then re-enters
        // the gamut. Taper a small allowance toward that cusp to avoid
        // turning pure blue visibly green on a tiny saturation increase.
        const double relief = b < 0. ? .10*smoothstepUnit(-.120,-.104,a/-b) : 0.;
        if (gamutMargin(rgb,relief) < 0.) {
            double lo=0., hi=1.;
            Pixel inside{L*L*L,L*L*L,L*L*L}, outside=rgb;
            for (int i=0; i<10; ++i) {
                const double mid=.5*(lo+hi);
                const Pixel candidate=linearAtChroma(L,d,mid);
                if (gamutMargin(candidate,relief) >= 0.) { lo=mid; inside=candidate; }
                else { hi=mid; outside=candidate; }
            }
            // Intersect each plane separately. The minimum of all margins
            // can switch planes at a cusp and gives a biased secant step.
            double step=1.;
            for (int c=0; c<3; ++c) {
                const double x=inside[c]+(c==0 ? relief*inside[1] : 0.);
                const double y=outside[c]+(c==0 ? relief*outside[1] : 0.);
                if (y<0.) step=std::min(step,x/(x-y));
                if (outside[c]>1.) step=std::min(step,(1.-inside[c])/(outside[c]-inside[c]));
            }
            rgb=linearAtChroma(L,d,lo+(hi-lo)*step);
        }
    }
    return {linearToSrgbScalar(rgb[0]),linearToSrgbScalar(rgb[1]),linearToSrgbScalar(rgb[2])};
}

namespace {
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
const double rec2020[3][3]={{0.636958048301291,0.144616903586208,0.168880975164172},{0.262700212011267,0.677998071518871,0.059301716469862},{0.000000000000000,0.028072693049087,1.060985057710791}};
const double rec2020Inverse[3][3]={{1.716651187971268,-0.355670783776392,-0.253366281373660},{-0.666684351832489,1.616481236634939,0.015768545813911},{0.017639857445311,-0.042770613257809,0.942103121235474}};
const double canonCinema[3][3]={{0.716049646551520,0.129683477875740,0.104722802624412},{0.261261357525555,0.869642145754960,-0.130903503280514},{-0.009676346575021,-0.236481636126349,1.335215733461248}};
const double canonCinemaInverse[3][3]={{1.489818274932184,-0.260895902183742,-0.142426521777401},{-0.458166574469273,1.261627783050228,0.159623631629965},{-0.070349667722502,0.221557667225638,0.776181603627104}};
const double vGamut[3][3]={{0.679644469878474,0.152211412439755,0.118600044733443},{0.260685550090374,0.774894463329659,-0.035580013420033},{-0.009310198217513,-0.004612467043629,1.102980416021021}};
const double vGamutInverse[3][3]={{1.589011773872393,-0.313204484460220,-0.180964851528006},{-0.534052910449158,1.396011433350184,0.102457671016582},{0.011179448842978,0.003194128240851,0.905535356281219}};
const double displayP3[3][3]={{0.486570948648216,0.265667693169093,0.198217285234362},{0.228974564069749,0.691738521836506,0.079286914093745},{0.000000000000000,0.045113381858903,1.043944368900976}};
const double adobeRgb1998[3][3]={{0.576669042910131,0.185558237906546,0.188228646234995},{0.297344975250536,0.627363566255466,0.075291458493998},{0.027031361386412,0.070688852535827,0.991337536837639}};
const auto& matrixXyzToRgb(Space space) {
    switch(space) {
        case Space::Slog3: return cineInverse;
        case Space::Gamma24: return rec709Inverse;
        case Space::CanonLog2:
        case Space::CanonLog3: return canonCinemaInverse;
        case Space::NLog:
        case Space::FLog:
        case Space::FLog2:
        case Space::AppleLog: return rec2020Inverse;
        case Space::VLog: return vGamutInverse;
        case Space::Srgb:
        default: return srgbInverse;
    }
}
const auto& matrixRgbToXyz(Space space) {
    switch(space) {
        case Space::Slog3: return cine;
        case Space::Gamma24: return rec709;
        case Space::CanonLog2:
        case Space::CanonLog3: return canonCinema;
        case Space::NLog:
        case Space::FLog:
        case Space::FLog2:
        case Space::AppleLog: return rec2020;
        case Space::VLog: return vGamut;
        case Space::Srgb:
        default: return srgb;
    }
}
bool isKnownSpace(Space space) {
    return space==Space::Srgb || space==Space::Slog3 || space==Space::Gamma24 ||
           space==Space::CanonLog2 || space==Space::CanonLog3 || space==Space::NLog ||
           space==Space::FLog || space==Space::FLog2 || space==Space::VLog ||
           space==Space::AppleLog;
}
}
bool isLogSpace(Space space) {
    return space==Space::Slog3 || space==Space::CanonLog2 || space==Space::CanonLog3 ||
           space==Space::NLog || space==Space::FLog || space==Space::FLog2 ||
           space==Space::VLog || space==Space::AppleLog;
}
bool isValidInputSpace(Space space) {
    return space==Space::Srgb || isLogSpace(space);
}
void convertJpegRgbToSrgb(unsigned char* rgb, size_t pixelCount, JpegColorProfile profile) {
    if(!rgb || pixelCount==0 || profile==JpegColorProfile::Srgb) return;
    static const auto srgbEotf=[] {
        std::array<double,256> t{};
        for(int i=0;i<256;++i) {
            const double v=i/255.0;
            t[i]=v<=0.04045 ? v/12.92 : std::pow((v+0.055)/1.055,2.4);
        }
        return t;
    }();
    static const auto adobeEotf=[] {
        std::array<double,256> t{};
        constexpr double g=563.0/256.0;
        for(int i=0;i<256;++i) t[i]=std::pow(i/255.0,g);
        return t;
    }();
    const auto& eotf=(profile==JpegColorProfile::AdobeRgb) ? adobeEotf : srgbEotf;
    const auto& srcToXyz=(profile==JpegColorProfile::AdobeRgb) ? adobeRgb1998 : displayP3;
    const Matrix3 srcToSrgb=[&] {
        Matrix3 m{};
        for(int i=0;i<3;++i) {
            for(int j=0;j<3;++j) {
                double sum=0.0;
                for(int k=0;k<3;++k) sum+=srgbInverse[i][k]*srcToXyz[k][j];
                m[i][j]=sum;
            }
        }
        return m;
    }();
    for(size_t i=0;i<pixelCount;++i) {
        const size_t off=i*3;
        const double r=eotf[rgb[off]], g=eotf[rgb[off+1]], b=eotf[rgb[off+2]];
        for(int c=0;c<3;++c) {
            const double lin=std::clamp(srcToSrgb[c][0]*r+srcToSrgb[c][1]*g+srcToSrgb[c][2]*b,0.0,1.0);
            const double enc=linearToSrgbScalar(lin);
            rgb[off+c]=static_cast<unsigned char>(std::clamp(std::lround(enc*255.0),0L,255L));
        }
    }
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
    if(!isKnownSpace(space)) throw std::invalid_argument("Unknown color space");
    finite(xyz);
    Pixel rgb=multiply(matrixXyzToRgb(space),xyz);
    for(double& v:rgb) {
        switch(space) {
            case Space::Slog3:
                v=v>=.01125?(420+std::log10((v+.01)/.19)*261.5)/1023:(v*(171.2102946929-95)/.01125+95)/1023;
                break;
            case Space::Gamma24:
                v=std::pow(std::max(v,0.0),1/2.4);
                break;
            case Space::CanonLog2: {
                const double x=v/0.9;
                v=x<0.0
                    ? -(0.24136077*std::log10(std::max(1e-12,-x*87.09937546+1.0))-0.092864125)
                    : 0.24136077*std::log10(std::max(1e-12,x*87.09937546+1.0))+0.092864125;
                break;
            }
            case Space::CanonLog3: {
                const double x=v/0.9;
                if(x<-0.014) v=-0.36726845*std::log10(std::max(1e-12,-x*14.98325+1.0))+0.12783901;
                else if(x<=0.014) v=1.9754798*x+0.12512219;
                else v=0.36726845*std::log10(std::max(1e-12,x*14.98325+1.0))+0.12240537;
                break;
            }
            case Space::NLog:
                v=v<0.328
                    ? 0.635386119257087*std::cbrt(v+0.0075)
                    : 0.1466275659824047*std::log(std::max(1e-12,v))+0.6050830889540567;
                break;
            case Space::FLog:
                v=v<0.00089
                    ? 8.735631*v+0.092864
                    : 0.344676*std::log10(std::max(1e-12,0.555556*v+0.009468))+0.790453;
                break;
            case Space::FLog2:
                v=v<0.000889
                    ? 8.799461*v+0.092864
                    : 0.245281*std::log10(std::max(1e-12,5.555556*v+0.064829))+0.384316;
                break;
            case Space::VLog:
                v=v<0.01
                    ? 5.6*v+0.125
                    : 0.241514*std::log10(std::max(1e-12,v+0.00873))+0.598206;
                break;
            case Space::AppleLog: {
                constexpr double R_0=-0.05641088, R_t=0.01, sigma=47.28711236;
                constexpr double beta=0.00964052, gamma=0.08550479, delta=0.69336945;
                if(v>=R_t) v=gamma*std::log2(std::max(1e-12,v+beta))+delta;
                else if(v>=R_0) { const double d=v-R_0; v=sigma*d*d; }
                else v=0.0;
                break;
            }
            case Space::Srgb:
            default:
                v=v<=.0031308?12.92*v:1.055*std::pow(v,1/2.4)-.055;
                break;
        }
    }
    return rgb;
}
Pixel decode(Pixel rgb, Space space) {
    if(!isKnownSpace(space)) throw std::invalid_argument("Unknown color space");
    finite(rgb);
    for(double& v:rgb) {
        switch(space) {
            case Space::Slog3:
                v=v>=171.2102946929/1023?std::pow(10,(v*1023-420)/261.5)*.19-.01:(v*1023-95)*.01125/(171.2102946929-95);
                break;
            case Space::Gamma24:
                v=std::pow(std::max(v,0.0),2.4);
                break;
            case Space::CanonLog2: {
                const double x=v<0.092864125
                    ? -(std::pow(10.0,(0.092864125-v)/0.24136077)-1.0)/87.09937546
                    : (std::pow(10.0,(v-0.092864125)/0.24136077)-1.0)/87.09937546;
                v=x*0.9;
                break;
            }
            case Space::CanonLog3: {
                double x;
                if(v<0.097465473) x=-(std::pow(10.0,(0.12783901-v)/0.36726845)-1.0)/14.98325;
                else if(v<=0.15277891) x=(v-0.12512219)/1.9754798;
                else x=(std::pow(10.0,(v-0.12240537)/0.36726845)-1.0)/14.98325;
                v=x*0.9;
                break;
            }
            case Space::NLog:
                if(v<0.4418377321603128) {
                    const double t=v/0.635386119257087;
                    v=t*t*t-0.0075;
                } else {
                    v=std::exp((v-0.6050830889540567)/0.1466275659824047);
                }
                break;
            case Space::FLog:
                v=v<0.100537775223865
                    ? (v-0.092864)/8.735631
                    : (std::pow(10.0,(v-0.790453)/0.344676)-0.009468)/0.555556;
                break;
            case Space::FLog2:
                v=v<0.100686685370811
                    ? (v-0.092864)/8.799461
                    : (std::pow(10.0,(v-0.384316)/0.245281)-0.064829)/5.555556;
                break;
            case Space::VLog:
                v=v<0.181
                    ? (v-0.125)/5.6
                    : std::pow(10.0,(v-0.598206)/0.241514)-0.00873;
                break;
            case Space::AppleLog: {
                constexpr double R_0=-0.05641088, R_t=0.01, sigma=47.28711236;
                constexpr double beta=0.00964052, gamma=0.08550479, delta=0.69336945;
                constexpr double P_t=sigma*(R_t-R_0)*(R_t-R_0);
                if(v>=P_t) v=std::exp2((v-delta)/gamma)-beta;
                else if(v>=0.0) v=std::sqrt(v/sigma)+R_0;
                else v=R_0;
                break;
            }
            case Space::Srgb:
            default:
                v=v<=.04045?v/12.92:std::pow((v+.055)/1.055,2.4);
                break;
        }
    }
    return multiply(matrixRgbToXyz(space),rgb);
}
Pixel xyzToLinearSrgb(Pixel xyz) { return multiply(srgbInverse,xyz); }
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
    auto [L,a,b]=srgbToOklabTriple(rgb);
    if(saturation==0.0) {
        const double mono=linearToSrgbScalar(L*L*L);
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
    return oklabToSrgbGamutSafe(L,a,b);
}
Pixel render(Pixel xyz,const Cube& cube,Space input,Space output,double strength,double ev) {
    if(!isValidInputSpace(input)) throw std::invalid_argument("Unsupported input space");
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
    const auto& toRgb = matrixXyzToRgb(workingSpace);
    const auto& toXyz = matrixRgbToXyz(workingSpace);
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
    // Approach hard clipping continuously, matching the old shoulder and
    // its slope at 25% and above (including the default 35%).
    const double t=std::min(1.,4.*strength);
    const double head=0.28*strength+0.12*t*(2.-t);
    const double knee=1.-head;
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
    if(!isValidInputSpace(input)) throw std::invalid_argument("Unsupported input space");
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
        look=cube.apply(encode(xyz, input));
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
