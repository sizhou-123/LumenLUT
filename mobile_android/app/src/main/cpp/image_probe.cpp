#include "image_pipeline.h"
#include <iostream>
int main(int argc,char** argv) {
    try {
        if(argc<5) return 2;
        sony::ImageParameters p;
        if(argc>5)p.maximumEdge=std::stoi(argv[5]);
        if(argc>6)p.orientation=std::stoi(argv[6]);
        if(argc>7)p.temperature=std::stod(argv[7]);
        if(argc>8)p.jpegQuality=std::stoi(argv[8]);
        if(argc>9)p.contrast=std::stod(argv[9]);
        if(argc>10)p.saturation=std::stod(argv[10]);
        if(argc>11)p.version=static_cast<sony::PipelineVersion>(std::stoi(argv[11]));
        if(argc>12)p.vibrance=std::stod(argv[12]);
        if(argc>13)p.colorDensity=std::stod(argv[13]);
        std::atomic<bool> cancelled{false};
        sony::renderFile(argv[1],argv[2],argv[3],argv[4],p,cancelled);
        std::cout<<"Rendered\n";
    } catch(const std::exception& e) {std::cerr<<e.what();return 1;}
}
