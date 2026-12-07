// Full-immersion 360° environments for the PICO sky Stage. Coordinates are metres around the
// viewer with the floor at y = 0. Only features already proven on PICO OS 6 are used: unlit
// opaque materials, vertex colours, embedded PNG textures and looping node TRS animation.
import { deflateSync } from "node:zlib";

// Scenery is authored at half the reference scale so the dome stays well inside the far clip
// plane; uniform scaling leaves every angular size unchanged. Snow stays at true scale.
const SCENERY_SCALE = .5;

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(bytes) {
  let c = 0xffffffff;
  for (const byte of bytes) c = crcTable[(c ^ byte) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}
function pngChunk(type, data) {
  const body = Buffer.concat([Buffer.from(type, "ascii"), data]);
  const out = Buffer.alloc(body.length + 8);
  out.writeUInt32BE(data.length, 0);
  body.copy(out, 4);
  out.writeUInt32BE(crc32(body), body.length + 4);
  return out;
}
function encodePng(width, height, rgb) {
  const stride = width * 3;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) Buffer.from(rgb.buffer, y * stride, stride).copy(raw, y * (stride + 1) + 1);
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8; header[9] = 2;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    pngChunk("IHDR", header),
    pngChunk("IDAT", deflateSync(raw, { level: 9 })),
    pngChunk("IEND", Buffer.alloc(0)),
  ]);
}

export class GlbBuilder {
  constructor(generator) {
    this.json = {
      asset: { version: "2.0", generator },
      extensionsUsed: ["KHR_materials_unlit"],
      scenes: [{ nodes: [] }], scene: 0,
      nodes: [], meshes: [], materials: [], accessors: [], bufferViews: [], buffers: [{ byteLength: 0 }],
    };
    this.parts = [];
    this.length = 0;
  }
  view(bytes, target) {
    const byteOffset = this.length;
    const pad = (4 - bytes.length % 4) % 4;
    this.parts.push(bytes, Buffer.alloc(pad));
    this.length += bytes.length + pad;
    this.json.bufferViews.push({ buffer: 0, byteOffset, byteLength: bytes.length, ...(target ? { target } : {}) });
    return this.json.bufferViews.length - 1;
  }
  accessor(array, type, target) {
    const size = { SCALAR: 1, VEC2: 2, VEC3: 3, VEC4: 4 }[type];
    const accessor = {
      bufferView: this.view(Buffer.from(array.buffer, array.byteOffset, array.byteLength), target),
      componentType: array instanceof Uint32Array ? 5125 : 5126,
      count: array.length / size,
      type,
    };
    if (array instanceof Float32Array) {
      accessor.min = Array(size).fill(Infinity);
      accessor.max = Array(size).fill(-Infinity);
      array.forEach((value, index) => {
        accessor.min[index % size] = Math.min(accessor.min[index % size], value);
        accessor.max[index % size] = Math.max(accessor.max[index % size], value);
      });
    }
    this.json.accessors.push(accessor);
    return this.json.accessors.length - 1;
  }
  material(texture) {
    this.json.materials.push({
      doubleSided: true,
      alphaMode: "OPAQUE",
      extensions: { KHR_materials_unlit: {} },
      pbrMetallicRoughness: { metallicFactor: 0, roughnessFactor: 1, ...(texture === undefined ? {} : { baseColorTexture: { index: texture } }) },
    });
    return this.json.materials.length - 1;
  }
  texture(png) {
    this.json.images ??= [];
    this.json.textures ??= [];
    this.json.images.push({ bufferView: this.view(png), mimeType: "image/png" });
    this.json.textures.push({ source: this.json.images.length - 1 });
    return this.json.textures.length - 1;
  }
  mesh({ positions, colors, uvs, indices, material }) {
    const attributes = { POSITION: this.accessor(new Float32Array(positions), "VEC3", 34962) };
    if (colors) attributes.COLOR_0 = this.accessor(new Float32Array(colors), "VEC4", 34962);
    if (uvs) attributes.TEXCOORD_0 = this.accessor(new Float32Array(uvs), "VEC2", 34962);
    const primitive = { attributes, material };
    if (indices) primitive.indices = this.accessor(new Uint32Array(indices), "SCALAR", 34963);
    this.json.meshes.push({ primitives: [primitive] });
    return this.json.meshes.length - 1;
  }
  node(node, parent) {
    this.json.nodes.push(node);
    const index = this.json.nodes.length - 1;
    if (parent === undefined) this.json.scenes[0].nodes.push(index);
    else (this.json.nodes[parent].children ??= []).push(index);
    return index;
  }
  build() {
    const binary = Buffer.concat(this.parts);
    this.json.buffers[0].byteLength = binary.length;
    const json = Buffer.from(JSON.stringify(this.json));
    const jsonChunk = Buffer.concat([json, Buffer.alloc((4 - json.length % 4) % 4, 0x20)]);
    const glb = Buffer.alloc(28 + jsonChunk.length + binary.length);
    glb.writeUInt32LE(0x46546c67, 0); glb.writeUInt32LE(2, 4); glb.writeUInt32LE(glb.length, 8);
    glb.writeUInt32LE(jsonChunk.length, 12); glb.writeUInt32LE(0x4e4f534a, 16); jsonChunk.copy(glb, 20);
    const binHeader = 20 + jsonChunk.length;
    glb.writeUInt32LE(binary.length, binHeader); glb.writeUInt32LE(0x004e4942, binHeader + 4);
    binary.copy(glb, binHeader + 8);
    return glb;
  }
}

// Deterministic randomness keeps the generated assets byte-stable between builds.
function seeded(seed) {
  return () => {
    seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const fract = value => value - Math.floor(value);
const clamp01 = value => Math.min(1, Math.max(0, value));
const smoothstep = (edge0, edge1, x) => {
  const t = clamp01((x - edge0) / (edge1 - edge0));
  return t * t * (3 - 2 * t);
};
const mix = (a, b, t) => a.map((value, index) => value + (b[index] - value) * t);
const hash = (x, y) => fract(Math.sin(x * 127.1 + y * 311.7) * 43758.5453123);
function noise(x, y) {
  const ix = Math.floor(x), iy = Math.floor(y), fx = x - ix, fy = y - iy;
  const ux = fx * fx * (3 - 2 * fx), uy = fy * fy * (3 - 2 * fy);
  const a = hash(ix, iy), b = hash(ix + 1, iy), c = hash(ix, iy + 1), d = hash(ix + 1, iy + 1);
  return a + (b - a) * ux + (c - a) * uy * (1 - ux) + (d - b) * ux * uy;
}
const srgbToLinear = c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4;
export const hex = value => [1, 3, 5].map(i => srgbToLinear(parseInt(value.slice(i, i + 2), 16) / 255));

// Paints an equirectangular texture whose rows run from zenith to nadir, matching skyDome().
// Only smooth content belongs here (gradients, aurora, clouds): it stays soft when the headset
// magnifies the texture, whereas hard-edged detail like stars turns into visible squares.
// Triangular dither hides 8-bit banding in the dark night gradient.
// A band (phiStart..phiEnd, measured from the zenith) paints only that slice of the sphere.
function paintSky(width, height, shade, phiStart = 0, phiEnd = Math.PI) {
  const rgb = new Uint8Array(width * height * 3);
  const random = seeded(width + height);
  for (let row = 0; row < height; row++) {
    const phi = phiStart + (row + .5) / height * (phiEnd - phiStart);
    for (let column = 0; column < width; column++) {
      const theta = (column + .5) / width * Math.PI * 2;
      const color = shade([Math.sin(phi) * Math.cos(theta), Math.cos(phi), Math.sin(phi) * Math.sin(theta)]);
      const offset = (row * width + column) * 3;
      for (let channel = 0; channel < 3; channel++) {
        const dither = random() + random() - 1;
        rgb[offset + channel] = Math.round(Math.min(255, Math.max(0, clamp01(color[channel]) * 255 + dither)));
      }
    }
  }
  return encodePng(width, height, rgb);
}

function skyDome(radius, rings = 48, slices = 96, phiStart = 0, phiEnd = Math.PI) {
  const positions = [], uvs = [], indices = [];
  for (let ring = 0; ring <= rings; ring++) {
    const phi = phiStart + ring / rings * (phiEnd - phiStart);
    for (let slice = 0; slice <= slices; slice++) {
      const theta = slice / slices * Math.PI * 2;
      positions.push(Math.sin(phi) * Math.cos(theta) * radius, Math.cos(phi) * radius, Math.sin(phi) * Math.sin(theta) * radius);
      uvs.push(slice / slices, ring / rings);
    }
  }
  for (let ring = 0; ring < rings; ring++) for (let slice = 0; slice < slices; slice++) {
    const a = ring * (slices + 1) + slice, b = a + slices + 1;
    indices.push(a, b, a + 1, a + 1, b, b + 1);
  }
  return { positions, uvs, indices };
}

// Stars are tiny four-point diamonds on the inside of the dome, so they stay crisp at any
// texture resolution. A few brighter, bluer stars give the field some depth.
function addStars(gltf, parent, radius, { count, seed, minY }) {
  const random = seeded(seed);
  const positions = [], colors = [], indices = [];
  const distance = radius * .985;
  for (let star = 0; star < count; star++) {
    const y = minY + (1 - minY) * Math.sqrt(random());
    const theta = random() * Math.PI * 2, radial = Math.sqrt(1 - y * y);
    const center = [Math.cos(theta) * radial * distance, y * distance, Math.sin(theta) * radial * distance];
    // Tangent axes of the sphere at this point.
    const east = [-Math.sin(theta), 0, Math.cos(theta)];
    const north = [-y * Math.cos(theta), radial, -y * Math.sin(theta)];
    const bright = random() < .08;
    const size = distance * (bright ? .0042 : .0018 + random() * .0016);
    const glow = bright ? 1 : .45 + random() * .45;
    const tint = random() < .3 ? [.78, .88, 1] : [1, 1, 1];
    const color = tint.map(c => srgbToLinear(c * glow));
    const base = positions.length / 3;
    for (const [e, n] of [[0, 1], [1, 0], [0, -1], [-1, 0]]) {
      positions.push(...center.map((c, i) => c + (east[i] * e + north[i] * n) * size));
      colors.push(...color, 1);
    }
    indices.push(base, base + 1, base + 2, base, base + 2, base + 3);
  }
  gltf.node({ name: "Stars", mesh: gltf.mesh({ positions, colors, indices, material: gltf.material() }) }, parent);
}

function groundDisc(radius, colorAt) {
  const positions = [], colors = [], indices = [];
  const rings = 28, slices = 72;
  positions.push(0, 0, 0); colors.push(...colorAt(0), 1);
  for (let ring = 1; ring <= rings; ring++) {
    const r = radius * (ring / rings) ** 1.6;
    for (let slice = 0; slice < slices; slice++) {
      const theta = slice / slices * Math.PI * 2;
      positions.push(Math.cos(theta) * r, 0, Math.sin(theta) * r);
      colors.push(...colorAt(r), 1);
    }
  }
  for (let slice = 0; slice < slices; slice++) indices.push(0, 1 + (slice + 1) % slices, 1 + slice);
  for (let ring = 1; ring < rings; ring++) for (let slice = 0; slice < slices; slice++) {
    const a = 1 + (ring - 1) * slices + slice, b = 1 + (ring - 1) * slices + (slice + 1) % slices;
    indices.push(a, b, a + slices, b, b + slices, a + slices);
  }
  return { positions, colors, indices };
}

// Exponential-squared fog, evaluated at the reference (unscaled) distance.
const fogged = (color, fogColor, density, distance) =>
  mix(color, fogColor, 1 - Math.exp(-((density * distance / SCENERY_SCALE) ** 2)));

// A once-subdivided icosahedron: in a flat unlit colour only the outline shows, and this one
// reads as round where an octahedron reads as a cube.
const FLAKE = (() => {
  const t = (1 + Math.sqrt(5)) / 2;
  let vertices = [[-1, t, 0], [1, t, 0], [-1, -t, 0], [1, -t, 0], [0, -1, t], [0, 1, t], [0, -1, -t], [0, 1, -t], [t, 0, -1], [t, 0, 1], [-t, 0, -1], [-t, 0, 1]];
  let faces = [[0, 11, 5], [0, 5, 1], [0, 1, 7], [0, 7, 10], [0, 10, 11], [1, 5, 9], [5, 11, 4], [11, 10, 2], [10, 7, 6], [7, 1, 8],
    [3, 9, 4], [3, 4, 2], [3, 2, 6], [3, 6, 8], [3, 8, 9], [4, 9, 5], [2, 4, 11], [6, 2, 10], [8, 6, 7], [9, 8, 1]];
  const midpoints = new Map();
  const midpoint = (a, b) => {
    const key = a < b ? `${a}_${b}` : `${b}_${a}`;
    if (!midpoints.has(key)) { vertices.push(vertices[a].map((v, i) => (v + vertices[b][i]) / 2)); midpoints.set(key, vertices.length - 1); }
    return midpoints.get(key);
  };
  faces = faces.flatMap(([a, b, c]) => {
    const ab = midpoint(a, b), bc = midpoint(b, c), ca = midpoint(c, a);
    return [[a, ab, ca], [b, bc, ab], [c, ca, bc], [ab, bc, ca]];
  });
  vertices = vertices.map(v => { const length = Math.hypot(...v); return v.map(c => c / length); });
  return { vertices, faces };
})();

// Each layer holds two identical 22 m columns; the app lowers it by exactly one column per loop,
// so the restart is seamless. Half the flakes fall close around the viewer so the snow reads as
// 3D. Flakes are delicate up close and grow with distance so far ones stay visible.
function addSnow(gltf, { color, seed }) {
  const random = seeded(seed);
  const material = gltf.material();
  const height = 22;
  return [1.0, 1.35, 1.7, 2.1].map((speed, layer) => {
    const positions = [], colors = [], indices = [];
    for (let flake = 0; flake < 150; flake++) {
      let x, z;
      if (flake % 2) {
        x = (random() - .5) * 45; z = (random() - .5) * 45;
      } else {
        const angle = random() * Math.PI * 2, distance = .9 + random() * 7;
        x = Math.cos(angle) * distance; z = Math.sin(angle) * distance;
      }
      const y = random() * height;
      const r = (.009 + random() * .009) * (1 + Math.hypot(x, z) / 5);
      for (const lift of [0, height]) {
        const base = positions.length / 3;
        for (const [dx, dy, dz] of FLAKE.vertices) {
          positions.push(x + dx * r, y + lift + dy * r, z + dz * r);
          colors.push(...color, 1);
        }
        for (const [a, b, c] of FLAKE.faces) indices.push(base + a, base + b, base + c);
      }
    }
    const name = `Snow ${layer}`;
    gltf.node({ name, mesh: gltf.mesh({ positions, colors, indices, material }) });
    return { node: name, speed, height, sway: .25, phase: layer };
  });
}

function cone(positions, colors, { x, z, baseY, height, bottom, top, yaw, color, shade }) {
  const segments = 7;
  for (let side = 0; side < segments; side++) {
    const a = yaw + side / segments * Math.PI * 2, b = yaw + (side + 1) / segments * Math.PI * 2;
    const quad = [
      [x + Math.cos(a) * bottom, baseY, z + Math.sin(a) * bottom],
      [x + Math.cos(b) * bottom, baseY, z + Math.sin(b) * bottom],
      [x + Math.cos(b) * top, baseY + height, z + Math.sin(b) * top],
      [x + Math.cos(a) * top, baseY + height, z + Math.sin(a) * top],
    ];
    const e1 = quad[1].map((v, i) => v - quad[0][i]), e2 = quad[3].map((v, i) => v - quad[0][i]);
    const n = [e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]];
    const length = Math.hypot(...n) || 1;
    // Flat shading: one colour per face.
    const faceColor = shade(color, n.map(v => v / length), Math.hypot(x, z));
    for (const corner of [0, 1, 2, 0, 2, 3]) {
      positions.push(...quad[corner]);
      colors.push(...faceColor, 1);
    }
  }
}

export function wizardSkyEnvironment() {
  const gltf = new GlbBuilder("Fuzzy Wizard overcast mountains 360");
  const radius = 120 * SCENERY_SCALE;
  const horizonMist = [.68, .71, .74], midGrey = [.50, .54, .58], zenithSlate = [.36, .40, .44];
  const sky = paintSky(2048, 1024, dir => {
    const h = clamp01(dir[1]);
    let color = mix(horizonMist, midGrey, smoothstep(0, .35, h));
    color = mix(color, zenithSlate, smoothstep(.35, .95, h));
    if (dir[1] > .02) {
      const u = dir[0] / (dir[1] + .5), v = dir[2] / (dir[1] + .5);
      const cover = noise(u * 1.8, v * 1.8) * .6 + noise(u * 3.6, v * 3.6) * .4;
      color = mix(color, color.map(c => c * .88), smoothstep(.35, .85, cover) * .5);
    }
    return color;
  });
  gltf.node({ name: "Overcast sky", mesh: gltf.mesh({ ...skyDome(radius), material: gltf.material(gltf.texture(sky)) }) });

  const fogColor = hex("#adb4bc");
  // The reference fog (0.020) all but erases the green slopes; 0.012 keeps the snow caps readable.
  const fogDensity = .012;
  const ambient = hex("#b8c0c8").map(c => c * .9), sun = hex("#dce2e8").map(c => c * .35);
  const light = [1, 3, 2].map(v => v / Math.hypot(1, 3, 2));
  const lit = (albedo, normal) => {
    const diffuse = Math.max(0, normal[0] * light[0] + normal[1] * light[1] + normal[2] * light[2]);
    return albedo.map((c, i) => c * (ambient[i] + sun[i] * diffuse));
  };
  const ground = groundDisc(radius, r => fogged(lit(hex("#cfd6dc"), [0, 1, 0]), fogColor, fogDensity, r));
  gltf.node({ name: "Snowy ground", mesh: gltf.mesh({ ...ground, material: gltf.material() }) });

  const random = seeded(36);
  const greens = ["#3d5245", "#465c4e", "#364a3e", "#4d6354"].map(hex), snow = hex("#cfd6dc");
  const positions = [], colors = [];
  const shade = (albedo, normal, distance) => fogged(lit(albedo, normal), fogColor, fogDensity, distance);
  for (let i = 0; i < 36; i++) {
    const angle = i / 36 * Math.PI * 2 + (random() - .5) * .08;
    const distance = 74 + random() * 18, height = 16 + random() * 20, r = 14 + random() * 12;
    const yaw = random() * Math.PI * 2, s = SCENERY_SCALE;
    const x = Math.cos(angle) * distance * s, z = Math.sin(angle) * distance * s;
    cone(positions, colors, { x, z, baseY: -1 * s, height: height * s, bottom: r * s, top: .4 * s, yaw, color: greens[i % 4], shade });
    const capHeight = height * .48;
    cone(positions, colors, {
      x, z, baseY: (height - capHeight - .9) * s, height: capHeight * s, bottom: r * .48 * s, top: .42 * s, yaw, color: snow, shade,
    });
  }
  gltf.node({ name: "Mountain ring", mesh: gltf.mesh({ positions, colors, material: gltf.material() }) });
  const snowLayers = addSnow(gltf, { color: hex("#e8edf2"), seed: 320 });
  return {
    glb: gltf.build(),
    motion: { dome: { node: "Overcast sky", spinSeconds: 900 }, snow: snowLayers, shootingStars: [] },
  };
}

export function northPoleSkyEnvironment() {
  const gltf = new GlbBuilder("Fuzzy North Pole night aurora 360");
  const radius = 110 * SCENERY_SCALE;
  // A thin rosy dawn glow along the horizon (roughly the lowest 15% of the sky) rising through
  // blue and deep navy to near-black overhead. The texture is sRGB, so these are plain sRGB
  // values rather than going through hex().
  const srgb = value => [1, 3, 5].map(i => parseInt(value.slice(i, i + 2), 16) / 255);
  const pinkGlow = srgb("#e299c3"), mauve = srgb("#8e74b8"), blue = srgb("#34479c"), deepBlue = srgb("#141d52"), night = srgb("#04060e");
  const gradient = h => {
    let color = mix(pinkGlow, mauve, smoothstep(0, .1, h));
    color = mix(color, blue, smoothstep(.07, .22, h));
    color = mix(color, deepBlue, smoothstep(.2, .5, h));
    return mix(color, night, smoothstep(.45, .95, h));
  };
  const sky = paintSky(2048, 1024, dir => gradient(dir[1]));
  const dome = gltf.node({ name: "Aurora sky", mesh: gltf.mesh({ ...skyDome(radius, 64, 128), material: gltf.material(gltf.texture(sky)) }) });
  addStars(gltf, dome, radius, { count: 900, seed: 911, minY: .5 });

  // The aurora lives on its own band just inside the dome, painted over the very same gradient
  // and fading out before either edge, so the band itself is invisible. The app turns the band
  // slowly and sways it, which makes the curtains drift against the stars.
  const bandRadius = radius * .96, bandTop = .52, bandBottom = -.04;
  const green = srgb("#36f08c"), teal = srgb("#3fd0c0"), violet = srgb("#a06af0");
  const band = paintSky(4096, 1024, dir => {
    const h = dir[1];
    const color = gradient(h);
    const u = dir[0] / (h + .4), v = dir[2] / (h + .4);
    const n1 = noise(u * 1.5, v * 1.5), n2 = noise(u * 3.2 + 7, v * 3.2);
    const wave = Math.sin(u * 2.2 + v * .9 + n1 * 4.2);
    const curtain = smoothstep(.45, .97, Math.abs(wave)) * (.5 + .5 * n2);
    const angle = Math.atan2(dir[2], dir[0]) + Math.PI;
    const rays = .82 + .18 * noise(angle * 38, h * 3 + n1);
    const vertical = smoothstep(.07, .2, h) * smoothstep(.48, .28, h);
    let aurora = mix(green, teal, smoothstep(.2, .3, h + wave * .05) * .5);
    aurora = mix(aurora, violet, smoothstep(.26, .44, h + wave * .06));
    // Blend towards the aurora rather than adding it: added green over blue turns cyan.
    return mix(color, aurora, curtain * rays * vertical * .62);
  }, Math.acos(bandTop), Math.acos(bandBottom));
  const bandNode = gltf.node({
    name: "Aurora band",
    mesh: gltf.mesh({ ...skyDome(bandRadius, 24, 128, Math.acos(bandTop), Math.acos(bandBottom)), material: gltf.material(gltf.texture(band)) }),
  });
  // Lower stars sit on the band (it hides the dome there) and drift with it.
  addStars(gltf, bandNode, bandRadius, { count: 380, seed: 917, minY: .2 });

  const fogColor = hex("#c48abb"), albedo = hex("#eef0fb");
  const ambient = hex("#5d6bb2"), sun = hex("#ffc4df").map(c => c * .3);
  const light = [-1, 2, 2].map(v => v / 3);
  const lit = (color, normal) => {
    const diffuse = Math.max(0, normal[0] * light[0] + normal[1] * light[1] + normal[2] * light[2]);
    return color.map((c, i) => c * (ambient[i] + sun[i] * diffuse));
  };
  const ground = groundDisc(radius, r => fogged(lit(albedo, [0, 1, 0]), fogColor, .012, r));
  gltf.node({ name: "Snowy ground", mesh: gltf.mesh({ ...ground, material: gltf.material() }) });

  // Distant snowy peaks in night blue, fading into the rosy horizon haze.
  const peaks = seeded(57), rock = hex("#2e3a78"), snowCap = hex("#d6dcf6");
  const positions = [], colors = [];
  const shade = (color, normal, distance) => fogged(lit(color, normal), fogColor, .011, distance);
  for (let i = 0; i < 28; i++) {
    const angle = i / 28 * Math.PI * 2 + (peaks() - .5) * .12;
    const distance = 80 + peaks() * 14, height = 10 + peaks() * 16, r = 12 + peaks() * 10;
    const yaw = peaks() * Math.PI * 2, s = SCENERY_SCALE;
    const x = Math.cos(angle) * distance * s, z = Math.sin(angle) * distance * s;
    cone(positions, colors, { x, z, baseY: -1 * s, height: height * s, bottom: r * s, top: .3 * s, yaw, color: rock, shade });
    const capHeight = height * .55;
    cone(positions, colors, { x, z, baseY: (height - capHeight - .9) * s, height: capHeight * s, bottom: r * .55 * s, top: .32 * s, yaw, color: snowCap, shade });
  }
  gltf.node({ name: "Mountain ring", mesh: gltf.mesh({ positions, colors, material: gltf.material() }) });

  // Shooting stars: a crossed pair of thin quads, already aligned with its direction of travel,
  // centred on its node. The app moves each one from start to end, then hides it for the rest of
  // its loop. Different loop lengths keep the four from syncing up.
  const random = seeded(4);
  const streakMaterial = gltf.material();
  const streakColor = hex("#e6f4ff");
  const shootingStars = [7.5, 9.5, 11.5, 13.5].map((period, index) => {
    const angle = random() * Math.PI * 2, distance = (55 + random() * 20) * SCENERY_SCALE;
    const start = [Math.cos(angle) * distance, (38 + random() * 22) * SCENERY_SCALE, Math.sin(angle) * distance];
    const tangent = [-Math.sin(angle), -.45, Math.cos(angle)];
    const length = Math.hypot(...tangent);
    tangent.forEach((v, i) => { tangent[i] = v / length; });
    const travel = 38 * SCENERY_SCALE;
    const end = start.map((v, i) => v + tangent[i] * travel);
    const half = 2.25 * SCENERY_SCALE, width = .09;
    // Two unit vectors perpendicular to the tangent give the streak its width in both planes.
    const side = [tangent[2], 0, -tangent[0]].map(v => v / Math.hypot(tangent[0], tangent[2]));
    const lift = [
      tangent[1] * side[2] - tangent[2] * side[1],
      tangent[2] * side[0] - tangent[0] * side[2],
      tangent[0] * side[1] - tangent[1] * side[0],
    ];
    const point = (along, across, axis) => tangent.map((t, i) => t * along + axis[i] * across);
    const positions = [
      ...point(-half, -width, side), ...point(-half, width, side), ...point(half, width, side), ...point(half, -width, side),
      ...point(-half, -width, lift), ...point(-half, width, lift), ...point(half, width, lift), ...point(half, -width, lift),
    ];
    const colors = Array.from({ length: 8 }, () => [...streakColor, 1]).flat();
    const indices = [0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7];
    const name = `Shooting star ${index}`;
    gltf.node({ name, mesh: gltf.mesh({ positions, colors, indices, material: streakMaterial }), scale: [0, 0, 0] });
    return { node: name, start, end, delay: 1 + random() * (period - 3), flight: .9, period };
  });
  const snowLayers = addSnow(gltf, { color: hex("#ffffff"), seed: 280 });
  return {
    glb: gltf.build(),
    motion: {
      dome: { node: "Aurora sky", spinSeconds: 600 },
      aurora: { node: "Aurora band", spinSeconds: 1500, swayDegrees: 4, swaySeconds: 38 },
      snow: snowLayers, shootingStars,
    },
  };
}

// Pastel Candy Land dome: pink horizon, rose mid-sky, lavender zenith, cotton-candy cloud puffs
// and a light scatter of stars, all as vertex colours.
function candyDomeGeometry(radius) {
  const positions = [], colors = [], indices = [];
  const scale = radius / 22;
  const pushVertex = (x, y, z, color) => {
    positions.push(x, y, z);
    colors.push(...color);
    return positions.length / 3 - 1;
  };
  const horizon = [1.0, .76, .87, 1], rose = [.96, .56, .78, 1], lavender = [.58, .36, .68, 1];
  const rings = 24, slices = 56;
  for (let ring = 0; ring <= rings; ring++) {
    const phi = ring / rings * Math.PI;
    const y = Math.cos(phi), radial = Math.sin(phi), up = Math.max(0, y);
    const color = up < .35 ? mix(horizon, rose, up / .35) : mix(rose, lavender, (up - .35) / .65);
    for (let slice = 0; slice <= slices; slice++) {
      const theta = slice / slices * Math.PI * 2;
      pushVertex(Math.cos(theta) * radial * radius, y * radius, Math.sin(theta) * radial * radius, color);
    }
  }
  for (let ring = 0; ring < rings; ring++) for (let slice = 0; slice < slices; slice++) {
    const a = ring * (slices + 1) + slice, b = a + slices + 1;
    indices.push(a, b, a + 1, a + 1, b, b + 1);
  }
  const cloudColors = [[1, .84, .92, 1], [1, .90, .96, 1], [.97, .84, 1, 1], [1, .91, .86, 1]];
  for (let cloud = 0; cloud < 18; cloud++) {
    const theta = cloud * 2.3999632297;
    const elevation = .10 + (cloud % 5) * .075;
    const distance = (17.5 + (cloud % 3) * .45) * scale;
    const center = [Math.cos(theta) * distance, (2.0 + elevation * 14) * scale, Math.sin(theta) * distance];
    const right = [-Math.sin(theta), 0, Math.cos(theta)];
    const puffCount = 3 + cloud % 3;
    for (let puff = 0; puff < puffCount; puff++) {
      const offset = (puff - (puffCount - 1) / 2) * .72 * scale;
      const r = (.55 + (puff % 2) * .16) * scale;
      const cx = center[0] + right[0] * offset, cy = center[1] + (puff % 2) * .12 * scale, cz = center[2] + right[2] * offset;
      const base = positions.length / 3;
      const color = cloudColors[(cloud + puff) % cloudColors.length];
      pushVertex(cx, cy, cz, color);
      for (let n = 0; n < 6; n++) {
        const angle = n / 6 * Math.PI * 2;
        pushVertex(cx + right[0] * Math.cos(angle) * r, cy + Math.sin(angle) * r * .62, cz + right[2] * Math.cos(angle) * r, color);
      }
      for (let n = 0; n < 6; n++) indices.push(base, base + 1 + n, base + 1 + ((n + 1) % 6));
    }
  }
  for (let star = 0; star < 76; star++) {
    const theta = star * 2.3999632297, y = (5 + (star % 11) * 1.05) * scale;
    const distance = Math.sqrt(Math.max(20 * scale * scale, radius * radius - y * y)) - .08 * scale;
    const cx = Math.cos(theta) * distance, cz = Math.sin(theta) * distance, right = [-Math.sin(theta), 0, Math.cos(theta)];
    const r = (star % 7 === 0 ? .105 : .052) * scale;
    const base = positions.length / 3;
    const white = [1, .97, .99, .9];
    pushVertex(cx - right[0] * r, y - r, cz - right[2] * r, white);
    pushVertex(cx + right[0] * r, y - r, cz + right[2] * r, white);
    pushVertex(cx + right[0] * r, y + r, cz + right[2] * r, white);
    pushVertex(cx - right[0] * r, y + r, cz - right[2] * r, white);
    indices.push(base, base + 1, base + 2, base, base + 2, base + 3);
  }
  return { positions, colors, indices };
}

// The small dome attached to the island inside the volume (fallback when no Stage is open).
export function candySkyDome() {
  const gltf = new GlbBuilder("Fuzzy Candy Land 360 sky");
  gltf.node({ name: "Candy Land 360 sky", mesh: gltf.mesh({ ...candyDomeGeometry(22), material: gltf.material() }) });
  return gltf.build();
}

export function candyLandSkyEnvironment() {
  const gltf = new GlbBuilder("Fuzzy Candy Land 360");
  const radius = 40;
  gltf.node({ name: "Candy Land sky", mesh: gltf.mesh({ ...candyDomeGeometry(radius), material: gltf.material() }) });
  const ground = groundDisc(radius, r => mix(hex("#fff1f6"), [1.0, .76, .87], smoothstep(4, radius, r)));
  gltf.node({ name: "Sugar snow ground", mesh: gltf.mesh({ ...ground, material: gltf.material() }) });
  const snowLayers = addSnow(gltf, { color: hex("#fffafc"), seed: 77 });
  return {
    glb: gltf.build(),
    motion: { dome: { node: "Candy Land sky", spinSeconds: 900 }, snow: snowLayers, shootingStars: [] },
  };
}
