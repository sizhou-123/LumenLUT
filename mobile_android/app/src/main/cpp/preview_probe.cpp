#include "image_pipeline.h"
#include "pipeline_cache.h"
#include <fstream>
#include <iostream>
#include <chrono>
#include <thread>
#include <stdexcept>

int main(int argc,char** argv) {
    try {
        if(argc<4) return 2;
        sony::ImageParameters p;p.maximumEdge=argc>4?std::stoi(argv[4]):1600;
        p.orientation=argc>5?std::stoi(argv[5]):1;
        p.draft=argc>6?std::stoi(argv[6])!=0:false;
        p.contrast=1.15;p.saturation=.85;
        std::atomic<bool> cancelled{false};
        using Clock=std::chrono::steady_clock;
        const auto start=Clock::now();
        auto result=sony::renderPreview(argv[1],argv[2],p,cancelled);
        std::cout<<"cold_ms "<<std::chrono::duration<double,std::milli>(Clock::now()-start).count()<<'\n';
        auto warm=Clock::now();
        auto cached=sony::renderPreview(argv[1],argv[2],p,cancelled);
        std::cout<<"warm_ms "<<std::chrono::duration<double,std::milli>(Clock::now()-warm).count()<<'\n';
        if(cached.rgba!=result.rgba) throw std::runtime_error("Cached preview changed");
        p.workers=1;
        auto serial=sony::renderPreview(argv[1],argv[2],p,cancelled);
        if(serial.rgba!=result.rgba) throw std::runtime_error("Parallel preview changed");
        std::ofstream file(argv[3],std::ios::binary);
        file<<"P6\n"<<result.width<<' '<<result.height<<"\n255\n";
        for(size_t i=0;i<result.rgba.size();i+=4) {
            if(result.rgba[i+3]!=255) throw std::runtime_error("Invalid alpha");
            file.write(reinterpret_cast<const char*>(result.rgba.data()+i),3);
        }
        cancelled=true;
        bool rejected=false;
        try {sony::renderPreview(argv[1],argv[2],p,cancelled);} catch(const std::runtime_error&) {rejected=true;}
        if(!rejected) throw std::runtime_error("Cancelled job accepted");
        cancelled=false;p.workers=4;
        std::thread cancel([&]{std::this_thread::sleep_for(std::chrono::milliseconds(1));cancelled=true;});
        try {sony::renderPreview(argv[1],argv[2],p,cancelled);} catch(const std::runtime_error&) {}
        cancel.join();
        cancelled=false;
        auto recovered=sony::renderPreview(argv[1],argv[2],p,cancelled);
        if(recovered.rgba!=result.rgba) throw std::runtime_error("Cancellation corrupted subsequent preview");
        p.maximumEdge=0;rejected=false;
        try {sony::renderPreview(argv[1],argv[2],p,cancelled);} catch(const std::invalid_argument&) {rejected=true;}
        if(!rejected) throw std::runtime_error("Unbounded preview accepted");
        std::cout<<"serial_parallel_cache_cancel_recovery_bounds PASS\n";
    } catch(const std::exception& e) {std::cerr<<e.what();return 1;}
}
