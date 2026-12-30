# The spring launcher, made of cloud: the mound it stands on, its coil, and the cushion she lands on with its gold.
#   Blender --background --factory-startup --python art/blender/air_launcher.py -- <out folder> [samples] [base] [plate] [spring]
# air_launcher_base.png (300x93), _plate.png (320x128), _spring.png (110x193): LIGHT pictures, as cloud.py's.
# air_launcher_gold.png (320x128): the cushion's band and chevron alone, in colour, to be drawn over the cushion.
# The places of the billows were read off the older paintings (launcher_*.webp), whose outlines these keep.
import sys, os; sys.dont_write_bytecode = True; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from air_vapour import *
import bmesh
from mathutils.bvhtree import BVHTree
args = sys.argv[sys.argv.index('--') + 1:]; out = args[0]; samples = int(args[1]) if len(args) > 1 else 96; want = args[2:] or ['base', 'plate', 'spring']
TWICE = 2

def light_picture(stage, air, dens, name, w, h, wide, keep=None):
    """The vapour seen by each light, and how solid it is, as one picture."""
    stage.frame(-wide / 2, wide * h / w / 2, wide, w * TWICE, h * TWICE); shots = stage.lights(samples)
    al = 1 - through(air, dens, stage.view); lights = [spread(firm(q[..., 0], al), al > .5, *r) for q, r in zip(shots, RANGE)]
    save(f'{out}/{name}.png', smaller(np.dstack(lights + [al]), TWICE)); print(name, 'covers', round(float((al > .5).mean()), 3))

def placed(balls, w, h, wide):
    """Billows given as (x, y from the top, radius[, depth]) on a picture [w] by [h], in world units with its middle at 0."""
    k = wide / w; return [((b[0] - w / 2) * k, (b[3] * k if len(b) > 3 else 0), (h / 2 - b[1]) * k, b[2] * k) for b in balls]

def inside(field, air, w, h, wide, gap):
    """Keeps the vapour off the edges of the picture."""
    X, _, Z = air.points(); tall = wide * h / w; return np.minimum(field, np.minimum(np.minimum(wide / 2 - gap - np.abs(X), tall / 2 - gap - np.abs(Z)), 9))

# ---- the mound ------------------------------------------------------------------------------------------------------
if 'base' in want:
    W, H = 992, 306.7; WIDE = 7.0; k = WIDE / W; rng = np.random.default_rng(5)
    big = placed([(258, 92, 66), (726, 94, 70), (150, 154, 70, 10), (838, 156, 72, 10), (62, 214, 50), (928, 210, 54), (252, 200, 80, -70), (392, 182, 62, 10), (506, 194, 76, -80), (612, 186, 60, 10), (742, 202, 82, -70),
                  (862, 232, 58, -62), (148, 234, 58, -62), (372, 232, 56, -110), (628, 234, 58, -112), (332, 128, 52, 30), (662, 128, 52, 30)], W, H, WIDE)
    air = Air((-WIDE / 2, -1.55, -WIDE * H / W / 2), (WIDE / 2, 1.2, WIDE * H / W / 2), .026); f = air.balls(air.empty(), billows(rng, big)); X, Y, Z = air.points()
    body = 1 - np.sqrt((X / (440 * k)) ** 2 + ((Y + 10 * k) / (118 * k)) ** 2 + ((Z + 66 * k) / (86 * k)) ** 2); f = np.maximum(f, body * 86 * k) # (what fills the gaps between them)
    # the hollow the coil stands in
    far = np.abs((X / WIDE + .5) * W - 495); dip = (H / 2 - 114 + .0052 * np.minimum(far, 150) ** 2 + 6 * np.maximum(far - 118, 0)) * k; f = np.minimum(f, dip - Z)
    f = inside(air.rough(f, 5), air, W, H, WIDE, .03); lump = air.noise(.42, 9)
    base = np.clip((Z + WIDE * H / W / 2 - .02 - (lump - .5) * .34) / .26, 0, 1) ** 1.2
    d = air.mist(f, base); stage = Stage(out); stage.cloud('base', air, d); light_picture(stage, air, d, 'air_launcher_base', 300, 93, WIDE); stage.end()

# ---- the coil -------------------------------------------------------------------------------------------------------
if 'spring' in want:
    WIDE = 5.4; TALL = WIDE * 193 / 110; r = .53; R = WIDE / 2 - r - .10; TURNS = 4.97; rng = np.random.default_rng(8)
    run = TALL - 2 * r - .62; pitch = run / (TURNS - .5); b = pitch * .34 # (seen a little from above, so that most of its far side is hidden behind its near side)
    def at(p): # (along the coil, 0 to 1: it rises to the right in front; its first and last turns lie nearly flat)
        a = p * TURNS * 2 * math.pi + math.pi * .02; lift = p + .022 * math.sin(2 * math.pi * p) * -1
        return Vector((-R * math.cos(a), -R * math.sin(a), -run / 2 + run * lift - b * math.sin(a) - .06 * pitch * math.sin(a) ** 2))
    long = 2 * math.pi * R * TURNS; n = int(long / (r * .42)); core = []; rope = []
    for i in range(n + 1):
        p = i / n; c = at(p); t = (at(min(1, p + .002)) - at(max(0, p - .002))).normalized(); side = t.cross(Vector((0, 0, 1))).normalized(); up = side.cross(t); core.append((*c, r * .78))
        for j in range(3): # three strands wound round each other
            a = p * long / r * .62 + j * 2 * math.pi / 3; q = c + (side * math.cos(a) + up * math.sin(a)) * r * .42; rope.append((*q, r * rng.uniform(.48, .62)))
    puffs = grow(rng, rope, 2, (.50, .76), .74, 1.0); puffs += grow(rng, puffs, 2, (.36, .52), .80, 1.0)
    air = Air((-WIDE / 2, -WIDE / 2, -TALL / 2), (WIDE / 2, WIDE / 2, TALL / 2), .036); f = air.balls(air.empty(), core + rope + puffs); f = inside(air.rough(f, 8, .9), air, 110, 193, WIDE, .02)
    d = air.mist(f, 1); stage = Stage(out); stage.cloud('spring', air, d); light_picture(stage, air, d, 'air_launcher_spring', 110, 193, WIDE); stage.end()

# ---- the cushion and its gold ---------------------------------------------------------------------------------------
def solid(stage, name, verts, faces, mat, bevel):
    me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces); me.validate(); ob = bpy.data.objects.new(name, me); stage.scene.collection.objects.link(ob); me.materials.append(mat)
    bm = bmesh.new(); bm.from_mesh(me); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(me); bm.free()
    m = ob.modifiers.new('round', 'BEVEL'); m.width = bevel; m.segments = 4; m.limit_method = 'ANGLE'; m.angle_limit = math.radians(35)
    for p in me.polygons: p.use_smooth = True
    ob.modifiers.new('n', 'WEIGHTED_NORMAL'); return ob
def gold():
    m = bpy.data.materials.new('gold'); m.use_nodes = True; b = m.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = srgb('F6C25C'); b.inputs['Metallic'].default_value = .92
    b.inputs['Roughness'].default_value = .26; b.inputs['Coat Weight'].default_value = .4; b.inputs['Coat Roughness'].default_value = .12; b.inputs['Emission Color'].default_value = srgb('FFA62A'); b.inputs['Emission Strength'].default_value = .06; return m
def depths(stage, obs):
    """How far off the nearest of these things is at each point of the picture (nothing there: not a number)."""
    x0, z1, wide, w, h = stage.view; k = wide / w; dg = bpy.context.evaluated_depsgraph_get(); trees = [BVHTree.FromObject(o, dg) for o in obs]; back = [o.matrix_world.inverted() for o in obs]; y = np.full((h, w), np.nan, np.float32)
    for j in range(h):
        for i in range(w):
            p = Vector((x0 + (i + .5) * k, -10, z1 - (j + .5) * k))
            for t, m in zip(trees, back):
                hit = t.ray_cast(m @ p, m.to_3x3() @ Vector((0, 1, 0)))[0]
                if hit is not None: v = (m.inverted() @ hit).y; y[j, i] = v if not y[j, i] <= v else y[j, i]
    for _ in range(3): # (a little past its edge, for the points it only half covers)
        q = np.pad(y, 1, constant_values=np.nan); near = np.nanmin(np.stack([q[1:-1, :-2], q[1:-1, 2:], q[:-2, 1:-1], q[2:, 1:-1], np.full_like(y, 99)]), 0); y = np.where(np.isnan(y) & (near < 98), near, y)
    return np.where(np.isnan(y), 99, y)

if 'plate' in want:
    W, H = 948, 379.2; WIDE = 7.2; k = WIDE / W; rng = np.random.default_rng(11)
    a, deep, side, sag, strap = 446 * k, 205 * k, (H / 2 - 272) * k, 58 * k, 11 * k # the band: half its width, half its depth, its height at the sides, how much lower its front is, half its breadth
    big = placed([(392, 88, 64, 10), (518, 82, 66), (640, 124, 62, 0), (766, 166, 58), (872, 220, 52), (204, 168, 60), (290, 150, 58, 10), (72, 226, 50),
                  (452, 166, 84, -52), (330, 208, 70, -92), (602, 204, 78, -88), (742, 226, 58, -84), (206, 230, 58, -76), (118, 250, 42, -34), (842, 250, 46, -44)], W, H, WIDE)
    air = Air((-WIDE / 2, -2.2, -WIDE * H / W / 2), (WIDE / 2, 1.75, WIDE * H / W / 2), .029); X, Y, Z = air.points()
    # over and under the band the cloud bulges out on both sides of it
    ring = []
    for t in np.linspace(0, math.pi, 15) + rng.uniform(-.06, .06, 15):
        x = -math.cos(t); y = -math.sin(t); z = side - sag * math.sin(t); s = .76 + .24 * abs(math.sin(t))
        ring.append((x * (a - 34 * k), y * (deep - 18 * k), z + 42 * k, 50 * k * s * rng.uniform(.8, 1.15)))
    for t in np.linspace(.04, math.pi - .04, 34) + rng.uniform(-.04, .04, 34):
        x = -math.cos(t); y = -math.sin(t); z = side - sag * math.sin(t); ring.append((x * (a - 26 * k), y * (deep - 20 * k), z + rng.uniform(-26, -14) * k, rng.uniform(17, 27) * k))
    f = air.balls(air.empty(), billows(rng, big) + ring + grow(rng, ring, 8, (.36, .60), .76, .7))
    lens = 1 - np.sqrt((X / (a - 8 * k)) ** 2 + (Y / (deep - 8 * k)) ** 2 + ((Z - side) / (100 * k)) ** 2); f = np.maximum(f, lens * 95 * k)
    body = 1 - np.sqrt((X / (405 * k)) ** 2 + (Y / (120 * k)) ** 2 + ((Z + 22 * k) / (118 * k)) ** 2); f = np.maximum(f, body * 110 * k) # (what fills the gaps between them)
    f = air.rough(f, 11)
    # it is drawn in where the band runs, and the band and the chevron have a bed in it; here and there a little vapour laps over them
    lap = air.noise(.34, 21); out_by = np.sqrt((X / a) ** 2 + (Y / deep) ** 2); level = Z - (side + sag * Y / deep)
    groove = np.where(out_by > .965, np.abs(level) - strap - .02 + 2.2 * np.clip(lap - .70, 0, 1), 9); f = np.minimum(f, groove)
    ax, az = (480 - W / 2) * k, (H / 2 - 168) * k; arms = [((397 - W / 2) * k, (H / 2 - 243) * k), ((568 - W / 2) * k, (H / 2 - 243) * k)]; half = 19 * k
    def off(px, pz, x0, z0, x1, z1): dx, dz = x1 - x0, z1 - z0; t = np.clip(((px - x0) * dx + (pz - z0) * dz) / (dx * dx + dz * dz), 0, 1); return np.sqrt((px - x0 - t * dx) ** 2 + (pz - z0 - t * dz) ** 2)
    away = np.minimum(*[off(X, Z, ax, az, x1, z1) for x1, z1 in arms])
    lean = lambda z: -188 * k + (z - (az + arms[0][1]) / 2) * .50 # (how near the eye the chevron's face is: it leans back with the cloud it lies on)
    f = np.maximum(f, np.minimum(np.minimum(half + (26 * (lap - .5) + 4) * k - away, Y - lean(Z) - 20 * k), 110 * k - np.abs(Y - lean(Z)))) # (cloud right behind it)
    bed = np.where(Y < lean(Z) + 18 * k, away - half - .015 + 2.2 * np.clip(lap - .66, 0, 1), 9); f = np.minimum(f, bed)
    f = inside(f, air, W, H, WIDE, .03); lump = air.noise(.42, 13); base = np.clip((Z + WIDE * H / W / 2 - .02 - (lump - .5) * .30) / .24, 0, 1)
    d = air.mist(f.astype(np.float32), base.astype(np.float32))
    stage = Stage(out); cloud = stage.cloud('plate', air, d); shine = gold()
    # the band: a strap, rounded across, all the way round
    v = []; q = []; n = 200; cut = [(o * k, up * strap) for o, up in ((-9, -1), (0, -1), (3.4, -.62), (4.6, 0), (3.4, .62), (0, 1), (-9, 1))]; m = len(cut)
    for i in range(n):
        t = 2 * math.pi * i / n; c, s = math.cos(t), math.sin(t)
        for o, up in cut: v.append(((a + o) * c, (deep + o) * s, side + sag * s + up))
        for j in range(m): q.append((i * m + j, i * m + (j + 1) % m, ((i + 1) % n) * m + (j + 1) % m, ((i + 1) % n) * m + j))
    band = solid(stage, 'band', v, q, shine, 1.2 * k)
    # the chevron: two round-ended arms in one piece
    (lx, lz), (rx, rz) = arms; edge = []
    ul = Vector((ax - lx, az - lz)).normalized(); ur = Vector((rx - ax, rz - az)).normalized(); nl = Vector((-ul.y, ul.x)); nr = Vector((-ur.y, ur.x))
    miter = (nl + nr).normalized(); miter = miter * (half / miter.dot(nl))
    for i in range(13): t = math.pi * i / 12; e = -ul * math.sin(t) * half + nl * (-math.cos(t)) * half; edge.append((lx + e.x, lz + e.y))
    for i in range(-4, 5): e = (nl * (4 - i) + nr * (4 + i)).normalized() * half; edge.append((ax + e.x, az + e.y))
    for i in range(13): t = math.pi * i / 12; e = ur * math.sin(t) * half + nr * math.cos(t) * half; edge.append((rx + e.x, rz + e.y))
    edge.append((ax - miter.x, az - miter.y)); m = len(edge)
    v = [(x, lean(z), z) for x, z in edge] + [(x, lean(z) + 30 * k, z) for x, z in edge]; q = [tuple(range(m)), tuple(range(2 * m - 1, m - 1, -1))] + [(i, m + i, m + (i + 1) % m, (i + 1) % m) for i in range(m)]
    mark = solid(stage, 'mark', v, q, shine, 10 * k)
    for o in (band, mark): o.visible_camera = False # (its shadow falls on the cloud)
    light_picture(stage, air, d, 'air_launcher_plate', 320, 128, WIDE)
    for o in (band, mark): o.visible_camera = True
    cloud.visible_camera = False; stage.daylight(); shot = stage.shoot(samples * 2); front = depths(stage, [band, mark])
    shot[..., 3] *= through(air, d, stage.view, front - .008); save(f'{out}/air_launcher_gold.png', smaller(shot, TWICE)); stage.end()
print('done launcher')
