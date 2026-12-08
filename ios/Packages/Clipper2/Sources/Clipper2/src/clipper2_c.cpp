#include "clipper2_c.h"
#include "clipper2/clipper.engine.h"

#include <cstdlib>
#include <cstring>
#include <vector>

using namespace Clipper2Lib;

namespace {

Paths64 toPaths(const C2Paths &in) {
    Paths64 paths;
    paths.reserve(in.count);
    size_t offset = 0;
    for (size_t i = 0; i < in.count; ++i) {
        Path64 path;
        path.reserve(in.sizes[i]);
        for (size_t j = 0; j < in.sizes[i]; ++j, ++offset) {
            path.emplace_back(in.xy[offset * 2], in.xy[offset * 2 + 1]);
        }
        paths.push_back(std::move(path));
    }
    return paths;
}

struct Builder {
    std::vector<int64_t> xy;
    std::vector<size_t> ringSizes;
    std::vector<size_t> polygonRings;

    void ring(const Path64 &path) {
        for (const auto &p : path) {
            xy.push_back(p.x);
            xy.push_back(p.y);
        }
        if (!path.empty()) {
            xy.push_back(path.front().x);
            xy.push_back(path.front().y);
        }
        ringSizes.push_back(path.empty() ? 0 : path.size() + 1);
    }

    void outer(const PolyPath64 &node) {
        ring(node.Polygon());
        size_t rings = 1;
        for (const auto &hole : node) {
            ring(hole->Polygon());
            ++rings;
        }
        polygonRings.push_back(rings);
        for (const auto &hole : node) {
            for (const auto &island : *hole) outer(*island);
        }
    }
};

template <typename T> T *copy(const std::vector<T> &values) {
    if (values.empty()) return nullptr;
    T *out = static_cast<T *>(std::malloc(values.size() * sizeof(T)));
    std::memcpy(out, values.data(), values.size() * sizeof(T));
    return out;
}

} // namespace

int c2_difference(C2Paths subject, C2Paths clip, C2Polygons *out) {
    if (!out) return 1;
    std::memset(out, 0, sizeof(*out));
    try {
        Clipper64 clipper;
        clipper.AddSubject(toPaths(subject));
        clipper.AddClip(toPaths(clip));
        PolyTree64 tree;
        if (!clipper.Execute(ClipType::Difference, FillRule::EvenOdd, tree)) return 2;
        Builder builder;
        for (const auto &node : tree) builder.outer(*node);
        out->xy = copy(builder.xy);
        out->ring_sizes = copy(builder.ringSizes);
        out->ring_count = builder.ringSizes.size();
        out->polygon_rings = copy(builder.polygonRings);
        out->polygon_count = builder.polygonRings.size();
        return 0;
    } catch (...) {
        return 3;
    }
}

void c2_free(C2Polygons *polygons) {
    if (!polygons) return;
    std::free(polygons->xy);
    std::free(polygons->ring_sizes);
    std::free(polygons->polygon_rings);
    std::memset(polygons, 0, sizeof(*polygons));
}
