import {
  FLOODLIGHT,
  GROUND_GRID,
  NEON_GLOW,
  ROLE,
  MAX_ENTRANCES,
} from '@/lib/map-objects/landmarks/landmarks'
import { MAX_BATCH_MATERIALS } from '@/lib/map-objects/landmarks/landmark-batches'
import { FACADE_GLSL, FACADE_SHADE_GLSL, FACADE_STYLE } from '@/lib/map/lighting/facade-shader'
import { SUN_SHADOW_GLSL } from '@/lib/map/lighting/sun-shadow'
import { LAMP_LIGHT_GLSL } from '@/lib/map/lighting/lamp-light'

/** Metres under the sampled ground still seeded, where the terrain mesh dips between samples. */
const SEED_BELOW = 0.5

/** Metres up to which a part closes in the ground under it in full, and from which it does not: a span high over the water. */
const SEED_REACH = [6, 20]

/** Locations shared by both programs, so one VAO serves the draw and the shadow. */
export const LOC = { a_position: 0, a_normal: 1, a_uv: 2, a_material: 3, a_floodlight: 4 }

/**
 * The terrain under a landmark, for its contact shading only: the drawn
 * ground over the placed origin, in model units, on a GROUND_GRID² grid over
 * its plan extent (`u_bounds`: minX, minZ, maxX, maxZ); see `groundModel`.
 * `u_ground_at` is the street a sunk model meets, and `u_floor` clips what
 * goes under the flat map with the terrain off; see `elevationGround`.
 */
const GROUND = `
  uniform float u_ground[${GROUND_GRID * GROUND_GRID}];
  uniform vec4 u_bounds;
  uniform float u_ground_at;
  uniform float u_floor;
  float groundAt(int i, int j) { return u_ground[j * ${GROUND_GRID} + i]; }
  /** At a plan point, held at the grid's edge beyond it. */
  float groundUnder(vec2 xz) {
    vec2 span = max(u_bounds.zw - u_bounds.xy, vec2(1e-3));
    vec2 g = clamp((xz - u_bounds.xy) / span, 0.0, 1.0) * float(${GROUND_GRID - 1});
    ivec2 c = min(ivec2(floor(g)), ivec2(${GROUND_GRID - 2}));
    vec2 f = g - vec2(c);
    return mix(
      mix(groundAt(c.x, c.y), groundAt(c.x + 1, c.y), f.x),
      mix(groundAt(c.x, c.y + 1), groundAt(c.x + 1, c.y + 1), f.x),
      f.y);
  }`

/** Outside the clip volume, where a vertex goes to not be drawn. */
const OFF_SCREEN = 'vec4(0.0, 0.0, 2.0, 1.0)'

const ATTRIBUTES = `
  layout(location = 0) in vec3 a_position;
  layout(location = 1) in vec3 a_normal;
  layout(location = 2) in vec2 a_uv;
  layout(location = 3) in float a_material;
  layout(location = 4) in float a_floodlight;`

/**
 * Where a moving part stands this frame, in model space: its node's matrix
 * from `poseGlb`, rigid, so its upper 3×3 turns normals too. The identity for
 * everything that does not move.
 */
const NODE = `
  uniform mat4 u_node;`

/**
 * Model space → the map's frame, in metres around the anchor: east, south,
 * up. `u_node` moves a turning part within the model; `u_local` carries the
 * axis swap, the bearing and the scale; `u_matrix` the anchor's position and
 * the camera, composed in double precision on the CPU so a model is not
 * quantised to the four-metre float32 grid mercator coordinates land on.
 */
export const DRAW_VS = `#version 300 es
  uniform mat4 u_matrix;
  uniform mat3 u_local;
  uniform mat3 u_turn;
  /** Per source primitive of the batch, by \`a_material\`: sRGB colour, and linear emission. */
  uniform vec3 u_colors[${MAX_BATCH_MATERIALS}];
  uniform vec4 u_emissions[${MAX_BATCH_MATERIALS}];
  ${NODE}
  ${GROUND}
  ${ATTRIBUTES}
  out vec3 v_normal;
  out vec2 v_uv;
  out float v_floor;
  uniform float u_scale;
  /** Model-space metres (x, z, up) and normal, before the bearing and the ground: where on its facade a fragment is. */
  out vec3 v_model;
  out vec3 v_modelNormal;
  /** Clip ← anchor metres, for the sun's shadow map; see sun-shadow.ts. */
  uniform mat4 u_sun;
  out vec4 v_sun;
  /** The lamplight's texture coordinates ← anchor metres; see lamp-light.ts. */
  uniform mat4 u_lightUv;
  out vec2 v_lightUv;
  /** Anchor metres, for the glass's view angle; see GLASS_EDGE. */
  out vec3 v_anchor;
  flat out vec3 v_color;
  flat out vec3 v_emission;
  /** What a material is drawn as: ${ROLE.window} window glass, ${ROLE.lamp} a lamp, ${ROLE.neon} a lit sign, and so on; see \`materialRole\`. */
  flat out float v_role;
  out float v_floodlight;
  /** Metres above the ground the model stands on, for contact occlusion. */
  out float v_above;
  uniform float u_night;
  void main() {
    int m = int(a_material);
    v_floodlight = a_floodlight;
    v_color = u_colors[m];
    v_emission = u_emissions[m].rgb;
    v_role = u_emissions[m].a;
    v_normal = u_turn * (mat3(u_node) * a_normal);
    v_uv = a_uv;
    vec3 p = (u_node * vec4(a_position, 1.0)).xyz;
    vec3 q = u_local * p;
    v_floor = q.z - u_floor;
    v_above = (p.y - groundUnder(p.xz) - u_ground_at) * u_scale;
    v_model = vec3(p.x, p.z, p.y) * u_scale;
    v_modelNormal = mat3(u_node) * a_normal;
    v_sun = u_sun * vec4(q, 1.0);
    v_lightUv = (u_lightUv * vec4(q, 1.0)).xy;
    v_anchor = q;
    gl_Position = u_matrix * vec4(q, 1.0);
    // A lamp is drawn lit, at night, or not at all, and casts no shadow: the sun's pass leaves u_night 0.
    if (v_role == ${ROLE.lamp}.0 && u_night < 0.5) gl_Position = ${OFF_SCREEN};
  }`

/**
 * The mask, kept legible at a distance.
 *
 * An alpha-tested lattice has thin strokes, and the mip chain averages a thin
 * stroke into its transparent neighbours — by the time a tower is a few
 * hundred pixels tall every texel is under the cutoff and the ironwork
 * dissolves. Scaling alpha up with the mip level being sampled (Ben Golus's
 * correction for alpha-tested foliage) keeps the coverage roughly constant.
 */
const MASK = `
  uniform sampler2D u_mask;
  uniform float u_cutoff;
  in vec2 v_uv;
  void cut() {
    if (u_cutoff < 0.0) return;
    float a = texture(u_mask, v_uv).a;
    vec2 texels = v_uv * vec2(textureSize(u_mask, 0));
    vec2 d = max(abs(dFdx(texels)), abs(dFdy(texels)));
    a *= 1.0 + max(0.0, log2(max(d.x, d.y))) * 0.3;
    if (a < u_cutoff) discard;
  }`

/** Landmarks taller than this, in metres, have their top floodlit at night, over this share of their height. */
export const CROWN_MIN_HEIGHT = 120

export const CROWN_SHARE = 0.08

/** Landmarks are lit more often than ordinary buildings: they are what a skyline is known by. */
const LANDMARK_LIT_SHARE = 2.5

/** Metres below which a model's windows are not divided into storeys. */
const FACADE_MIN_HEIGHT = 8

/**
 * MapLibre's fill-extrusion lighting, so a landmark stands in the same light
 * as its street: a clamped dot against the style light, remapped through its
 * intensity and lifted for dark colours.
 *
 * Plus a sky term, which buildings do not need and sculpture does. The
 * extrusion formula only ever lights walls and flat roofs; on a figure it
 * leaves every face turned from the sun at one flat value, and a statue
 * reads as a cut-out. Letting faces that look up catch a little more light
 * and faces that look down a little less gives the folds and the arm their
 * shape, without moving the brightness of a wall away from its neighbours.
 *
 * Before any of that a material is pulled toward the map's own building
 * colour (`harmony`), and window glass takes the same procedural facade as
 * the extrusions, so a landmark's lit windows are the city's. Doors still
 * glow by emission, added in linear light as Open Landmarks' renderer does.
 */
/** Metres across a wire, as its model draws it. */
const WIRE_WIDTH = 0.35

/** Pixel coverage over which a fan's in-between wires fade in. */
const FINE_WIRE = [0.9, 1.6]

/**
 * How much more opaque glass gets toward edge-on: by `strength` times
 * (1 - cos θ)^`power`, θ between its normal and the view. Matches the
 * landmarks repo's preview renderer.
 */
const GLASS_EDGE = { strength: 0.85, power: 3 }

/**
 * The map's own materials (see `SURFACE_ROLES`): foliage drifts toward its
 * bluer green and in value over `scale` metres, as a stand of the object
 * layer's trees does tree by tree; grass by a few percent over wider
 * patches. Lawns and walkways seen from above are drawn at the map's flat
 * colour, shadows aside, so a deck meets the path it carries on from
 * without a seam; their sides and anything sloped are lit as the rest.
 */
const SURFACE = {
  foliage: { scale: 0.35, value: [0.88, 1.08] as const },
  grass: { scale: 0.2, value: [0.95, 1.04] as const },
  /** n.z over which a face goes from lit to flat. */
  flat: [0.8, 0.97] as const,
  /** How dark the sun's shadow is on a flat surface: the buildings' on the ground. */
  shadow: 0.25,
}

const SURFACE_GLSL = `
  uniform vec3 u_foliageAlt;
  float hash3(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
  }
  /** Value noise, 0–1, smooth between whole-unit lattice points. */
  float noise3(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
      mix(mix(hash3(i), hash3(i + vec3(1, 0, 0)), f.x), mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), f.x), f.y),
      mix(mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), f.x), mix(hash3(i + vec3(0, 1, 1)), hash3(i + vec3(1, 1, 1)), f.x), f.y),
      f.z);
  }
  bool isSurface(float role) { return role >= ${ROLE.foliage}.0 && role <= ${ROLE.pathCasing}.0; }
  bool isFlatSurface(float role) { return role >= ${ROLE.grass}.0 && role <= ${ROLE.pathCasing}.0; }
  vec3 surfaceColor(vec3 base, float role, vec3 at) {
    if (role == ${ROLE.foliage}.0) {
      float patches = noise3(at * ${SURFACE.foliage.scale.toFixed(2)});
      base = mix(base, u_foliageAlt, smoothstep(0.25, 0.75, patches));
      return base * mix(${SURFACE.foliage.value[0].toFixed(2)}, ${SURFACE.foliage.value[1].toFixed(2)}, noise3(at * ${(SURFACE.foliage.scale * 3).toFixed(2)} + 7.0));
    }
    if (role == ${ROLE.grass}.0) return base * mix(${SURFACE.grass.value[0].toFixed(2)}, ${SURFACE.grass.value[1].toFixed(2)}, noise3(at * ${SURFACE.grass.scale.toFixed(2)}));
    return base;
  }`

export const DRAW_FS = `#version 300 es
  precision highp float;
  flat in vec3 v_color;
  /** 1 when the primitive's texture paints its surface rather than only cutting it. */
  uniform float u_painted;
  uniform float u_ghost;
  uniform vec3 u_palette;
  uniform float u_harmony;
  uniform float u_harmonyFloor;
  uniform float u_harmonyNeutral;
  uniform float u_paint_lift;
  uniform float u_paint_tone;
  uniform vec3 u_lightpos;
  uniform float u_lightintensity;
  /** Metres from the model's ground to its top, and the share of that lit as a crown at night. */
  uniform float u_height;
  uniform float u_crown;
  uniform float u_seed;
  /** Emitted colour, linear, already scaled by its intensity. */
  flat in vec3 v_emission;
  flat in float v_role;
  /** How much of the night's floodlighting falls here, from the model's \`_FLOODLIGHT\`. */
  in float v_floodlight;
  /** 1 when a painted texture's alpha says where the panes are: 0 glass, 1 wall. */
  uniform float u_panes;
  /** Below 1 for translucent glass; see \`drawGlass\`. */
  uniform float u_opacity;
  /** The camera, in anchor metres; see \`eyeOf\`. */
  uniform vec3 u_eye;
  in vec3 v_anchor;
  in vec3 v_normal;
  in vec3 v_model;
  in vec3 v_modelNormal;
  in vec4 v_sun;
  ${SUN_SHADOW_GLSL}
  in vec2 v_lightUv;
  ${LAMP_LIGHT_GLSL}
  /** Metres above the flat map's ground; see u_floor. */
  in float v_floor;
  in float v_above;
  /** The buildings' contact shading up the foot of a wall: its strength, and its reach as a share of the height. */
  uniform float u_occlusion;
  uniform float u_band;
  ${MASK}
  ${FACADE_GLSL}
  ${FACADE_SHADE_GLSL}
  ${SURFACE_GLSL}
  out vec4 fragColor;
  const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
  /** The share of a pixel a wire covers, drawn as its opacity: a fan of them finer than a pixel is a haze rather than moiré. */
  float wireCover() {
    return ${WIRE_WIDTH.toFixed(2)} / max(length(fwidth(v_model)), 1e-4);
  }
  void main() {
    if (v_floor < 0.0) discard;
    cut();
    float cover = wireCover();
    // The in-between wires fade out as the fan closes up, so far off it reads as a fan rather than a net.
    float alpha = v_role == ${ROLE.wire}.0 ? min(cover, 1.0)
      : v_role == ${ROLE.fineWire}.0 ? min(cover, 1.0) * smoothstep(${FINE_WIRE[0].toFixed(2)}, ${FINE_WIRE[1].toFixed(2)}, cover)
      : 1.0;
    if (alpha < 0.02) discard;
    // A painted texture carries the surface's colour, multiplied by the
    // material's — which is how a facade gets a grid of windows that
    // mipmaps to the right tone at a distance instead of shimmering.
    vec4 paint = u_painted > 0.5 ? texture(u_mask, v_uv) : vec4(1.0);
    vec3 base = v_color * paint.rgb;
    vec3 own = base;
    // Glass keeps most of its own tint: seen through, a pale blue is what makes it read as glass. A sign keeps all of its colour.
    bool glass = u_opacity < 1.0;
    bool neon = v_role == ${ROLE.neon}.0;
    // The map's own colours are already the map's: nothing to pull toward it.
    bool surface = isSurface(v_role);
    vec3 pulled = u_palette * mix(u_harmonyFloor, 0.95, dot(base, LUMA));
    vec3 toned = min(base * dot(pulled, LUMA) / max(dot(base, LUMA), 0.02), 1.0);
    base = glass || neon ? base : surface ? surfaceColor(base, v_role, v_model) : mix(base + (1.0 - base) * u_paint_lift, toned, u_paint_tone);
    // White and grey take the night colour; a coloured material keeps its own hue.
    float chroma = (max(base.r, max(base.g, base.b)) - min(base.r, min(base.g, base.b))) / max(max(base.r, max(base.g, base.b)), 0.02);
    float harmony = mix(max(u_harmony, u_harmonyNeutral), u_harmony, smoothstep(0.08, 0.35, chroma));
    base = mix(base, pulled, neon || surface ? 0.0 : glass ? u_harmony * 0.3 : harmony);
    vec3 n = normalize(v_normal);
    // A double-sided face seen from behind is lit as the side you can see.
    if (!gl_FrontFacing) n = -n;
    float value = dot(base, LUMA);
    float facing = clamp(dot(n, normalize(u_lightpos)), 0.0, 1.0);
    float inShadow = facing > 0.0 ? sunShade(v_sun, sqrt(1.0 - facing * facing) / max(facing, 0.2)) : 0.0;
    float directional = clamp(dot(n, u_lightpos), 0.0, 1.0) * (1.0 - inShadow);
    directional = mix(1.0 - u_lightintensity, max(1.0 - value + u_lightintensity, 1.0), directional);
    // Glass reflects the sky whichever way it faces, so it is barely shaded.
    if (glass) directional = mix(directional, 1.0, 0.7);
    float sky = mix(0.84, 1.05, n.z * 0.5 + 0.5);
    vec3 shaded = clamp((base + 0.03) * directional * sky * (1.0 - 0.1 * inShadow), 0.0, 1.0);
    // The building shader's band, so a landmark's foot darkens as its neighbours' do; faces turned up are ground, not wall.
    float rise = max(v_above, 0.0) / max(u_height, 1.0);
    float band = rise < u_band ? (exp(-3.0 * rise / u_band) - 0.0498) * 1.0524 : 0.0;
    shaded *= 1.0 - u_occlusion * band * (1.0 - smoothstep(0.7, 0.95, n.z));
    if (isFlatSurface(v_role))
      shaded = mix(shaded, base * (1.0 - ${SURFACE.shadow.toFixed(2)} * inShadow), smoothstep(${SURFACE.flat[0].toFixed(2)}, ${SURFACE.flat[1].toFixed(2)}, n.z));
    if (v_role == ${ROLE.window}.0) {
      vec3 mn = abs(v_modelNormal);
      bool wall = mn.y < 0.6;
      // Too small for storeys, a model's windows are one pane, half lit.
      vec3 f = u_height < ${FACADE_MIN_HEIGHT.toFixed(1)}
        ? vec3(1.0, 0.5, u_seed)
        : facade(mn.x > mn.z ? v_model.y : v_model.x, v_model.z, u_height, u_seed,
            u_height > 36.0 ? ${FACADE_STYLE.curtain}.0 : ${FACADE_STYLE.punched}.0, ${LANDMARK_LIT_SHARE.toFixed(2)});
      // A painted facade draws its own panes; plain glass takes the grid.
      f.x = u_panes > 0.5 ? 1.0 - paint.a : (wall ? f.x : 1.0);
      if (!wall) f.y = 0.0;
      shaded = facadeShade(shaded, f);
    }
    shaded += (base + 0.06) * lampLight(v_lightUv, v_above);
    // Floodlit crowns, as a skyline's tallest towers are.
    float crown = u_night * smoothstep(u_height * (1.0 - u_crown), u_height, v_model.z) * step(0.001, u_crown);
    // Floodlights stand below and to one side: a face turned up or away takes less of them.
    float flood = mix(1.0, ${FLOODLIGHT.roof.toFixed(2)}, smoothstep(0.2, 0.9, n.z))
      * (1.0 - ${FLOODLIGHT.relief.toFixed(2)} * (0.5 - 0.5 * dot(n.xy, vec2(0.6, -0.8))));
    shaded = mix(shaded, u_windowLight * 0.9 * flood, crown * 0.45);
    vec3 floodlit = min(v_color * paint.rgb * vec3(${FLOODLIGHT.color.map(c => c.toFixed(3)).join(', ')}) * flood, 1.0);
    shaded = mix(shaded, floodlit, clamp(v_floodlight, 0.0, 1.0) * u_night * ${FLOODLIGHT.strength.toFixed(2)});
    if (v_emission != vec3(0.0)) {
      vec3 lit = pow(shaded, vec3(2.2)) + v_emission;
      shaded = pow(clamp(lit, 0.0, 1.0), vec3(1.0 / 2.2));
    }
    // A lamp is its light, unshaded.
    if (v_role == ${ROLE.lamp}.0) shaded = pow(min(v_emission, 1.0), vec3(1.0 / 2.2));
    // A lit sign is its own colour, brightest face on, so a lightbox still reads as a box.
    if (neon) {
      vec3 glow = pow(min(pow(own, vec3(2.2)) * ${NEON_GLOW.gain.toFixed(2)} + ${NEON_GLOW.lift.toFixed(2)}, 1.0), vec3(1.0 / 2.2));
      glow *= mix(${NEON_GLOW.edge.toFixed(2)}, 1.0, abs(dot(n, normalize(u_eye - v_anchor))));
      shaded = mix(shaded, glow, u_night);
    }
    // Glass seen edge-on is nearly opaque, as real glass is: a pane's
    // silhouette and its fins draw as tinted lines while a pane seen face on
    // stays clear.
    float opacity = u_opacity;
    if (glass) {
      float facingEye = abs(dot(n, normalize(u_eye - v_anchor)));
      opacity = mix(u_opacity, 1.0, ${GLASS_EDGE.strength.toFixed(2)} * pow(1.0 - facingEye, ${GLASS_EDGE.power.toFixed(1)}));
    }
    fragColor = vec4(shaded, alpha * opacity * u_ghost);
  }`

/** Depth only, into the sun's shadow map; the mask still cuts a lattice's holes. */
export const SUN_DEPTH_FS = `#version 300 es
  precision highp float;
  ${MASK}
  out vec4 fragColor;
  void main() {
    cut();
    fragColor = vec4(0.0);
  }`

/** Where the model meets the ground, for the shading's ground occlusion: the low slab of it, as the buildings' footprints are. */
export const SEED_FS = `#version 300 es
  precision highp float;
  in float v_above;
  ${MASK}
  out vec4 fragColor;
  void main() {
    if (v_above < -${SEED_BELOW.toFixed(1)}) discard;
    cut();
    fragColor = vec4(1.0 - smoothstep(${SEED_REACH[0].toFixed(1)}, ${SEED_REACH[1].toFixed(1)}, v_above));
  }`

/** Metres a door may sit under the flat map's ground and still glow: doors are set on it. */
const GLOW_FLOOR_SLACK = 0.5

/**
 * A lit doorway's glow: a soft disc that always faces the camera, added onto
 * whatever is behind it. One quad per entrance, its centre read from a
 * uniform array by instance, so a landmark's doors are one draw with no
 * buffers of their own.
 *
 * The camera's right and up come from the matrix's first two rows, which in
 * this frame (metres, uniform scale) are those axes up to scale. The disc is
 * then pulled toward the camera by its radius: a door sits in a wall and on
 * the ground, and a disc centred there would lose half of itself to each.
 */
export const GLOW_VS = `#version 300 es
  uniform mat4 u_matrix;
  uniform mat3 u_local;
  uniform vec3 u_points[${MAX_ENTRANCES}];
  uniform float u_radius;
  uniform float u_floor;
  layout(location = 0) in vec2 a_corner;
  out vec2 v_corner;
  void main() {
    vec3 centre = u_local * u_points[gl_InstanceID];
    // A door below the flat map's ground is not drawn, so neither is its glow.
    if (centre.z < u_floor - ${GLOW_FLOOR_SLACK.toFixed(1)}) {
      gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
      return;
    }
    mat4 m = u_matrix;
    vec3 right = normalize(vec3(m[0][0], m[1][0], m[2][0]));
    vec3 up = normalize(vec3(m[0][1], m[1][1], m[2][1]));
    vec3 away = normalize(vec3(m[0][3], m[1][3], m[2][3]));
    vec3 p = centre + (right * a_corner.x + up * a_corner.y - away) * u_radius;
    v_corner = a_corner;
    gl_Position = u_matrix * vec4(p, 1.0);
  }`

export const GLOW_FS = `#version 300 es
  precision highp float;
  uniform vec3 u_glow;
  uniform float u_opacity;
  in vec2 v_corner;
  out vec4 fragColor;
  void main() {
    float fall = 1.0 - clamp(length(v_corner), 0.0, 1.0);
    fragColor = vec4(u_glow, u_opacity * fall * fall);
  }`

/** Metres a flat sign's glow is pulled toward the camera, clear of its wall. */
const HALO_PULL = 0.5

/**
 * A lit sign's glow: a card per sign from `neonHalos`, in the sign's own
 * plane or, for a chunky one, facing the camera, fading out over its margin
 * past the sign's edge. Instanced from the model's own buffer, and pulled
 * toward the camera so the wall a sign is mounted on does not cut it.
 */
export const HALO_VS = `#version 300 es
  uniform mat4 u_matrix;
  uniform mat3 u_local;
  layout(location = 0) in vec2 a_corner;
  layout(location = 1) in vec3 a_centre;
  layout(location = 2) in vec3 a_u;
  layout(location = 3) in vec3 a_v;
  /** sRGB colour, and the margin in model metres. */
  layout(location = 4) in vec4 a_glow;
  /** Strength, and 1 for a disc. */
  layout(location = 5) in vec2 a_kind;
  out vec2 v_at;
  flat out vec2 v_half;
  flat out float v_margin;
  flat out vec4 v_glow;
  flat out float v_disc;
  void main() {
    vec3 centre = u_local * a_centre;
    mat4 m = u_matrix;
    vec3 away = normalize(vec3(m[0][3], m[1][3], m[2][3]));
    vec3 du = u_local * a_u, dv = u_local * a_v;
    vec2 extent = vec2(length(du), length(dv));
    bool disc = a_kind.y > 0.5;
    if (disc) {
      du = normalize(vec3(m[0][0], m[1][0], m[2][0]));
      dv = normalize(vec3(m[0][1], m[1][1], m[2][1]));
      extent = vec2(extent.x);
    } else {
      du /= max(extent.x, 1e-4);
      dv /= max(extent.y, 1e-4);
    }
    float margin = a_glow.w * length(u_local[0]);
    vec2 reach = extent + margin;
    vec3 p = centre + du * a_corner.x * reach.x + dv * a_corner.y * reach.y - away * (disc ? extent.x : ${HALO_PULL.toFixed(1)});
    v_at = a_corner * reach;
    v_half = extent;
    v_margin = margin;
    v_glow = vec4(a_glow.rgb, a_kind.x);
    v_disc = a_kind.y;
    gl_Position = u_matrix * vec4(p, 1.0);
  }`

export const HALO_FS = `#version 300 es
  precision highp float;
  uniform float u_opacity;
  in vec2 v_at;
  flat in vec2 v_half;
  flat in float v_margin;
  flat in vec4 v_glow;
  flat in float v_disc;
  out vec4 fragColor;
  void main() {
    float d = v_disc > 0.5 ? max(length(v_at) - v_half.x, 0.0) : length(max(abs(v_at) - v_half, 0.0));
    float fall = 1.0 - clamp(d / v_margin, 0.0, 1.0);
    fragColor = vec4(v_glow.rgb, u_opacity * v_glow.a * fall * fall);
  }`

/** Metres from a door's glow's centre to where it fades out. */
export const GLOW_RADIUS = 2.5
