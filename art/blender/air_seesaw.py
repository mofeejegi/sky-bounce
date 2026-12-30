# The seesaw: a driftwood board bound with gold, a cushion of cloud tied to each end of it, and a boulder of cloud-stone.
#   Blender --background --factory-startup --python art/blender/air_seesaw.py -- <out folder> [samples] [board] [rock]
# air_seesaw_wood.png (1000x124): the board and its three bands, in colour. air_seesaw_cushions.png (1000x124): a LIGHT picture,
# as cloud.py's, of the cloud in front of the board and beside it, to be drawn over the wood. air_seesaw_rock.png (380x316): LIGHT.
# The places were read off the older paintings (seesaw_*.webp), whose outlines these keep.
import sys, os; sys.dont_write_bytecode = True; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from air_vapour import *
from mathutils.bvhtree import BVHTree
args = sys.argv[sys.argv.index('--') + 1:]; out = args[0]; samples = int(args[1]) if len(args) > 1 else 96; want = args[2:] or ['board', 'rock']
TWICE = 2

def noise2(u, v, seed):
    """Smooth lumps, one to a unit, 0 to 1, over any two arrays."""
    g = np.random.default_rng(seed).random((257, 257)).astype(np.float32); g[256] = g[0]; g[:, 256] = g[:, 0]; i = np.floor(u).astype(int); j = np.floor(v).astype(int); f = u - i; e = v - j; f = f * f * (3 - 2 * f); e = e * e * (3 - 2 * e); i %= 256; j %= 256
    return (g[i, j] * (1 - f) + g[i + 1, j] * f) * (1 - e) + (g[i, j + 1] * (1 - f) + g[i + 1, j + 1] * f) * e
def noise3(p, seed):
    g = np.random.default_rng(seed).random((65, 65, 65)).astype(np.float32); g[64] = g[0]; g[:, 64] = g[:, 0]; g[:, :, 64] = g[:, :, 0]; i = np.floor(p).astype(int); f = p - i; f = f * f * (3 - 2 * f); i %= 64; total = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1): total = total + g[i[:, 0] + dx, i[:, 1] + dy, i[:, 2] + dz] * (f[:, 0] if dx else 1 - f[:, 0]) * (f[:, 1] if dy else 1 - f[:, 1]) * (f[:, 2] if dz else 1 - f[:, 2])
    return total
def curve(points, n, closed=True):
    """A smooth line through these points, cut into [n] equal steps."""
    p = np.array(points, float); m = len(p); fine = []
    for i in range(m if closed else m - 1):
        a, b, c, d = (p[(i + o) % m] if closed else p[min(m - 1, max(0, i + o))] for o in (-1, 0, 1, 2)); t = np.linspace(0, 1, 40, endpoint=False)[:, None]
        fine.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3))
    fine = np.vstack(fine + [p[:1] if closed else p[-1:]]); far = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(fine, axis=0), axis=1))]); at = np.linspace(0, far[-1], n, endpoint=not closed)
    return np.column_stack([np.interp(at, far, fine[:, i]) for i in range(p.shape[1])])
def sheet(stage, name, grid, mat, shut=(False, False), colour=None):
    """A surface through a grid of points, [shut] on itself either way."""
    a, b = grid.shape[:2]; idx = np.arange(a * b).reshape(a, b); i = np.arange(a if shut[0] else a - 1); j = np.arange(b if shut[1] else b - 1); I, J = np.meshgrid(i, j, indexing='ij'); I2 = (I + 1) % a; J2 = (J + 1) % b
    quads = np.stack([idx[I, J], idx[I2, J], idx[I2, J2], idx[I, J2]], -1).reshape(-1, 4); me = bpy.data.meshes.new(name)
    me.vertices.add(a * b); me.vertices.foreach_set('co', grid.reshape(-1).astype(np.float32)); me.loops.add(quads.size); me.loops.foreach_set('vertex_index', quads.reshape(-1).astype(np.int32))
    me.polygons.add(len(quads)); me.polygons.foreach_set('loop_start', np.arange(0, quads.size, 4, dtype=np.int32)); me.polygons.foreach_set('use_smooth', np.ones(len(quads), bool)); me.update(calc_edges=True); me.validate()
    if colour is not None: c = me.color_attributes.new('paint', 'FLOAT_COLOR', 'POINT'); c.data.foreach_set('color', np.concatenate([colour.reshape(-1, 3), np.ones((a * b, 1))], 1).astype(np.float32).ravel())
    ob = bpy.data.objects.new(name, me); stage.scene.collection.objects.link(ob); me.materials.append(mat); return ob
def surface(name, colour, metallic, rough, coat=0.0, glow=None):
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; b = nt.nodes['Principled BSDF']; b.inputs['Metallic'].default_value = metallic; b.inputs['Roughness'].default_value = rough; b.inputs['Coat Weight'].default_value = coat; b.inputs['Coat Roughness'].default_value = .12
    if colour == 'paint': n = nt.nodes.new('ShaderNodeVertexColor'); n.layer_name = 'paint'; nt.links.new(n.outputs[0], b.inputs['Base Color'])
    else: b.inputs['Base Color'].default_value = srgb(colour)
    if glow: b.inputs['Emission Color'].default_value = srgb(glow[0]); b.inputs['Emission Strength'].default_value = glow[1]
    return m
def depths(stage, obs, where=None):
    """How far off the nearest of these things is at each point of the picture; a long way, where there is nothing."""
    x0, z1, wide, w, h = stage.view; k = wide / w; dg = bpy.context.evaluated_depsgraph_get(); trees = [BVHTree.FromObject(o, dg) for o in obs]; y = np.full((h, w), 99, np.float32); ahead = Vector((0, 1, 0))
    for i in (range(w) if where is None else np.nonzero(where)[0]):
        for j in range(h):
            for t in trees:
                hit = t.ray_cast(Vector((x0 + (i + .5) * k, -10, z1 - (j + .5) * k)), ahead)[0]
                if hit is not None and hit.y < y[j, i]: y[j, i] = hit.y
    return y
def wider(a, n, pick=np.minimum):
    for _ in range(n): q = np.pad(a, 1, mode='edge'); a = pick(pick(pick(pick(q[1:-1, 1:-1], q[1:-1, :-2]), q[1:-1, 2:]), q[:-2, 1:-1]), q[2:, 1:-1])
    return a

if 'board' in want:
    W, H = 2034, 252; WIDE = 25.0; k = WIDE / W; G = WIDE / 17.9 # (the wood is worked out in a smaller measure, and made larger by this)
    X0 = lambda x: (x - W / 2) * k / G; X = lambda x: (x - W / 2) * k; Z = lambda y: (H / 2 - y) * k
    stage = Stage(out); stage.frame(-WIDE / 2, WIDE * 124 / 1000 / 2, WIDE, 1000 * TWICE, 124 * TWICE)
    top, foot = Z(105), Z(245); mid_z = (top + foot) / 2 / G; hh = (top - foot) / 2 / G
    # the board: a flat-topped log, its grain cut in it and painted on it
    cut = curve([(.36, .616), (.0, .616), (-.24, .575), (-.50, .42), (-.64, .16), (-.66, -.14), (-.55, -.42), (-.30, -.575), (.0, -.616), (.36, -.57), (.6, -.3), (.64, .1), (.55, .48)], 360) * (hh / .616)
    end = .60; half = X0(2023); t = np.linspace(0, math.pi / 2, 40); xs = np.concatenate([-(half - end) - end * np.sin(t[::-1]), np.linspace(-(half - end), half - end, 1700)[1:-1], half - end + end * np.sin(t)])
    pinch = np.sqrt(np.clip(1 - (np.maximum(np.abs(xs) - (half - end), 0) / end) ** 2, 0, 1)); pinch = np.maximum(pinch, .02)
    s = xs[:, None] * np.ones(len(cut)); girth = np.linalg.norm(np.diff(cut, axis=0, append=cut[:1]), axis=1).sum(); u = np.arange(len(cut)) / len(cut) * girth; u = np.ones(len(xs))[:, None] * u
    warp = .62 * noise2(s * .55 + 40, u * .8 + 7, 1) + .26 * noise2(s * 1.3 + 9, u * 1.7 + 3, 2) + .07 * noise2(s * 4, u * 4, 3)
    line = u * 3.4 + 2.6 * warp
    for (kx, ku, size, deep) in ((X0(610), 1.75, .34, 1.5), (X0(1330), 1.45, .26, 1.3), (X0(1510), 2.2, .30, -1.1), (X0(820), 2.35, .22, 1.0)): line = line + deep * np.exp(-(((s - kx) / 2.1) ** 2 + (u - ku) ** 2) / (2 * size * size)) # (knots, with the grain running round them)
    near = np.abs(line - np.round(line)) * 2; strength = np.clip(noise2(s * .5 + 3, np.round(line) * 7.3, 4) * 1.5 - .25, 0, 1); groove = np.exp(-(near / .22) ** 2) * strength
    fine = np.abs((line * 4.3 + noise2(s * .8, u * 3, 5)) % 1 - .5) * 2; band = noise2(np.floor(line + .5) * 5.7 + 1, s * .16 + 2, 6); band = .75 * band + .25 * noise2(s * .5, line * 1.0, 7)
    calm = 1 - .75 * ease(.45, .60, np.abs(cut[:, 1])) # (its outline stays straight: this is the line she lands on)
    out_by = (-.040 * groove + .026 * (band - .5) + .010 * (fine - .5)) * calm
    ny = np.roll(cut[:, 1], -1) - np.roll(cut[:, 1], 1); nz = -(np.roll(cut[:, 0], -1) - np.roll(cut[:, 0], 1)); q = np.hypot(ny, nz); ny, nz = -ny / q, -nz / q
    if (ny * cut[:, 0] + nz * cut[:, 1]).mean() < 0: ny, nz = -ny, -nz
    grid = np.stack([s, (cut[:, 0] + ny * out_by) * pinch[:, None], mid_z + (cut[:, 1] + nz * out_by) * pinch[:, None]], -1) * G
    tone = lambda h: np.array(srgb(h)[:3]); a = ease(.18, .62, band)[..., None]; b = ease(.60, .92, band)[..., None]
    paint = tone('D8A988') * (1 - a) + tone('EFD0AC') * a; paint = paint * (1 - b) + tone('FCECCF') * b; paint = paint * (.93 + .10 * fine[..., None]); g = (groove * .70)[..., None]; paint = paint * (1 - g) + tone('9A6A78') * g
    wood = sheet(stage, 'wood', grid, surface('wood', 'paint', 0, .62, .10), (False, True), paint)
    # the bands
    shine = surface('gold', 'F6C25C', .80, .30, .4, ('FFA62A', .16))
    def strap(name, path, wide, thick):
        """A strap laid along a closed line, facing outward. Also gives its middle line, and which way is out and across at each point."""
        p = np.array(path); c = p.mean(0); T = np.roll(p, -1, 0) - np.roll(p, 1, 0); T /= np.linalg.norm(T, axis=1)[:, None]; N = p - c; N[:, 0] = 0; N -= (N * T).sum(1)[:, None] * T; N /= np.linalg.norm(N, axis=1)[:, None]; A = np.cross(T, N)
        shape = [(-1, -.06), (-1, .2 * thick), (-.86, thick * .62), (-.6, thick * .86), (-.3, thick * .97), (0, thick), (.3, thick * .97), (.6, thick * .86), (.86, thick * .62), (1, .2 * thick), (1, -.06)]
        sheet(stage, name, np.stack([p + A * w * wide + N * o for w, o in shape], 1), shine, (True, True)); return p, N, A
    ring = lambda x, extra: np.column_stack([np.full(len(cut), x / G), cut[:, 0] + ny * extra, mid_z + cut[:, 1] + nz * np.where(nz < 0, -.022, extra)])[::2] * G # (sunk a little in the underside, so that the picture's lower edge does not cut the strap)
    strap('middle', ring(X(1017), .015), .145 * G, .055 * G)
    ends = []
    for side, xs_ in ((-1, (212, 208, 206, 209, 220, 240, 260, 269, 262, 240, 215)), (1, (1851, 1855, 1857, 1854, 1843, 1822, 1802, 1793, 1800, 1822, 1848))):
        ys = (242, 226, 190, 150, 114, 80, 60, 55, 82, 140, 226); deep = (0, -.50, -.79, -1.00, -1.04, -.84, -.42, .05, .60, .85, .55)
        ends.append(strap(f'end{side}', curve([(X(x), y * G, Z(z)) for x, y, z in zip(xs_, deep, ys)], 220), .150 * G, .06 * G))
    solids = [o for o in stage.scene.objects if o.type == 'MESH']
    # the cushions
    seen = []; rng = np.random.default_rng(31)
    CUSHIONS = [([(188, 78, 54), (112, 118, 52, -10), (48, 156, 42), (300, 116, 54, -10), (52, 150, 38, -36), (84, 152, 40, -60), (368, 138, 42, -5), (405, 150, 26), (120, 150, 48, -62), (205, 134, 58, -72), (290, 150, 42, -66), (60, 166, 36, -42), (345, 160, 28, -50), (200, 130, 70, 40), (245, 150, 48, -72), (160, 156, 40, -76)], ends[0]),
                ([(1848, 78, 56), (1762, 116, 54, -10), (1990, 152, 38, -38), (1960, 146, 40, -62), (1702, 138, 42, -5), (1664, 150, 25), (1932, 112, 56, -10), (1988, 156, 45), (1862, 138, 58, -72), (1780, 150, 44, -66), (1942, 158, 42, -62), (1724, 158, 30, -50), (1978, 168, 34, -42), (1850, 130, 70, 40), (1826, 154, 42, -74), (1900, 160, 38, -74)], ends[1])]
    for n, (balls, (path, N, A)) in enumerate(CUSHIONS):
        big = [((b[0] - W / 2) * k, (b[3] * k if len(b) > 3 else 0), Z(b[1]), b[2] * k) for b in balls]; x = [b[0] for b in big]
        air = Air((max(-WIDE / 2, min(x) - 95 * k), -165 * k, Z(215)), (min(WIDE / 2, max(x) + 95 * k), 130 * k, Z(0)), .029); px, py, pz = air.points(); f = air.rough(air.balls(air.empty(), billows(rng, big)), 31 + n)
        # drawn in under its band
        best = np.full(f.shape, 9, np.float32); out_ = np.zeros_like(best); across = np.full_like(best, 9)
        for p, o, w in zip(path[::3], N[::3], A[::3]):
            dx, dy, dz = px - p[0], py - p[1], pz - p[2]; d = np.sqrt(dx * dx + dy * dy + dz * dz); m = d < best; best = np.where(m, d, best); out_ = np.where(m, dx * o[0] + dy * o[1] + dz * o[2], out_); across = np.where(m, np.abs(dx * w[0] + dy * w[1] + dz * w[2]), across)
        lap = air.noise(.34, 41 + n)
        f = np.maximum(f, np.where(pz > Z(178), np.minimum(np.minimum(38 * k - across, -out_), 60 * k + out_), -1)) # (cloud right under it)
        f = np.minimum(f, np.where(out_ > -.03, across - 18 * k + 2.2 * np.clip(lap - .75, 0, 1), 9))
        f = np.minimum(f, np.minimum(np.minimum(WIDE / 2 - .03 - np.abs(px), Z(1.5) - pz), 9)); lump = air.noise(.42, 51 + n); base = np.clip((pz - Z(200) - (lump - .5) * .42) / .30, 0, 1)
        d = air.mist(f.astype(np.float32), base.astype(np.float32)); seen.append((air, d)); stage.cloud(f'cushion{n}', air, d).name = f'cushion{n}'
    clouds = [o for o in stage.scene.objects if o.type == 'VOLUME']
    ends_only = np.abs(-WIDE / 2 + (np.arange(1000 * TWICE) + .5) * WIDE / (1000 * TWICE)) > X(1590)
    front = depths(stage, solids, ends_only); all_ = 1 - np.prod([through(a, d, stage.view) for a, d in seen], 0)
    for o in solids: o.visible_camera = False # (their shadows fall on the cloud)
    shots = stage.lights(samples)
    for o in solids: o.visible_camera = True
    proxies = stage.shade_of(clouds)
    for o in clouds: o.hide_render = True
    stage.daylight('9C8AC4', False); shot = stage.shoot(samples)
    # (what is inside a stand-in came out black, though a little of it shows through the thin edge of the cloud: there it is seen without them)
    for o in proxies: o.hide_render = True
    bare = stage.shoot(samples); cover = shot[..., 3].copy(); lost = wider((shot[..., :3].sum(2) < .34 * bare[..., :3].sum(2)).astype(np.float32), 3, np.maximum); lost = np.clip(blur(lost, 1), 0, 1)[..., None]
    # (its colour: what the shade does to the wood just beside it)
    part = shot[..., :3] / np.maximum(bare[..., :3], 1e-3); mean = part.mean(2); shaded = (cover > .9) & (mean > .45) & (mean < .85) & (lost[..., 0] < .01); part = np.median(part[shaded], 0)
    shot[..., :3] = shot[..., :3] * (1 - lost) + bare[..., :3] * part * lost; print('shade', part, shaded.sum())
    near = 1 - np.prod([through(a, d, stage.view, wider(front, 2)) for a, d in seen], 0); al = cover * near + (1 - cover) * all_
    light = [spread(firm(q[..., 0], all_), all_ > .5, *r) for q, r in zip(shots, RANGE)]; save(f'{out}/air_seesaw_cushions.png', smaller(np.dstack(light + [al]), TWICE))
    # where a band's edge lies on cloud the wood's picture goes on a little under the cloud's, so that no sky shows between the two
    paint = shot[..., :3] * cover[..., None]; share = cover.copy(); more = blur(paint, 2) / np.maximum(blur(share, 2), 1e-4)[..., None]; under = wider(cover, 3, np.maximum) * all_
    shot[..., :3] = np.where(cover[..., None] > .98, shot[..., :3], more); shot[..., 3] = np.maximum(cover, under); save(f'{out}/air_seesaw_wood.png', smaller(shot, TWICE)); stage.end(); print('done board')

if 'rock' in want:
    W, H = 625, 520; WIDE = 7.0; G = WIDE / 3.0; k = 3.0 / W; # (the stone is worked out in a smaller measure, and made larger by this)
    X = lambda x: (x - W / 2) * k; Z = lambda y: (H / 2 - y) * k
    stage = Stage(out); stage.frame(-WIDE / 2, WIDE * 316 / 380 / 2, WIDE, 380 * TWICE, 316 * TWICE)
    # the stone: a ball with flat faces cut on it, their edges worn round
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=8, radius=1); rock = bpy.context.object; me = rock.data; n = len(me.vertices); v = np.empty(n * 3, np.float32); me.vertices.foreach_get('co', v); v = v.reshape(-1, 3); d = v / np.linalg.norm(v, axis=1)[:, None]
    mid = np.array([X(306), 0, Z(290)]); outline = [(4, 325), (14, 255), (46, 188), (118, 128), (165, 78), (238, 34), (305, 22), (372, 34), (470, 100), (552, 192), (600, 282), (612, 345), (602, 410), (566, 472), (532, 506), (440, 516), (105, 514), (50, 470), (18, 392)]
    planes = []
    for (x0, y0), (x1, y1) in zip(outline, outline[1:] + outline[:1]):
        a = np.array([X(x0), 0, Z(y0)]) - mid; b = np.array([X(x1), 0, Z(y1)]) - mid; e = b - a; m = np.array([-e[2], 0, e[0]]); m /= np.linalg.norm(m); m = m if m @ a > 0 else -m; planes.append((m, m @ a))
    # the faces toward the eye: which way they look (x, y, z) and how far out they are
    for m, far in [((.56, -.72, .62), 1.02), ((-.46, -.70, .62), 1.00), ((-.80, -.66, -.10), 1.12), ((-.18, -.86, -.46), .98), ((.86, -.62, -.02), 1.14), ((.12, -1, .14), .93), ((.52, -.66, -.58), 1.08), ((.10, -.45, 1.0), 1.22), ((0, 1, 0), .9), ((.9, .8, .5), 1.2), ((-.8, .9, .6), 1.2)]: m = np.array(m, float); planes.append((m / np.linalg.norm(m), far))
    M = np.array([p[0] for p in planes]); D = np.array([p[1] for p in planes]); c = d @ M.T; reach = np.where(c > .02, D / np.maximum(c, .02), 50); sharp = 42.0; r = -np.log(np.exp(-sharp * np.minimum(reach, 6)).sum(1)) / sharp
    p = d * r[:, None]; two = np.sort(reach, 1)[:, :2]; own = np.argmin(reach, 1); edge = np.exp(-(two[:, 1] - two[:, 0]) / .05)
    # worn: chips along it, and layers in the stone
    big = noise3(p * 2.3 + 20, 3) - .5; small = noise3(p * 7 + 30, 4) - .5; fine = noise3(p * 19 + 40, 5) - .5; lie = p[:, 2] * .86 + p[:, 0] * -.42 + .22 * big; layer = noise3(np.column_stack([lie * 9, 0 * lie + 5, 0 * lie + 5]), 6) - .5
    r = r + .040 * big + (.006 + .024 * edge) * small + (.002 + .014 * edge) * fine + .006 * layer; p = d * r[:, None]; low = (H / 2 - 508) * k - (H / 2 - 290) * k; p[:, 2] = np.where(p[:, 2] < low + .06, low + .06 - .06 * (1 - np.exp((p[:, 2] - low - .06) / .06)), p[:, 2])
    me.vertices.foreach_set('co', ((p + mid) * G).astype(np.float32).ravel()); me.polygons.foreach_set('use_smooth', np.ones(len(me.polygons), bool)); me.update()
    shade = np.clip(.62 + .24 * layer + .10 * small + .10 * edge + .30 * (np.random.default_rng(9).random(len(planes))[own] - .5), .2, .95); paint = me.color_attributes.new('paint', 'FLOAT_COLOR', 'POINT'); paint.data.foreach_set('color', np.column_stack([shade] * 3 + [np.ones(n)]).astype(np.float32).ravel()); me.materials.append(surface('stone', 'paint', 0, .9))
    # the wisp on its shoulder: a small cloud, and a tail the wind draws out of it
    k = WIDE / W; rng = np.random.default_rng(17); at = lambda b: ((b[0] - W / 2) * k, b[3] * k, Z(b[1]), b[2] * k)
    big = [at(b) for b in [(408, 64, 46, -70), (360, 94, 38, -120), (454, 94, 40, -90), (320, 114, 26, -150), (405, 114, 38, -165), (494, 112, 28, -70), (284, 130, 15, -172), (350, 124, 24, -172), (450, 124, 28, -150)]]
    tail = [at(b) for b in [(520, 118, 17, -10), (545, 114, 13, -5), (566, 106, 10, 0), (584, 96, 7.5, 0), (598, 86, 5.5, 0), (608, 78, 4, 0), (500, 130, 14, -90), (535, 130, 8, -50), (560, 124, 5, -20)]]
    air = Air((X(250), -340 * k, Z(175)), (WIDE / 2, 140 * k, Z(0)), .027); px, py, pz = air.points(); f = air.balls(air.empty(), billows(rng, big, 1.1) + curve(tail[:6], 60, False).tolist() + curve(tail[6:], 30, False).tolist())
    f = np.minimum(air.rough(f, 17, .7), np.minimum(WIDE / 2 - .04 - np.abs(px), Z(5) - pz)); streak = air.noise((.70, .24, .14), 19); f = f - ease(X(490), X(580), px) * np.clip(streak - .45, 0, 1) * .24
    lump = air.noise((.6, .5, .3), 23); base = np.clip((pz - Z(146) - (lump - .5) * .55 - .10 * ease(X(480), X(560), px)) / .34, 0, 1) ** 1.3; w = air.mist(f.astype(np.float32), np.maximum(base, ease(X(500), X(540), px))) * (1 - .55 * ease(X(500), X(610), px)); w = w.astype(np.float32); cloud = stage.cloud('wisp', air, w)
    front = depths(stage, [rock]); past = through(air, w, stage.view, wider(front, 2)); alone = 1 - through(air, w, stage.view)
    proxy = stage.shade_of([cloud]); cloud.hide_render = True; stone = stage.lights(samples); cloud.hide_render = False; proxy[0].hide_render = True; rock.visible_camera = False; mist = stage.lights(samples); cover = stone[0][..., 3]
    hide = 1 - past; seen = cover * hide + (1 - cover) * alone; al = 1 - (1 - cover) * (1 - alone); al = np.maximum(al, cover)
    lights = []
    for q, m, r, low in zip(stone, mist, RANGE, ((.0, .98), (.0, .52), (.0, .62))):
        a = spread(firm(q[..., 0], cover, .5, .3), cover > .95, *low); b = spread(firm(m[..., 0], alone), alone > .5, *r); lights.append((b * seen + a * (1 - seen) * cover) / np.maximum(seen + (1 - seen) * cover, 1e-4))
    save(f'{out}/air_seesaw_rock.png', smaller(np.dstack(lights + [al]), TWICE)); stage.end(); print('done rock')
