#ifndef CLIPPER2_C_H
#define CLIPPER2_C_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/// Paths as flat x, y pairs, with each path's point count.
typedef struct {
    const int64_t *xy;
    const size_t *sizes;
    size_t count;
} C2Paths;

/// Polygons with holes: `polygon_rings[i]` rings per polygon, outer first, each `ring_sizes[j]` points of `xy`.
typedef struct {
    int64_t *xy;
    size_t *ring_sizes;
    size_t ring_count;
    size_t *polygon_rings;
    size_t polygon_count;
} C2Polygons;

/// `subject` minus `clip` under the even-odd rule. Returns 0 on success; the result is freed with `c2_free`.
int c2_difference(C2Paths subject, C2Paths clip, C2Polygons *out);

void c2_free(C2Polygons *polygons);

#ifdef __cplusplus
}
#endif

#endif
