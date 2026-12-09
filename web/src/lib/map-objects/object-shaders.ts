import { GROW_SECONDS } from '@/lib/map-objects/births'
import { PHASE_SPREAD, RAMP, STOPS } from '@/lib/map-objects/seasons'
import { SUN_SHADOW_GLSL } from '@/lib/map/lighting/sun-shadow'
import { LAMP_LIGHT_GLSL } from '@/lib/map/lighting/lamp-light'

/**
 * How far from the centre of the view an object may be, in ground pixels,
 * before it is drawn with its far model.
 *
 * Ground pixels rather than metres so the rule holds at every zoom: this is
 * roughly "past the first screenful", which at any tilt is where a tree stops
 * resolving into a trunk and a canopy.
 */
/** The texture unit the season ramps are bound to; the sun and lamplight hold 5 to 7. */
export const RAMPS_UNIT = 8

/** Most a plant's entrance waits, rippling out from the middle of the view. */
export const GROW_RIPPLE_SECONDS = 0.25

/** Cells per mercator unit a plant's place is keyed to, about half a metre: two to the 26th, so x and y pack exactly into one number. */
export const KEY_CELLS = 2 ** 26

/** How much of an instance stands, 0-1: grown in from its birth, eased out, and shrunk away from its death, eased in. See \`grownAfter\` and \`leftAfter\`. */
const GROWTH_GLSL = `
  float growth(vec2 life) {
    float t = clamp((u_now - life.x) / ${GROW_SECONDS.toFixed(2)}, 0.0, 1.0);
    float gone = clamp((u_now - life.y) / ${GROW_SECONDS.toFixed(2)}, 0.0, 1.0);
    return (1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)) * (1.0 - gone * gone);
  }`

export const VS = `#version 300 es
  uniform mat4 u_matrix;
  uniform vec3 u_light;
  uniform float u_ambient;
  uniform vec3 u_color;
  /** The colour a fully tinted instance moves toward; equal to u_color for no tint. */
  uniform vec3 u_color_alt;
  /** Model-space y of the part's bottom and top, and how much darker its bottom is. */
  uniform vec3 u_occlusion;
  /** Flutter amplitude, and the x where the cloth is held and how far it runs; see \`FLUTTER\`. */
  uniform vec3 u_flutter;
  uniform float u_time;
  uniform float u_now;
  /** Every role's year, ${STOPS} rows of ${RAMP} steps each (see \`SeasonRamp\`), this role's first row or -1, and where the year stands. */
  uniform highp sampler2D u_ramps;
  uniform int u_rampRow;
  uniform float u_year;

  in vec3 a_position;
  in vec3 a_normal;
  /** Instance: mercator position, relative to the layer's current origin. */
  in vec3 a_offset;
  /** Instance: height and lateral scale in mercator units, a heading, and a stretch along the model's x. */
  in vec4 a_shape;
  /** Instance: a per-object brightness, so a stand of trees is not one colour. */
  in float a_shade;
  /** Instance: how far toward the role's alternate colour, or along its season's stops, 0-1. */
  in float a_tint;
  /** Instance: the ground's rise per unit run, east and south, so a long object follows a slope. */
  in vec2 a_slope;
  /** Instance: when it was placed and when it started to leave, on the layer's clock; see \`growth\`. */
  in vec2 a_life;
  ${GROWTH_GLSL}

  /** Light-clip from the layer's frame, for the sun's shadow map; identity with no sun. */
  uniform mat4 u_sunLight;
  /** The lamplight's texture coordinates from the layer's frame, mercator units per metre, and 1 for a part that is a lamp, lit. */
  uniform mat4 u_lightUv;
  uniform float u_perMetre;
  uniform float u_lamp;
  ${LAMP_LIGHT_GLSL}

  out vec3 v_color;
  /** How much of its leaf the part carries, and where on it a fragment is, for thinning a crown. */
  out float v_leaf;
  out vec3 v_grain;
  out vec4 v_sun;
  /** How squarely the face meets the sun, -1 to 1. */
  out float v_facing;

  vec4 rampStep(int step) {
    float x = a_tint * ${STOPS - 1}.0;
    int k = min(int(floor(x)), ${STOPS - 2});
    vec4 from = texelFetch(u_ramps, ivec2(step, u_rampRow + k), 0);
    return mix(from, texelFetch(u_ramps, ivec2(step, u_rampRow + k + 1), 0), x - float(k));
  }

  void main() {
    float c = cos(a_shape.z);
    float s = sin(a_shape.z);

    // glTF is Y-up and the map is Z-up. The asset keeps the standard
    // orientation so it opens correctly in any viewer; the swap happens here.
    // It is a rotation, so it leaves the models' winding alone — which is not
    // the same as leaving them facing the right way. See \`FRONT_FACE\`.
    vec3 m = a_position;
    vec4 day = vec4(0.0, 0.0, 0.0, 1.0);
    bool seasonal = u_rampRow >= 0;
    if (seasonal) {
      // Each plant a few days early or late; see \`phaseOf\`.
      float phase = fract(a_tint * 7.13 + a_shade * 13.7);
      float at = fract(u_year + (phase - 0.5) * ${(2 * PHASE_SPREAD).toFixed(6)}) * ${RAMP}.0;
      int i = int(floor(at)) % ${RAMP};
      day = mix(rampStep(i), rampStep((i + 1) % ${RAMP}), fract(at));
      // A crown filling out or thinning draws in toward its middle as well as opening up.
      if (u_occlusion.z > 0.0) m = mix(vec3(0.0, (u_occlusion.x + u_occlusion.y) * 0.5, 0.0), m, mix(0.6, 1.0, day.a));
    }
    if (u_flutter.x > 0.0) {
      // A wave running out along the cloth, still at the pole; the heading staggers instances.
      float along = clamp((m.x - u_flutter.y) / u_flutter.z, 0.0, 1.0);
      m.z += u_flutter.x * along * sin(u_time * 6.0 - along * 5.0 + a_shape.z * 7.0);
    }
    vec3 p = vec3(m.x * a_shape.w, -m.z, m.y);
    vec3 n = vec3(a_normal.x, -a_normal.z, a_normal.y);

    p = vec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z);
    n = vec3(n.x * c - n.y * s, n.x * s + n.y * c, n.z);

    float grown = growth(a_life);
    vec2 across = p.xy * a_shape.y * mix(0.4, 1.0, grown);
    vec3 world = a_offset + vec3(across, p.z * a_shape.x * grown + dot(a_slope, across));

    vec3 unit = normalize(n);
    // Half-lambert: a plain dot product leaves every face turned away from the
    // sun flat black, which at this size reads as a hole rather than as shade.
    float sun = dot(unit, u_light) * 0.5 + 0.5;
    // Sky light. The top of a crown sees the whole sky and its underside sees
    // the ground, so up is bright and down is dark whatever the sun is doing.
    //
    // Weighted over the sun, not added to it, and that is the point: with the
    // sun alone the shading followed its azimuth, so a low sun put the dark
    // side of every crown at the top of the screen and a map full of trees read
    // as inside-out from above. Sky light does not have an azimuth, so it
    // cannot. The sun still sets which flank is brighter — it just no longer
    // decides whether the top or the bottom of a tree is lit.
    float sky = unit.z * 0.5 + 0.5;
    // Foliage is softer still: a crown reads as one mass lit from above, the
    // look of a baked canopy, rather than as a faceted solid.
    float lit = mix(sun, sky, u_occlusion.z > 0.0 ? 0.85 : 0.65);
    // A crown is darker underneath, where its own leaves shade it.
    float rise = clamp((a_position.y - u_occlusion.x) / max(u_occlusion.y - u_occlusion.x, 1e-4), 0.0, 1.0);
    float occlusion = mix(1.0 - u_occlusion.z, 1.0, smoothstep(0.0, 1.0, rise));
    vec3 base = mix(u_color, u_color_alt, a_tint);
    // A plant growing in fills out clump by clump, the way a thinning crown empties.
    v_leaf = day.a * smoothstep(0.0, 0.5, grown);
    if (seasonal) base = day.rgb;
    v_grain = a_position * 8.0 + a_shape.z * 17.0;
    v_color = base * a_shade * occlusion * mix(u_ambient, 1.0, lit);
    v_color += (base * a_shade + 0.06) * lampLight((u_lightUv * vec4(world.xy, 0.0, 1.0)).xy, (world.z - a_offset.z) / u_perMetre);
    v_color = mix(v_color, base, u_lamp);
    v_facing = dot(unit, u_light);
    v_sun = u_sunLight * vec4(world, 1.0);

    gl_Position = u_matrix * vec4(world, 1.0);
  }`

export const FS = `#version 300 es
  precision highp float;
  /** How dark a shadow is and its colour: the ground's, so an object in shade matches the ground it stands on. */
  uniform float u_shadowAlpha;
  uniform vec3 u_shadowColor;
  in vec3 v_color;
  in float v_leaf;
  in vec3 v_grain;
  in vec4 v_sun;
  in float v_facing;
  /** 1 for a part drawn as a veil, thinned per pixel rather than in clumps. */
  uniform float u_sheer;
  out vec4 fragColor;
  ${SUN_SHADOW_GLSL}
  float hash3(vec3 p) { return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453); }
  /** Smooth value noise over the model, so a thinning crown loses whole clumps rather than pixels. */
  float clumps(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(hash3(i), hash3(i + vec3(1, 0, 0)), f.x), mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), f.x), f.y);
    float b = mix(mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), f.x), mix(hash3(i + vec3(0, 1, 1)), hash3(i + vec3(1, 1, 1)), f.x), f.y);
    return mix(a, b, f.z);
  }
  void main() {
    if (v_leaf < 0.999) {
      float cover = u_sheer > 0.0 ? hash3(vec3(floor(gl_FragCoord.xy), 0.0)) : clumps(v_grain);
      if (cover > v_leaf) discard;
    }
    // A face turned from the sun is in its own shadow; one turned to it is in whatever stands between. Near
    // edge-on the map cannot tell which, so the two ease into each other.
    float facing = clamp(v_facing, 0.0, 1.0);
    float shadowed = sunShade(v_sun, sqrt(1.0 - facing * facing) / max(facing, 0.2));
    float shade = u_sunOn > 0.0 ? mix(u_sunOn, shadowed, smoothstep(-0.3, 0.3, v_facing)) : 0.0;
    fragColor = vec4(mix(v_color, u_shadowColor, u_shadowAlpha * shade), 1.0);
  }`

export const OPAQUE_FS = `#version 300 es
  precision highp float;
  uniform float u_shadowAlpha;
  uniform vec3 u_shadowColor;
  in vec3 v_color;
  in float v_leaf;
  in vec3 v_grain;
  in vec4 v_sun;
  in float v_facing;
  out vec4 fragColor;
  ${SUN_SHADOW_GLSL}
  void main() {
    float facing = clamp(v_facing, 0.0, 1.0);
    float shadowed = sunShade(v_sun, sqrt(1.0 - facing * facing) / max(facing, 0.2));
    float shade = u_sunOn > 0.0 ? mix(u_sunOn, shadowed, smoothstep(-0.3, 0.3, v_facing)) : 0.0;
    fragColor = vec4(mix(v_color, u_shadowColor, u_shadowAlpha * shade), 1.0);
  }`

/**
 * Roles that flutter in the wind, by amplitude as a share of the model's height.
 * The wave is in the vertex shader; it runs for `FLUTTER_MS` once the map
 * settles, then holds still so the map goes idle again. Every flutter frame
 * repaints the whole map, so it is kept short.
 */
export const FLUTTER: Record<string, number> = { pennant: 0.035 }

/**
 * Models that are lamps at night: metres their pool of light reaches on the ground, its linear colour, and the
 * glow round the lamp itself, by the share of the model's height it hangs at and its radius in metres.
 */
export const LAMPS: Record<string, { reach: number; color: [number, number, number]; head: number; glow: number }> = {
  'street-lamp': { reach: 12, color: [0.5, 0.36, 0.19], head: 0.93, glow: 0.9 },
}

/** How bright the glow round a lamp is, against its pool. */
export const LAMP_GLOW = 0.6

export const LOC = { a_position: 0, a_normal: 1, a_offset: 2, a_shape: 3, a_shade: 4, a_tint: 5, a_slope: 6, a_life: 7 }

export const DEPTH_FS = `
  precision mediump float;
  void main() { gl_FragColor = vec4(1.0); }`

/** The object where it stands, for the sun's shadow map: `VS` without the light, the flutter or the growth, so a cached map is never caught mid-entrance. */
export const SUN_VS = `
  uniform mat4 u_matrix;
  attribute vec3 a_position;
  attribute vec3 a_offset;
  attribute vec4 a_shape;
  attribute vec2 a_slope;
  void main() {
    float c = cos(a_shape.z);
    float s = sin(a_shape.z);
    vec3 p = vec3(a_position.x * a_shape.w, -a_position.z, a_position.y);
    p = vec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z);
    vec2 across = p.xy * a_shape.y;
    gl_Position = u_matrix * vec4(a_offset + vec3(across, p.z * a_shape.x + dot(a_slope, across)), 1.0);
  }`
