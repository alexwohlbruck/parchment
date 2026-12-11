#include <metal_stdlib>
using namespace metal;

// Mirrors PanoramaUniforms in PanoramaView.swift and PanoramaCameraModel.project in PanoramaCamera.swift.
struct PanoramaUniforms {
    float3x3 screenToCamera;
    float2 textureScale;
    float focal;
    float k1;
    float k2;
    float radialPeak;
    float opacity;
    int cameraType;
};

struct PanoramaVarying {
    float4 position [[position]];
    float2 ndc;
};

vertex PanoramaVarying panoramaVertex(uint vid [[vertex_id]]) {
    float2 ndc = float2(vid == 1 ? 3.0 : -1.0, vid == 2 ? 3.0 : -1.0);
    return { float4(ndc, 0.0, 1.0), ndc };
}

static bool inFrame(float2 uv) {
    return all(uv >= 0.0) && all(uv <= 1.0);
}

fragment float4 panoramaFragment(PanoramaVarying in [[stage_in]],
                                 constant PanoramaUniforms &u [[buffer(0)]],
                                 texture2d<float> image [[texture(0)]],
                                 sampler linear [[sampler(0)]]) {
    float3 ray = u.screenToCamera * float3(in.ndc, 1.0);

    if (u.cameraType == 0) {
        float3 b = normalize(ray);
        float2 uv = float2(0.5 + atan2(b.x, b.z) / (2.0 * M_PI_F), 0.5 - asin(-b.y) / M_PI_F);
        // Gradients unwrapped across the seam so it doesn't drop to the smallest mip.
        float2 dx = dfdx(uv), dy = dfdy(uv);
        dx.x -= round(dx.x);
        dy.x -= round(dy.x);
        float4 color = image.sample(linear, uv, gradient2d(dx, dy));
        return float4(color.rgb * u.opacity, u.opacity);
    }

    if (ray.z <= 0.0) { return float4(0.0); }

    float2 uv;
    if (u.cameraType == 2) {
        float r = length(ray.xy);
        float theta = atan2(r, ray.z);
        if (u.radialPeak > 0.0 && theta > u.radialPeak) { theta = u.radialPeak; }
        float theta2 = theta * theta;
        float s = r > 0.0 ? u.focal * theta * (1.0 + theta2 * (u.k1 + theta2 * u.k2)) / r : 0.0;
        uv = u.textureScale * s * ray.xy + 0.5;
    } else {
        float2 n = ray.xy / ray.z;
        float r2 = dot(n, n);
        if (u.radialPeak > 0.0 && r2 > u.radialPeak * u.radialPeak) { r2 = u.radialPeak * u.radialPeak; }
        float d = 1.0 + u.k1 * r2 + u.k2 * r2 * r2;
        uv = u.textureScale * u.focal * d * n + 0.5;
    }

    if (!inFrame(uv)) { return float4(0.0); }
    float4 color = image.sample(linear, uv);
    return float4(color.rgb * u.opacity, u.opacity);
}
