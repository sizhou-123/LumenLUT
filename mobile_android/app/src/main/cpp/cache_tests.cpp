#include "pipeline_cache.h"
#include <chrono>
#include <fstream>
#include <iostream>
#include <stdexcept>

int main() {
    try {
    using namespace sony;
    auto check=[](bool value){if(!value) throw std::runtime_error("Cache assertion failed");};
    const auto root=std::filesystem::current_path()/std::to_string(std::chrono::steady_clock::now().time_since_epoch().count());
    std::filesystem::create_directory(root);
    const auto path=root/"test.cube";
    std::ofstream(path)<<"LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
    const auto first=cachedCube(path.string());
    check(cachedCube(path.string())==first);
    std::ofstream(path,std::ios::app)<<"# replacement\n";
    check(cachedCube(path.string())!=first);
    const PreviewKey key{identifyFile(path.string()),1600,1,0,0};
    auto image=std::make_shared<PreviewImage>();image->rgb.resize(20*1024*1024);
    storePreview(key,image);check(findPreview(key)==image);
    auto changed=key;changed.temperature=5500;check(!findPreview(changed));
    changed=key;changed.orientation=6;check(!findPreview(changed));
    changed=key;changed.edge=800;check(!findPreview(changed));
    changed=key;changed.draft=true;check(!findPreview(changed));
    std::ofstream(path,std::ios::app)<<"# new source bytes\n";
    changed=key;changed.source=identifyFile(path.string());check(!findPreview(changed));
    storePreview(changed,image);check(!findPreview(key));check(findPreview(changed)==image);
    clearPipelineCaches();check(!findPreview(changed));
    std::filesystem::remove(path);std::filesystem::remove(root);
    std::cout<<"LUT reuse, invalidation, white balance/orientation keys and memory budget passed\n";
    return 0;
    } catch (const std::exception& e) {
        std::cerr << "CACHE_TEST_ERROR: " << e.what() << "\n";
        return 1;
    }
}
