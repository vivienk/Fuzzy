// The receiver's wrapped present, built as separate parts so the app can unpack it: the bow
// pops off, the lid lifts away, then the four walls fold flat around a warm glow. Units and
// footprint match the original christmas-gift.glb (0.34 m cube, base at y = -0.12).
//
// Each wall hangs from a hinge node on its bottom edge, so the app folds it by rotating that
// node about a single axis. Shading is baked into vertex colours (unlit, like every scene this
// app generates), lit from above and slightly in front.
import { GlbBuilder, hex } from "./sky-environments.mjs";

const HALF = .17, FLOOR = -.12, WALL_HEIGHT = .29, WALL_THICKNESS = .012;
const LID_Y = .185, LID_HALF = .178, LID_HALF_HEIGHT = .035;
const cranberry = hex("#c4405a"), gold = hex("#f2c15a"), cream = hex("#f6e7c8"), glowColor = hex("#fff1c2");

const shadeFor = normal => .62 + .3 * Math.max(0, normal[1]) + .12 * Math.max(0, normal[2]) - .08 * Math.max(0, -normal[1]);

class Geometry {
  positions = []; colors = []; indices = [];
  constructor(transform = v => v) { this.transform = transform; }
  quad(corners, normal, color) {
    const base = this.positions.length / 3;
    const n = this.transform(normal);
    const shade = shadeFor(n);
    for (const corner of corners) {
      this.positions.push(...this.transform(corner));
      this.colors.push(...color.map(c => c * shade), 1);
    }
    this.indices.push(base, base + 1, base + 2, base, base + 2, base + 3);
  }
  box([cx, cy, cz], [hx, hy, hz], color) {
    const x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
    this.quad([[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]], [0, 1, 0], color);
    this.quad([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]], [0, -1, 0], color);
    this.quad([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], [0, 0, 1], color);
    this.quad([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], [0, 0, -1], color);
    this.quad([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]], [1, 0, 0], color);
    this.quad([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]], [-1, 0, 0], color);
  }
  ellipsoid([cx, cy, cz], [rx, ry, rz], color, tilt = 0, rings = 10, slices = 16) {
    const base = this.positions.length / 3;
    const cosT = Math.cos(tilt), sinT = Math.sin(tilt);
    for (let ring = 0; ring <= rings; ring++) {
      const phi = ring / rings * Math.PI;
      for (let slice = 0; slice <= slices; slice++) {
        const theta = slice / slices * Math.PI * 2;
        const unit = [Math.sin(phi) * Math.cos(theta), Math.cos(phi), Math.sin(phi) * Math.sin(theta)];
        // Tilt about z so bow loops lean outward.
        const p = [unit[0] * rx, unit[1] * ry, unit[2] * rz];
        const rotated = [p[0] * cosT - p[1] * sinT, p[0] * sinT + p[1] * cosT, p[2]];
        const normal = [unit[0] * cosT - unit[1] * sinT, unit[0] * sinT + unit[1] * cosT, unit[2]];
        this.positions.push(...this.transform([cx + rotated[0], cy + rotated[1], cz + rotated[2]]));
        this.colors.push(...color.map(c => c * shadeFor(this.transform(normal))), 1);
      }
    }
    for (let ring = 0; ring < rings; ring++) for (let slice = 0; slice < slices; slice++) {
      const a = base + ring * (slices + 1) + slice, b = a + slices + 1;
      this.indices.push(a, b, a + 1, a + 1, b, b + 1);
    }
  }
  mesh(gltf, material) {
    return gltf.mesh({ positions: this.positions, colors: this.colors, indices: this.indices, material });
  }
}

export function unpackingGift() {
  const gltf = new GlbBuilder("Fuzzy unpacking gift");
  const material = gltf.material();
  const root = gltf.node({ name: "Unpacking gift" });

  const base = new Geometry();
  base.box([0, FLOOR + .005, 0], [HALF, .005, HALF], cranberry);
  base.box([0, FLOOR + .0105, 0], [HALF - WALL_THICKNESS, .0005, HALF - WALL_THICKNESS], cream);
  gltf.node({ name: "Gift base", mesh: base.mesh(gltf, material) }, root);

  // Walls are authored as the front wall in hinge-local space (outer face at z = 0, inner face
  // towards -z), then turned to face each side. Each wall carries its own strip of ribbon.
  const sides = {
    front: { hinge: [0, FLOOR, HALF], turn: ([x, y, z]) => [x, y, z] },
    back: { hinge: [0, FLOOR, -HALF], turn: ([x, y, z]) => [-x, y, -z] },
    right: { hinge: [HALF, FLOOR, 0], turn: ([x, y, z]) => [z, y, -x] },
    left: { hinge: [-HALF, FLOOR, 0], turn: ([x, y, z]) => [-z, y, x] },
  };
  for (const [side, { hinge, turn }] of Object.entries(sides)) {
    const wall = new Geometry(turn);
    const width = side === "front" || side === "back" ? HALF : HALF - WALL_THICKNESS;
    wall.box([0, WALL_HEIGHT / 2, -WALL_THICKNESS / 2], [width, WALL_HEIGHT / 2, WALL_THICKNESS / 2], cranberry);
    wall.box([0, WALL_HEIGHT / 2, -WALL_THICKNESS - .0006], [width - .004, WALL_HEIGHT / 2 - .004, .0005], cream);
    wall.box([0, WALL_HEIGHT / 2, .0022], [.022, WALL_HEIGHT / 2, .0022], gold);
    gltf.node({ name: `Gift wall ${side}`, translation: hinge, mesh: wall.mesh(gltf, material) }, root);
  }

  // Warm light waiting inside; the app grows it as the walls fall open. It is one flat colour
  // (no baked shading) so it reads as light rather than as a solid ball.
  const glow = new Geometry();
  glow.ellipsoid([0, 0, 0], [.13, .13, .13], glowColor, 0, 14, 24);
  glow.colors = glow.colors.map((_, i) => i % 4 === 3 ? 1 : glowColor[i % 4]);
  gltf.node({ name: "Gift glow", translation: [0, FLOOR + .1, 0], scale: [0, 0, 0], mesh: glow.mesh(gltf, material) }, root);

  const lid = new Geometry();
  lid.box([0, 0, 0], [LID_HALF, LID_HALF_HEIGHT, LID_HALF], cranberry);
  lid.box([0, 0, 0], [.023, LID_HALF_HEIGHT + .0025, LID_HALF + .0025], gold);
  lid.box([0, 0, 0], [LID_HALF + .0025, LID_HALF_HEIGHT + .0025, .023], gold);
  const lidNode = gltf.node({ name: "Gift lid", translation: [0, LID_Y, 0], mesh: lid.mesh(gltf, material) }, root);

  const bow = new Geometry();
  bow.ellipsoid([-.058, .032, 0], [.062, .034, .038], gold, -.42);
  bow.ellipsoid([.058, .032, 0], [.062, .034, .038], gold, .42);
  bow.ellipsoid([0, .018, 0], [.03, .024, .03], gold.map(c => c * .9));
  bow.box([-.05, .004, .05], [.012, .003, .05], gold);
  bow.box([.05, .004, -.05], [.012, .003, .05], gold);
  gltf.node({ name: "Gift bow", translation: [0, LID_HALF_HEIGHT, 0], mesh: bow.mesh(gltf, material) }, lidNode);

  return gltf.build();
}
