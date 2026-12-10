#include "pipeline_cache.h"
#include <fstream>
#include <list>
#include <mutex>
#include <stdexcept>

namespace sony {
namespace {
std::mutex cacheMutex;
std::list<std::pair<FileIdentity,std::shared_ptr<const Cube>>> cubes;
std::list<std::pair<PreviewKey,std::shared_ptr<const PreviewImage>>> previews;
std::list<std::pair<TileCacheKey,std::shared_ptr<const TileImage>>> tiles;
std::list<std::pair<SceneCacheKey,std::shared_ptr<const SceneAnalysisBundle>>> sceneAnalyses;
size_t previewBytes=0;
size_t tileBytes=0;
}
FileIdentity identifyFile(const std::string& path) {
    return {std::filesystem::absolute(path).lexically_normal().string(),
        std::filesystem::file_size(path),std::filesystem::last_write_time(path)};
}
std::shared_ptr<const Cube> cachedCube(const std::string& path) {
    const auto key=identifyFile(path);
    {
        std::lock_guard lock(cacheMutex);
        for(auto it=cubes.begin();it!=cubes.end();++it) if(it->first==key) {
            auto value=it->second;cubes.splice(cubes.begin(),cubes,it);return value;
        }
    }
    std::ifstream stream(path);
    if(!stream) throw std::runtime_error("Cannot open LUT");
    auto value=std::make_shared<const Cube>(Cube::read(stream));
    if(!(identifyFile(path)==key)) throw std::runtime_error("LUT changed while loading");
    std::lock_guard lock(cacheMutex);
    cubes.remove_if([&](const auto& entry){return entry.first.path==key.path;});
    cubes.emplace_front(key,value);
    while(cubes.size()>2) cubes.pop_back();
    return value;
}
std::shared_ptr<const PreviewImage> findPreview(const PreviewKey& key) {
    std::lock_guard lock(cacheMutex);
    for(auto it=previews.begin();it!=previews.end();++it) if(it->first==key) {
        auto value=it->second;previews.splice(previews.begin(),previews,it);return value;
    }
    return {};
}
void storePreview(PreviewKey key,std::shared_ptr<const PreviewImage> image) {
    const auto bytes=image->bytes();
    if(bytes>previewCacheBudget) return;
    std::lock_guard lock(cacheMutex);
    for(auto it=previews.begin();it!=previews.end();) {
        if(it->first==key) {previewBytes-=it->second->bytes();it=previews.erase(it);} else ++it;
    }
    while(!previews.empty() && (previewBytes+bytes>previewCacheBudget || previews.size()>=4)) {
        previewBytes-=previews.back().second->bytes();previews.pop_back();
    }
    previewBytes+=bytes;previews.emplace_front(std::move(key),std::move(image));
}
std::shared_ptr<const TileImage> findTile(const TileCacheKey& key) {
    std::lock_guard lock(cacheMutex);
    for(auto it=tiles.begin();it!=tiles.end();++it) if(it->first==key) {
        auto value=it->second;tiles.splice(tiles.begin(),tiles,it);return value;
    }
    return {};
}
void storeTile(TileCacheKey key,std::shared_ptr<const TileImage> tile) {
    if(!tile) return;
    const auto bytes=tile->bytes();
    if(bytes>tileCacheBudget) return;
    std::lock_guard lock(cacheMutex);
    for(auto it=tiles.begin();it!=tiles.end();) {
        if(it->first==key) {tileBytes-=it->second->bytes();it=tiles.erase(it);} else ++it;
    }
    while(!tiles.empty() && (tileBytes+bytes>tileCacheBudget || tiles.size()>=2)) {
        tileBytes-=tiles.back().second->bytes();tiles.pop_back();
    }
    tileBytes+=bytes;tiles.emplace_front(std::move(key),std::move(tile));
}
std::shared_ptr<const SceneAnalysisBundle> findSceneAnalysis(const SceneCacheKey& key) {
    std::lock_guard lock(cacheMutex);
    for(auto it=sceneAnalyses.begin();it!=sceneAnalyses.end();++it) if(it->first==key) {
        auto value=it->second;sceneAnalyses.splice(sceneAnalyses.begin(),sceneAnalyses,it);return value;
    }
    return {};
}
void storeSceneAnalysis(SceneCacheKey key,std::shared_ptr<const SceneAnalysisBundle> bundle) {
    std::lock_guard lock(cacheMutex);
    sceneAnalyses.remove_if([&](const auto& entry){return entry.first==key;});
    while(sceneAnalyses.size()>=4) sceneAnalyses.pop_back();
    sceneAnalyses.emplace_front(std::move(key),std::move(bundle));
}
void clearPipelineCaches() {
    std::lock_guard lock(cacheMutex);cubes.clear();previews.clear();tiles.clear();sceneAnalyses.clear();previewBytes=0;tileBytes=0;
}
}
