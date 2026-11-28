// Builds the itch.io cover for the Game Off entry: one tall slice of each world, side by side, so the
// picture itself says "the worlds shift". Usage: node gameoff/cover.mjs  (after ./gradlew :desktopApp:snapshots -Ponly=cover)
// Reads desktopApp/build/snapshots, writes gameoff/cover.png (1260 x 1000, twice the 630 x 500 itch.io shows).
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { readPng, writePng, crop, resize } from '../art/tools/png.mjs';

const ROOT = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const SHOTS = path.join(ROOT, 'desktopApp/build/snapshots');
// [snapshot, left edge of the slice in the snapshot] for Earth, the Moon, Mars, Jupiter and Europa
const WORLDS = (process.argv[2] ? JSON.parse(process.argv[2]) : [
  ['cover_world_0', 195], ['cover_world_1', 195], ['cover_world_2', 195], ['cover_world_3', 195], ['cover_world_4', 195],
]);
const W = 1260, H = 1000, each = W / WORLDS.length;
const out = { width: W, height: H, data: new Uint8Array(W * H * 4) };
WORLDS.forEach(([name, left, top = 150], i) => {
  const shot = readPng(path.join(SHOTS, `${name}.png`));
  // the slice keeps the cover's proportions: as tall as the snapshot allows below the HUD, and as wide as that makes it
  const tall = Math.min(shot.height - top - 140, 1540); // (stopping above the keyboard's markers in the bottom corners)
  const wide = Math.round(tall * each / H);
  const slice = resize(crop(shot, Math.max(0, Math.min(shot.width - wide, left)), top, wide, tall), each, H);
  for (let y = 0; y < H; y++) for (let x = 0; x < each; x++) {
    const o = (y * each + x) * 4, p = (y * W + i * each + x) * 4;
    // a thin pale line between worlds
    const edge = i > 0 && x < 3;
    out.data[p] = edge ? 255 : slice.data[o]; out.data[p + 1] = edge ? 250 : slice.data[o + 1]; out.data[p + 2] = edge ? 235 : slice.data[o + 2]; out.data[p + 3] = 255;
  }
});
writePng(path.join(ROOT, 'gameoff/cover.png'), out);
console.log(`cover.png ${W}x${H} from ${WORLDS.map((w) => w[0]).join(', ')}`);
