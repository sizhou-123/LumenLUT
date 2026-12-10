#pragma once
#include "color_core.h"
#include "scene_masks.h"
#include <ctime>
#include <filesystem>
#include <memory>
#include <string>
#include <vector>

namespace sony {
inline constexpr size_t previewCacheBudget=32*1024*1024;
inline constexpr size_t tileCacheBudget=16*1024*1024;
struct FileIdentity {
    std::string path;
    std::uintmax_t size;
    std::filesystem::file_time_type modified;
    bool operator==(const FileIdentity&) const = default;
};
FileIdentity identifyFile(const std::string& path);
std::shared_ptr<const Cube> cachedCube(const std::string& path);
struct PreviewKey {
    FileIdentity source;
    int edge,orientation;
    double temperature,tint;
    bool draft=false;
    bool highDynamicRange=false;
    bool operator==(const PreviewKey&) const = default;
};
struct PreviewImage {
    int width=0,height=0;
    int fullWidth=0,fullHeight=0;
    bool jpeg=false;
    std::string model;
    time_t timestamp=0;
    Pixel asShotWhite=d65White;
    double linearScale=1.0;
    std::vector<unsigned char> rgb;
    std::vector<unsigned short> xyz;
    size_t bytes() const {return rgb.size()+xyz.size()*sizeof(unsigned short);}
};
struct TileCacheKey {
    FileIdentity source;
    int orientation=1;
    bool highDynamicRange=false;
    double temperature=0.0, tint=0.0;
    int qU0=0,qV0=0,qU1=1000,qV1=1000;
    int maxTileEdge=1200;
    bool operator==(const TileCacheKey&) const = default;
};
struct TileImage {
    int width=0,height=0;
    int fullWidth=0,fullHeight=0;
    double actualU0=0.0,actualV0=0.0,actualU1=1.0,actualV1=1.0;
    bool jpeg=false;
    Pixel asShotWhite=d65White;
    double linearScale=1.0;
    std::vector<unsigned char> rgb;
    std::vector<unsigned short> xyz;
    size_t bytes() const {return rgb.size()+xyz.size()*sizeof(unsigned short);}
};
struct SceneCacheKey {
    FileIdentity source;
    int orientation=1;
    bool operator==(const SceneCacheKey&) const = default;
};
std::shared_ptr<const PreviewImage> findPreview(const PreviewKey& key);
void storePreview(PreviewKey key,std::shared_ptr<const PreviewImage> image);
std::shared_ptr<const TileImage> findTile(const TileCacheKey& key);
void storeTile(TileCacheKey key,std::shared_ptr<const TileImage> tile);
std::shared_ptr<const SceneAnalysisBundle> findSceneAnalysis(const SceneCacheKey& key);
void storeSceneAnalysis(SceneCacheKey key,std::shared_ptr<const SceneAnalysisBundle> bundle);
void clearPipelineCaches();
}
