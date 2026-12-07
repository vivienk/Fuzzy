// Export the same decorated islands used by the editor as offline PICO assets.
import { copyFile, mkdir, readFile, writeFile } from "node:fs/promises";
import { resolve, join } from "node:path";
import { fileURLToPath } from "node:url";
import { stationWorld } from "../prototype/web/assets/world-gift-stations.mjs";
import { villageGeometry } from "../prototype/web/assets/gingerbread-village.mjs";
import { animateVillage } from "../prototype/web/assets/santa-flight.mjs";
import { recordPlayerGeometry } from "./record-player.mjs";

// The browser scene generator uses DOM geometry helpers while extracting a few reusable props.
// Keep the native build dependency-free by providing the small subset needed by that generator.
if (!globalThis.DOMPoint) {
  globalThis.DOMPoint = class DOMPoint {
    constructor(x = 0, y = 0, z = 0, w = 1) {
      Object.assign(this, { x, y, z, w });
    }
  };
}
if (!globalThis.DOMMatrix) {
  globalThis.DOMMatrix = class DOMMatrix {
    constructor(values) {
      this.values = values ? Array.from(values) : [
        1, 0, 0, 0,
        0, 1, 0, 0,
        0, 0, 1, 0,
        0, 0, 0, 1,
      ];
    }
    multiply(other) {
      const a = this.values, b = other.values, out = Array(16).fill(0);
      for (let column = 0; column < 4; column++) {
        for (let row = 0; row < 4; row++) {
          for (let k = 0; k < 4; k++) out[column * 4 + row] += a[k * 4 + row] * b[column * 4 + k];
        }
      }
      return new DOMMatrix(out);
    }
    apply(values) {
      this.values = this.multiply(new DOMMatrix(values)).values;
      return this;
    }
    translateSelf(x = 0, y = 0, z = 0) {
      return this.apply([1,0,0,0, 0,1,0,0, 0,0,1,0, x,y,z,1]);
    }
    scaleSelf(x = 1, y = x, z = x) {
      return this.apply([x,0,0,0, 0,y,0,0, 0,0,z,0, 0,0,0,1]);
    }
    rotateAxisAngleSelf(x, y, z, degrees) {
      const length = Math.hypot(x, y, z) || 1;
      x /= length; y /= length; z /= length;
      const radians = degrees * Math.PI / 180, c = Math.cos(radians), s = Math.sin(radians), t = 1 - c;
      return this.apply([
        t*x*x+c, t*x*y+s*z, t*x*z-s*y, 0,
        t*x*y-s*z, t*y*y+c, t*y*z+s*x, 0,
        t*x*z+s*y, t*y*z-s*x, t*z*z+c, 0,
        0, 0, 0, 1,
      ]);
    }
    transformPoint(point) {
      const m = this.values, { x, y, z, w = 1 } = point;
      return new DOMPoint(
        m[0]*x + m[4]*y + m[8]*z + m[12]*w,
        m[1]*x + m[5]*y + m[9]*z + m[13]*w,
        m[2]*x + m[6]*y + m[10]*z + m[14]*w,
        m[3]*x + m[7]*y + m[11]*z + m[15]*w,
      );
    }
  };
}

const output = resolve(process.argv[2]);
await mkdir(output, { recursive: true });
const originalFetch = globalThis.fetch;
globalThis.fetch = async (input, options) => {
  if (input instanceof URL && input.protocol === "file:") {
    return new Response(await readFile(fileURLToPath(input)));
  }
  return originalFetch(input, options);
};

function nodeMatrix(node) {
  if (node.matrix) return new DOMMatrix(node.matrix);
  const matrix = new DOMMatrix().translateSelf(...(node.translation || [0, 0, 0]));
  const [x, y, z, w] = node.rotation || [0, 0, 0, 1];
  if (Math.hypot(x, y, z) > 1e-8) {
    matrix.rotateAxisAngleSelf(x, y, z, 2 * Math.acos(Math.max(-1, Math.min(1, w))) * 180 / Math.PI);
  }
  return matrix.scaleSelf(...(node.scale || [1, 1, 1]));
}

function sceneBounds(model) {
  const low = [Infinity, Infinity, Infinity], high = [-Infinity, -Infinity, -Infinity];
  function visit(index, parent) {
    const node = model.nodes[index];
    const matrix = parent.multiply(nodeMatrix(node));
    for (const primitive of model.meshes?.[node.mesh]?.primitives || []) {
      const accessor = model.accessors[primitive.attributes.POSITION];
      if (!accessor?.min || !accessor?.max) continue;
      for (let corner = 0; corner < 8; corner++) {
        const source = accessor.min.map((value, axis) => corner & (1 << axis) ? accessor.max[axis] : value);
        const point = matrix.transformPoint(new DOMPoint(...source));
        [point.x, point.y, point.z].forEach((value, axis) => {
          low[axis] = Math.min(low[axis], value);
          high[axis] = Math.max(high[axis], value);
        });
      }
    }
    for (const child of node.children || []) visit(child, matrix);
  }
  const scene = model.scenes[model.scene ?? 0];
  scene.nodes.forEach(index => visit(index, new DOMMatrix()));
  return { low, high, size: high.map((value, axis) => value - low[axis]) };
}

const presentation = {
  village: { orbit: 18, fieldOfView: 30 },
  academy: { orbit: 30, fieldOfView: 25.17 },
  candy: { orbit: 30, fieldOfView: 25.17 },
};

function normalizedScene(data, kind) {
  const end = 20 + data.readUInt32LE(12);
  const model = JSON.parse(data.toString("utf8", 20, end));
  const scene = model.scenes[model.scene ?? 0];
  const bounds = sceneBounds(model);
  const radians = presentation[kind].orbit * Math.PI / 180;
  const projectedWidth = Math.abs(bounds.size[0] * Math.cos(radians)) + Math.abs(bounds.size[2] * Math.sin(radians));
  // The Vercel model-viewer fills a 2.76:1 scene at 30°/25.17° FOV. Fit every
  // native island into the same 1.28 m × .62 m frame instead of guessing a
  // second scale per world after export.
  const scale = Math.min(1.28 / projectedWidth, .62 / bounds.size[1]);
  return {
    // PICO OS 6 ignores TRS on a synthetic top-level glTF wrapper. Keep the exact
    // authored graph and apply this measured presentation scale to the native root.
    data,
    metadata: {
      kind,
      ...presentation[kind],
      rawBounds: bounds,
      projectedWidth,
      scale,
      outputSize: bounds.size.map(value => value * scale),
    },
  };
}

// Keep the letter owl's flight lane clear of the broom rider. This modifies only the
// owl translation keys, so its authored body and matching left/right wing animation
// remain intact.
function offsetAnimationTranslation(data, nodeIndex, offset) {
  const jsonLength = data.readUInt32LE(12);
  const model = JSON.parse(data.toString("utf8", 20, 20 + jsonLength));
  const binStart = 20 + jsonLength + 8;
  for (const animation of model.animations || []) {
    for (const channel of animation.channels || []) {
      if (channel.target?.node !== nodeIndex || channel.target?.path !== "translation") continue;
      const accessor = model.accessors[animation.samplers[channel.sampler].output];
      if (accessor.componentType !== 5126 || accessor.type !== "VEC3") continue;
      const view = model.bufferViews[accessor.bufferView];
      const start = binStart + (view.byteOffset || 0) + (accessor.byteOffset || 0);
      for (let index = 0; index < accessor.count; index++) {
        for (let axis = 0; axis < 3; axis++) {
          const byte = start + (index * 3 + axis) * 4;
          data.writeFloatLE(data.readFloatLE(byte) + offset[axis], byte);
        }
      }
    }
  }
  return data;
}

// The source animation puts Santa's sleigh through the same volume as the present stations on
// some playback frames. Keep the flight, but give it a dedicated sky lane above the island.
function liftNamedAnimatedNode(data, name, height) {
  const jsonLength = data.readUInt32LE(12);
  const model = JSON.parse(data.toString("utf8", 20, 20 + jsonLength));
  const nodeIndex = model.nodes.findIndex(node => node.name === name);
  if (nodeIndex < 0) return data;
  const node = model.nodes[nodeIndex];
  node.translation = [...(node.translation || [0, 0, 0])];
  node.translation[1] += height;
  const json = Buffer.from(JSON.stringify(model));
  // The JSON chunk length is fixed for this generated scene; only a same-or-shorter rewrite is
  // safe here. Animation keyframes still receive the lift below in all cases.
  if (json.length <= jsonLength) {
    json.copy(data, 20);
    data.fill(0x20, 20 + json.length, 20 + jsonLength);
  }
  return offsetAnimationTranslation(data, nodeIndex, [0, height, 0]);
}

// Candy Land needs an actual environment, not the former flat background card.  This creates
// an inward-facing, vertex-coloured dome with a pastel pink horizon, rose mid-sky, lavender
// zenith, cotton-candy cloud clusters, and a light scatter of stars.  It stays dependency-free
// so the Android bake remains repeatable offline.
function candySkyDome() {
  const positions = [], colors = [], indices = [];
  const pushVertex = (x, y, z, color) => {
    positions.push(x, y, z);
    colors.push(...color);
    return positions.length / 3 - 1;
  };
  const mix = (a, b, t) => a.map((value, index) => value + (b[index] - value) * t);
  const horizon = [1.0, .76, .87, 1];
  const rose = [.96, .56, .78, 1];
  const lavender = [.58, .36, .68, 1];
  const radius = 22, rings = 24, slices = 56;
  for (let ring = 0; ring <= rings; ring++) {
    const phi = ring / rings * Math.PI;
    const y = Math.cos(phi), radial = Math.sin(phi);
    const up = Math.max(0, y);
    const color = up < .35 ? mix(horizon, rose, up / .35) : mix(rose, lavender, (up - .35) / .65);
    for (let slice = 0; slice <= slices; slice++) {
      const theta = slice / slices * Math.PI * 2;
      pushVertex(Math.cos(theta) * radial * radius, y * radius, Math.sin(theta) * radial * radius, color);
    }
  }
  for (let ring = 0; ring < rings; ring++) for (let slice = 0; slice < slices; slice++) {
    const a = ring * (slices + 1) + slice, b = a + slices + 1;
    // Reverse winding: this is viewed from within the dome.
    indices.push(a, b, a + 1, a + 1, b, b + 1);
  }
  // Low-poly cloud puffs sit just inside the dome at different bearings. They make the sky
  // feel spatial without relying on fragile transparent materials on PICO OS 6.
  const cloudColors = [[1, .84, .92, 1], [1, .90, .96, 1], [.97, .84, 1, 1], [1, .91, .86, 1]];
  for (let cloud = 0; cloud < 18; cloud++) {
    const theta = cloud * 2.3999632297;
    const elevation = .10 + (cloud % 5) * .075;
    const distance = 17.5 + (cloud % 3) * .45;
    const center = [Math.cos(theta) * distance, 2.0 + elevation * 14, Math.sin(theta) * distance];
    const right = [-Math.sin(theta), 0, Math.cos(theta)], up = [0, 1, 0];
    const puffCount = 3 + cloud % 3;
    for (let puff = 0; puff < puffCount; puff++) {
      const offset = (puff - (puffCount - 1) / 2) * .72;
      const r = .55 + (puff % 2) * .16;
      const cx = center[0] + right[0] * offset, cy = center[1] + (puff % 2) * .12, cz = center[2] + right[2] * offset;
      const base = positions.length / 3;
      const color = cloudColors[(cloud + puff) % cloudColors.length];
      // A six-sided disc faces the centre of the card.
      pushVertex(cx, cy, cz, color);
      for (let n = 0; n < 6; n++) {
        const angle = n / 6 * Math.PI * 2;
        pushVertex(cx + right[0] * Math.cos(angle) * r, cy + Math.sin(angle) * r * .62, cz + right[2] * Math.cos(angle) * r, color);
      }
      for (let n = 0; n < 6; n++) indices.push(base, base + 1 + n, base + 1 + ((n + 1) % 6));
    }
  }
  // Small upper-sky stars are part of the dome, so they remain visible whichever way the user looks.
  for (let star = 0; star < 76; star++) {
    const theta = star * 2.3999632297, y = 5 + (star % 11) * 1.05, distance = Math.sqrt(Math.max(20, radius * radius - y * y)) - .08;
    const cx = Math.cos(theta) * distance, cz = Math.sin(theta) * distance, right = [-Math.sin(theta), 0, Math.cos(theta)];
    const r = star % 7 === 0 ? .105 : .052;
    const base = positions.length / 3;
    const white = [1, .97, .99, .9];
    pushVertex(cx - right[0] * r, y - r, cz - right[2] * r, white);
    pushVertex(cx + right[0] * r, y - r, cz + right[2] * r, white);
    pushVertex(cx + right[0] * r, y + r, cz + right[2] * r, white);
    pushVertex(cx - right[0] * r, y + r, cz - right[2] * r, white);
    indices.push(base, base + 1, base + 2, base, base + 2, base + 3);
  }
  const positionBytes = Buffer.from(new Float32Array(positions).buffer);
  const colorBytes = Buffer.from(new Float32Array(colors).buffer);
  const indexBytes = Buffer.from(new Uint32Array(indices).buffer);
  const align = value => (value + 3) & ~3;
  const positionOffset = 0, colorOffset = align(positionBytes.length), indexOffset = align(colorOffset + colorBytes.length);
  const binary = Buffer.alloc(align(indexOffset + indexBytes.length));
  positionBytes.copy(binary, positionOffset); colorBytes.copy(binary, colorOffset); indexBytes.copy(binary, indexOffset);
  const json = Buffer.from(JSON.stringify({
    asset: { version: "2.0", generator: "Fuzzy Candy Land 360 sky" },
    extensionsUsed: ["KHR_materials_unlit"],
    scenes: [{ nodes: [0] }], scene: 0,
    nodes: [{ name: "Candy Land 360 sky", mesh: 0 }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0, COLOR_0: 1 }, indices: 2, material: 0 }] }],
    materials: [{ pbrMetallicRoughness: { baseColorFactor: [1, 1, 1, 1], metallicFactor: 0, roughnessFactor: 1 }, doubleSided: true, extensions: { KHR_materials_unlit: {} } }],
    buffers: [{ byteLength: binary.length }],
    bufferViews: [
      { buffer: 0, byteOffset: positionOffset, byteLength: positionBytes.length, target: 34962 },
      { buffer: 0, byteOffset: colorOffset, byteLength: colorBytes.length, target: 34962 },
      { buffer: 0, byteOffset: indexOffset, byteLength: indexBytes.length, target: 34963 },
    ],
    accessors: [
      { bufferView: 0, componentType: 5126, count: positions.length / 3, type: "VEC3" },
      { bufferView: 1, componentType: 5126, count: colors.length / 4, type: "VEC4" },
      { bufferView: 2, componentType: 5125, count: indices.length, type: "SCALAR" },
    ],
  }));
  const jsonChunk = Buffer.concat([json, Buffer.alloc(align(json.length) - json.length, 0x20)]);
  const binChunk = Buffer.concat([binary, Buffer.alloc(align(binary.length) - binary.length)]);
  const glb = Buffer.alloc(12 + 8 + jsonChunk.length + 8 + binChunk.length);
  glb.writeUInt32LE(0x46546c67, 0); glb.writeUInt32LE(2, 4); glb.writeUInt32LE(glb.length, 8);
  glb.writeUInt32LE(jsonChunk.length, 12); glb.writeUInt32LE(0x4e4f534a, 16); jsonChunk.copy(glb, 20);
  const binHeader = 20 + jsonChunk.length; glb.writeUInt32LE(binChunk.length, binHeader); glb.writeUInt32LE(0x004e4942, binHeader + 4); binChunk.copy(glb, binHeader + 8);
  return glb;
}

const metadata = [];
const villageSource = URL.createObjectURL(new Blob([await villageGeometry(true)], { type: "model/gltf-binary" }));
let animatedVillage;
try {
  const animatedUrl = await animateVillage(villageSource);
  try { animatedVillage = Buffer.from(await (await fetch(animatedUrl)).arrayBuffer()); }
  finally { URL.revokeObjectURL(animatedUrl); }
} finally {
  URL.revokeObjectURL(villageSource);
}
const village = normalizedScene(liftNamedAnimatedNode(animatedVillage, "Santa and reindeer flight", 3.4), "village");
metadata.push(village.metadata);
await writeFile(join(output, "north-pole.glb"), village.data);

for (const kind of ["academy", "candy"]) {
  const url = await stationWorld(kind);
  let data = Buffer.from(await (await fetch(url)).arrayBuffer());
  URL.revokeObjectURL(url);
  if (kind === "academy") data = offsetAnimationTranslation(data, 141, [0, .72, 0]);
  const normalized = normalizedScene(data, kind);
  metadata.push(normalized.metadata);
  await writeFile(join(output, kind + ".glb"), normalized.data);
}

await writeFile(join(output, "world-presentation.json"), JSON.stringify(metadata, null, 2));
await writeFile(join(output, "record-player.glb"), recordPlayerGeometry());
await writeFile(join(output, "candy-sky-360.glb"), candySkyDome());
await copyFile(
  fileURLToPath(new URL("../prototype/web/assets/toymakers-workshop.mp3", import.meta.url)),
  join(output, "toymakers-workshop.mp3"),
);
// Keep the original pre-made bicycle gift available offline in the native Creator library.
await copyFile(
  fileURLToPath(new URL("../prototype/web/assets/presets/bicycle.glb", import.meta.url)),
  join(output, "bicycle.glb"),
);
