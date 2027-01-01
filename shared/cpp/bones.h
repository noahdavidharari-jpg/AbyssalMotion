#pragma once

#include "include/core/SkMatrix.h"
#include "include/core/SkPoint.h"
#include "include/core/SkRect.h"
#include "include/core/SkRefCnt.h"
#include <cstdint>
#include <string_view>
#include <vector>

class SkCanvas;
class SkPicture;

namespace am { struct Layer; struct LayerEffect; }

namespace am::bones {

extern const char* const kId;
extern const char* const kMeshId;
inline bool Is(std::string_view id) { return id == kId || id == kMeshId; }
constexpr int kMaxJoints = 32;
constexpr int kMaskCell = 4;

struct Bone {
    SkPoint from, to, at;
    float angle = 0, stretch = 1;
    int order = 0;
    float span = 0;
    bool anchor = false;
};

struct Grid {
    int across = 1, down = 1;
    float cell = 1;
};

bool Swings(const LayerEffect& effect, float t);
std::vector<Bone> Pose(const LayerEffect& effect, const Layer& layer, const std::vector<Layer>& layers, const Layer& placed, double timeMs);
bool Moved(const std::vector<Bone>& bones);
bool MeshMoved(const LayerEffect& effect, float t);
void DrawMesh(SkCanvas* canvas, const LayerEffect& effect, float t, const SkMatrix& placed, const SkRect& area, const sk_sp<SkPicture>& picture);
Grid GridFor(const SkRect& area, int detail);
void Draw(SkCanvas* canvas, const std::vector<Bone>& bones, const SkMatrix& placed, const SkRect& area, const Grid& grid,
          const std::vector<uint8_t>& mask, float softness, float reach, const sk_sp<SkPicture>& picture);

}
