#include "image_pipeline.h"
#include "pipeline_cache.h"
#include <chrono>
#include <filesystem>
#include <iostream>

int main(int argc,char** argv) {
    try {
        if(argc<6) return 2;
        using Clock=std::chrono::steady_clock;
        auto elapsed=[](auto start){return std::chrono::duration<double,std::milli>(Clock::now()-start).count();};
        auto start=Clock::now();sony::cachedCube(argv[2]);std::cout<<"lut_cold_ms "<<elapsed(start)<<'\n';
        start=Clock::now();sony::cachedCube(argv[2]);std::cout<<"lut_cached_ms "<<elapsed(start)<<'\n';
        std::filesystem::create_directories(argv[3]);
        sony::ImageParameters p;p.maximumEdge=std::stoi(argv[5]);p.contrast=1.15;p.saturation=.85;
        if(argc>6)p.orientation=std::stoi(argv[6]);
        if(argc>7)p.temperature=std::stod(argv[7]);
        std::atomic<bool> cancelled{false};
        for(int i=0;i<3;++i) {
            const auto out=(std::filesystem::path(argv[3])/("cached-"+std::to_string(i)+".jpg")).string();
            start=Clock::now();sony::renderFile(argv[1],argv[2],out,argv[4],p,cancelled);
            std::cout<<"render_"<<i<<"_ms "<<elapsed(start)<<'\n';
        }
    }catch(const std::exception& error){std::cerr<<error.what();return 1;}
}
