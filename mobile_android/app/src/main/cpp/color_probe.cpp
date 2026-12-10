#include "color_core.h"
#include <fstream>
#include <iomanip>
#include <iostream>
int main(int argc,char** argv) {
    try {
        if(argc!=2) return 2;
        std::ifstream file(argv[1]);
        const auto cube=sony::Cube::read(file);
        std::cout<<std::setprecision(17);
        double x,y,z,t,ev;
        int input,output;
        while(std::cin>>x>>y>>z>>input>>output>>t>>ev) {
            auto p=sony::render({x,y,z},cube,static_cast<sony::Space>(input),static_cast<sony::Space>(output),t,ev);
            std::cout<<p[0]<<" "<<p[1]<<" "<<p[2]<<"\n";
        }
        return 0;
    } catch(const std::exception& error) {
        std::cerr<<error.what()<<"\n";
        return 1;
    }
}
