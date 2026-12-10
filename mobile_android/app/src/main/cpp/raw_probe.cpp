#include "raw_decoder.h"
#include <fstream>
#include <iostream>
int main(int argc,char** argv) {
    try {
        if(argc<3 || argc>4) return 2;
        auto image=sony::decodeRaw(argv[1],argc==4?std::stod(argv[3]):0);
        auto& p=*image.pixels;
        std::ofstream output(argv[2],std::ios::binary);
        output.write(reinterpret_cast<char*>(p.data),p.data_size);
        if(!output) return 3;
        std::cout<<p.width<<" "<<p.height<<" "<<image.originalFlip<<" "<<image.model<<"\n";
        return 0;
    } catch(const std::exception& error) { std::cerr<<error.what(); return 1; }
}
