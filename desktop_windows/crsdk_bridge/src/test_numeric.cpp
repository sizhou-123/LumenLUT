#include "numeric.hpp"
#include <array>
int main(){
    std::array<uint8_t,3> range={254,2,1};
    if(options(range,{1,true,true})!=std::vector<int64_t>{-2,-1,0,1,2}) return 1;
    if(numeric(0xfffffffffffffffeULL,{1,true,false})!=-2) return 2;
    range[2]=0;
    if(!options(range,{1,true,true}).empty()) return 3;
    std::array<uint8_t,6> values={0,1,2,0,0,1};
    if(options(values,{2,false,false})!=std::vector<int64_t>{2,256}) return 4;
    if(!options(values,{4,false,false}).empty()) return 5;
    return 0;
}
