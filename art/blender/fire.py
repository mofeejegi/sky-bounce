# Things that burn and stream, as short loops: the tails of the meteors and the flame of the Keeper's jet pack.
#   Blender --background --factory-startup --python art/blender/fire.py -- <out folder> <tail_a|tail_b|jet> [samples] [frames, e.g. 0,3]
# Writes fire_<name>_NN.png, 12 of them. They are not pictures to look at: red is HEAT (1 at the white-hot heart, 0 where it is
# cold), green is how much LIGHT reaches the smoke or dust there (sun from the upper right, some sky), blue is nothing, alpha is
# how solid it is. The game gives heat and light their colours.
#   tail_a: the blaze round the black rock. tail_b: the dust and vapour of the stone, rust and ice rocks. Both 192 x 384,
#   streaming up; the middle of the rock is at (0.5, 0.760) of the cell, and the rock is 130 across: the stream meets it in
#   front (below), parts round it and is torn away behind it. 0.36 s for the 12 frames: it goes by at some 800 pixels a second,
#   so what it carries is drawn out into streaks, as the eye would see it.
#   jet: 72 x 224, pointing down; the mouth of the nozzle is at (0.5, 0.0625). 0.4 s for the 12 frames.
#
# How the loop closes without anything coming round twice: the noise is not one pattern that slides by, but several, each
# carried along by the stream while it swells up and dies away again, one after the other. At the end of the loop the first
# is just being born where it was born before. So nothing jumps, and no two lumps in one picture are the same.
import bpy, sys, math, os
from mathutils import Vector
import numpy as np
argv = sys.argv[sys.argv.index('--') + 1:]
out, name = argv[:2]
samples = int(argv[2]) if len(argv) > 2 else 32
FRAMES = 12
todo = [int(i) for i in argv[3].split(',')] if len(argv) > 3 else range(FRAMES)
tail = name.startswith('tail')

# All lengths are in pixels of the finished picture. z runs along the stream, away from where it starts (the middle of the
# rock, or the mouth of the nozzle), x across it, y into the picture.
W, H, FOOT = (192, 384, 92) if tail else (72, 224, 14) # (FOOT: how far the start of the stream is from the edge of the cell)
SX, SY, SZ = (1.25, 2.6, 1.6) if tail else (.75, 1.1, .9)
DEEP = 116 if tail else 52
gx = (np.arange(int(W / SX)) + .5) * SX - W / 2; gy = (np.arange(int(DEEP / SY)) + .5) * SY - DEEP / 2; gz = (np.arange(int(H / SZ)) + .5) * SZ - FOOT
X = gx[:, None, None].astype(np.float32); Y = gy[None, :, None].astype(np.float32)

def smooth(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
def along(*points): return np.interp(gz, *zip(*points)).astype(np.float32)[None, None, :] # a value that changes down the stream

def spline(u):
    """How much each point of a coarse row of numbers counts at the places [u] along it (a cubic B-spline: no corners)."""
    u = u - u.min() + 1.001; i = u.astype(int); f = u - i; m = np.zeros((len(u), i.max() + 3), np.float32); r = np.arange(len(u))
    for k, w in enumerate(((1 - f) ** 3 / 6, (3 * f ** 3 - 6 * f ** 2 + 4) / 6, (-3 * f ** 3 + 3 * f ** 2 + 3 * f + 1) / 6, f ** 3 / 6)): m[r, i - 1 + k] = w
    return m

LONG = 1.9 if tail else 1.4 # (a curl is this much longer than wide here: a tail is pressed together again when the rock is slow)
STRETCH = 420. if tail else 190. # the stream gets faster as it goes, and draws out what it carries
def carried(z): return STRETCH * np.log1p(np.maximum(z, -.5 * STRETCH) / STRETCH)

class Noise:
    """Lumps about [cell] = (across, deep, along) big, of the usual size 1 up and down, that go [pace] down the stream in one loop."""
    def __init__(self, seed, cell, pace, layers=2):
        self.cell, self.pace, self.layers = cell, pace, layers
        rng = np.random.default_rng(seed)
        self.bx = spline(gx / cell[0]); self.by = spline(gy / cell[1])
        far = carried(gz[-1]) - carried(gz[0]) + 2 * pace
        self.g = [rng.standard_normal((self.bx.shape[1], self.by.shape[1], int(far / cell[2]) + 8)).astype(np.float32) for _ in range(layers)]
    def __call__(self, t):
        total = 0; size = 0
        for l, g in enumerate(self.g):
            dt = (t - l / self.layers + .5) % 1 - .5; w = math.cos(min(1, abs(dt) * self.layers) * math.pi / 2) ** 2
            if w < 1e-4: continue
            u = (carried(gz) - carried(gz[0]) + self.pace * (.5 - dt)) / self.cell[2] + 1.001
            i = u.astype(int); f = u - i; bz = np.zeros((len(u), g.shape[2]), np.float32); r = np.arange(len(u))
            for k, q in enumerate(((1 - f) ** 3 / 6, (3 * f ** 3 - 6 * f ** 2 + 4) / 6, (-3 * f ** 3 + 3 * f ** 2 + 3 * f + 1) / 6, f ** 3 / 6)): bz[r, i - 1 + k] = q
            a = np.tensordot(self.bx, g, (1, 0)); a = np.matmul(self.by, a); total = total + w * np.matmul(a, bz.T); size += w * w
        return total / math.sqrt(size) * 2.6 # (the spline evens the numbers out: this brings them back to about 1)

def turned(fields, sway, curls):
    """The fields as they are once the stream has swayed by [sway](z) and been rolled up by the [curls] = (x, z, size, turn)."""
    px = np.repeat(gx[:, None], len(gz), 1).astype(np.float32) - sway; pz = np.repeat(gz[None, :], len(gx), 0).astype(np.float32)
    for cx, cz, r, turn in curls:
        dx, dz = px - cx, (pz - cz) / LONG; a = turn * np.exp(-(dx * dx + dz * dz) / (r * r)); c, s = np.cos(a), np.sin(a)
        px, pz = cx + dx * c - dz * s, cz + (dx * s + dz * c) * LONG
    u = np.clip((px - gx[0]) / SX, 0, len(gx) - 1.001); v = np.clip((pz - gz[0]) / SZ, 0, len(gz) - 1.001)
    i, j = u.astype(int), v.astype(int); f, h = (u - i)[:, :, None], (v - j)[:, :, None]
    done = []
    for q in fields:
        q = q.transpose(0, 2, 1)
        done.append(((q[i, j] * (1 - f) + q[i + 1, j] * f) * (1 - h) + (q[i, j + 1] * (1 - f) + q[i + 1, j + 1] * f) * h).transpose(0, 2, 1))
    return done

def curls_at(t, born, pace, radius):
    """Curls that peel off one side, then the other, and ride up the stream until it is gone: (side, birth, size, strength)."""
    now = []
    for side, birth, size, strength in born:
        for age in ((t - birth) % 1, (t - birth) % 1 + 1):
            z = 18 + pace * age * (1 + .25 * age); q = size * (.75 + .5 * age)
            now.append((side * (np.interp(z, gz, radius) + q * .15), z, q, side * strength * smooth(.0, .8, age)))
    return now

ROCK = 65. # (half as wide as the rock)
def round_the_rock(t, thicker, ragged):
    """How much of the stream is at each place: a thin skin pressed on the front of the rock, which parts round it and closes behind it."""
    big, mid, fine = N[0](t), N[1](t), N[2](t)
    R = along((-92, 0), (0, ROCK + 3), (24, ROCK + 1), (60, 55), (110, 40), (170, 26), (240, 15), (292, 9))
    R = R * (1 + ragged * (big * .6 + mid * .4) * along((-92, 0), (0, .15), (60, .7), (150, 1.2), (292, 1.6))) # (tongues that stand out from it)
    wide = along((-92, 5), (0, 9), (40, 13), (110, 16), (200, 15), (292, 11)) * thicker
    rho = np.sqrt(X * X + (Y * 1.6) ** 2)
    behind = np.exp(-((rho - R) / wide) ** 2)
    Z = gz[None, None, :].astype(np.float32); far = np.sqrt(rho * rho + Z * Z) - ROCK - 4
    front = np.exp(-(far / (6.5 * thicker + 3 * smooth(-80, 0, Z))) ** 2) # (the skin in front, a little thicker towards the sides)
    body = np.where(Z < 0, front, behind)
    inside = smooth(6, -10, rho - R) * along((-92, 0), (40, 0), (90, .45), (160, .9), (292, 1))
    return np.maximum(body, inside), big, mid, fine

def hot_tail(t):
    """The air itself burning: white in front of the rock, torn off its shoulders in long straight streaks."""
    body, big, mid, fine = round_the_rock(t, 1., .2)
    torn = big * .42 + mid * .4 + fine * .24
    d = body * along((-92, 1.3), (0, 1.3), (110, 1.2), (292, 1)) + torn * along((-92, .12), (-30, .22), (20, .5), (80, .8), (292, 1.05)) - along((-92, .3), (0, .36), (50, .52), (130, .78), (210, 1.0), (260, 1.35), (288, 2.3))
    dens = smooth(0, .62, d) * smooth(.02, .2, body) * along((-92, 1.5), (0, 1.5), (60, 1.4), (150, 1.0), (292, .5))
    heat = np.clip(along((-92, 1.1), (0, 1.12), (70, 1.05), (140, .84), (210, .58), (292, .3)) * (.3 + .85 * smooth(.0, .95, d)) + .1 * mid + .07 * fine, 0, 1)
    return dens, heat, N[3](t)[len(gx) // 2, len(gy) // 2] * along((-92, 0), (40, 0), (150, 3), (292, 8))[0, 0], curls_at(t, CURLS, 300, R0)

def dust_tail(t):
    """Dust and vapour stripped off the rock just as hard, with a warm skin in front and hardly any fire behind."""
    body, big, mid, fine = round_the_rock(t, 1.15, .22)
    torn = big * .46 + mid * .4 + fine * .2
    d = body * along((-92, 1.2), (0, 1.25), (120, 1.1), (292, .9)) + torn * along((-92, .15), (-30, .25), (20, .5), (80, .82), (292, 1.05)) - along((-92, .4), (0, .38), (50, .5), (130, .78), (210, 1.05), (260, 1.4), (288, 2.3))
    dens = smooth(0, .72, d) * smooth(.02, .2, body) * along((-92, .7), (0, 1.05), (60, 1.05), (150, .75), (292, .32))
    heat = np.clip(along((-92, 1.0), (-40, .85), (10, .5), (60, .24), (130, .08), (200, 0)) * (.5 + .7 * smooth(.1, 1.1, d)) + along((-92, .1), (60, .05), (140, 0)) * mid, 0, 1)
    return dens, heat, N[3](t)[len(gx) // 2, len(gy) // 2] * along((-92, 0), (40, 0), (150, 3), (292, 7))[0, 0], curls_at(t, CURLS, 290, R0)
R0 = np.interp(gz, (-92, 0, 24, 60, 110, 170, 240, 292), (0, 68, 66, 55, 40, 26, 15, 9))

def jet(t):
    """A tight white heart with the beads of a jet in it, in a soft golden sheath that ends in torn licks."""
    R = along((-14, 14), (0, 16), (26, 23), (60, 23.5), (110, 19), (160, 15), (210, 12))
    rho = np.sqrt(X * X + (Y * 1.1) ** 2)
    big, mid, fine = N[0](t), N[1](t), N[2](t)
    torn = big * .52 + mid * .34 + fine * .16
    r2 = (rho / R) ** 2
    d = 1.2 - r2 * 1.1 + torn * along((-14, .02), (0, .06), (50, .24), (95, .6), (150, 1.0), (210, 1.2)) - along((-14, 0), (50, .05), (100, .32), (150, .8), (185, 1.25), (208, 2.6))
    bead = np.cos((gz - 8) / 23 * 2 * math.pi)[None, None, :] * along((-14, 0), (0, .9), (55, .8), (100, 0)) # (where the jet draws in and swells again)
    core = smooth(1.3, 0, rho / (along((-14, 10), (0, 10.5), (30, 9.5), (80, 6.5), (140, 3)) * (1 - .13 * bead + .06 * mid))) * along((-14, 1), (60, 1), (140, 0))
    begin = along((-14, 0), (-9, 0), (-1, 1), (210, 1))
    flame = smooth(0, 1.15, d) * along((-14, 1.1), (70, 1.1), (130, .9), (210, .5)) * begin; core = core * begin
    dens = flame + core * (1.6 + .4 * bead)
    warm = along((-14, .72), (20, .70), (80, .60), (130, .46), (175, .32), (210, .2)) * (1.12 - .62 * np.minimum(r2, 1.4)) + .07 * mid * along((-14, .2), (60, 1), (210, 1))
    heat = np.clip((flame * warm + core * 2.2 * (.88 + .17 * bead)) / np.maximum(flame + core * 2.2, 1e-4), 0, 1)
    return dens, heat, N[3](t)[len(gx) // 2, len(gy) // 2] * along((-14, 0), (30, .3), (120, 3), (210, 8))[0, 0], curls_at(t, CURLS, 110, R[0, 0])

# the noise of each thing (big, middling and fine lumps, and the sway), its curls, how thick it is, and how much thicker for the light
make, thick, deep, N, CURLS = {
    'tail_a': (hot_tail, .03, 2.4, [Noise(11, (11, 30, 150), 300), Noise(12, (5.5, 18, 84), 310), Noise(13, (3, 12, 46), 320), Noise(14, (400, 400, 70), 260)],
               [(-1, .05, 9, 1.5), (1, .30, 8, 1.4), (-1, .55, 7, 1.3), (1, .80, 10, 1.6)]),
    'tail_b': (dust_tail, .026, 2.8, [Noise(21, (12, 30, 140), 290), Noise(22, (6, 18, 76), 300), Noise(23, (3.4, 12, 40), 310), Noise(24, (400, 400, 80), 250)],
               [(1, .10, 10, 1.5), (-1, .36, 8, 1.4), (1, .62, 8, 1.3), (-1, .85, 11, 1.6)]),
    'jet': (jet, .055, 1.6, [Noise(31, (8, 14, 34), 110), Noise(32, (4.4, 9, 20), 125), Noise(33, (2.6, 6, 11), 135), Noise(34, (400, 400, 44), 90)],
            [(-1, .1, 6, 1.3), (1, .55, 6.5, 1.3)]),
}[name]

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
UNIT = .01 # (one pixel in Blender's metres)
m = bpy.data.materials.new('vapour'); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear()
o = nt.nodes.new('ShaderNodeOutputMaterial'); p = nt.nodes.new('ShaderNodeVolumePrincipled'); nt.links.new(p.outputs[0], o.inputs['Volume'])
p.inputs['Color'].default_value = (.97, .97, .97, 1); p.inputs['Density'].default_value = thick * deep / UNIT; p.inputs['Anisotropy'].default_value = .1
sun = bpy.data.lights.new('sun', 'SUN'); sun.angle = math.radians(6); sun.energy = 3.4
so = bpy.data.objects.new('sun', sun); scene.collection.objects.link(so)
so.rotation_euler = Vector((-1.0, .55, -.8)).to_track_quat('-Z', 'Y').to_euler() # from the upper right, a little in front
w = bpy.data.worlds.new('w'); scene.world = w; w.use_nodes = True; nt = w.node_tree; bg = nt.nodes['Background']
ramp = nt.nodes.new('ShaderNodeValToRGB'); tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); mp = nt.nodes.new('ShaderNodeMapRange'); mp.inputs['From Min'].default_value = -1
nt.links.new(tex.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], mp.inputs['Value']); nt.links.new(mp.outputs[0], ramp.inputs['Fac']); nt.links.new(ramp.outputs[0], bg.inputs['Color'])
ramp.color_ramp.elements[0].position = .35; ramp.color_ramp.elements[1].position = .8; ramp.color_ramp.elements[0].color = (.12, .12, .12, 1); ramp.color_ramp.elements[1].color = (.75, .75, .75, 1); bg.inputs['Strength'].default_value = .42
cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.sensor_fit = 'HORIZONTAL'; cam.ortho_scale = W * UNIT
co = bpy.data.objects.new('cam', cam); scene.collection.objects.link(co); scene.camera = co
co.location = (0, -12, (H / 2 - FOOT) * UNIT * (1 if tail else -1)); co.rotation_euler = (math.radians(90), 0, 0)
scene.render.resolution_x = W * 2; scene.render.resolution_y = H * 2
scene.render.engine = 'CYCLES'; c = scene.cycles; c.samples = samples; c.use_denoising = True; c.volume_bounces = 6; c.max_bounces = 8; c.seed = 5
c.device = 'CPU' # (the pictures are so small that the graphics card has nothing to win, and it is often busy)
scene.render.film_transparent = True; scene.render.image_settings.file_format = 'OPEN_EXR'; scene.render.image_settings.color_mode = 'RGBA'; scene.render.image_settings.color_depth = '32'
scene.view_settings.view_transform = 'Standard'
import openvdb as vdb
GLARE = 1.5 if tail else 4 # (how far the hottest of what is one behind the other outshines the rest)

at_x = (np.arange(W) + .5) / SX - .5; at_z = (np.arange(H) + .5) / SZ - .5
def pick(g):
    """A grid (across, along) at the pixels of the picture."""
    u = np.clip(at_x, 0, g.shape[0] - 1.001); v = np.clip(at_z, 0, g.shape[1] - 1.001); i = u.astype(int); j = v.astype(int); f = (u - i)[:, None]; h = (v - j)[None, :]
    return (g[i][:, j] * (1 - f) + g[i + 1][:, j] * f) * (1 - h) + (g[i][:, j + 1] * (1 - f) + g[i + 1][:, j + 1] * f) * h

for k in todo:
    dens, heat, sway, curls = make(k / FRAMES)
    dens, hot = turned([dens, dens * heat ** GLARE], sway, curls)
    edge = (smooth(-W / 2 + 1, -W / 2 + 7, gx) * smooth(W / 2 - 1, W / 2 - 7, gx))[:, None, None] * smooth(H - FOOT - 2, H - FOOT - 26, gz)[None, None, :]; dens *= edge; hot *= edge # (nothing is cut off at the edge of the cell)
    dens[dens < .004] = 0
    # how solid it is, and how hot, seen from in front
    front = np.exp(-(np.cumsum(dens, axis=1) - dens / 2) * SY * thick); alpha = pick(1 - np.exp(-dens.sum(axis=1) * SY * thick))
    seen = pick((front * dens).sum(axis=1)); red = (pick((front * hot).sum(axis=1)) / np.maximum(seen, 1e-4)) ** (1 / GLARE) * (1 if tail else 1.22)
    if not tail: dens = dens[:, :, ::-1] # (the jet points down)
    foot = -FOOT * UNIT if tail else (FOOT - H) * UNIT
    grid = vdb.FloatGrid(); grid.copyFromArray(np.ascontiguousarray(dens, np.float32)); grid.name = 'density'
    grid.transform = vdb.createLinearTransform([[SX * UNIT, 0, 0, 0], [0, SY * UNIT, 0, 0], [0, 0, SZ * UNIT, 0], [(gx[0]) * UNIT, gy[0] * UNIT, foot + SZ / 2 * UNIT, 1]])
    path = f'{out}/fire_{name}_{k:02d}.vdb'; vdb.write(path, grids=[grid])
    vol = bpy.data.volumes.new('v'); vol.filepath = path; vol.materials.append(m); ob = bpy.data.objects.new('v', vol); scene.collection.objects.link(ob)
    scene.render.filepath = f'{out}/fire_{name}_{k:02d}.exr'
    bpy.ops.render.render(write_still=True)
    im = bpy.data.images.load(scene.render.filepath); q = np.empty(W * H * 16, np.float32); im.pixels.foreach_get(q); q = q.reshape(H, 2, W, 2, 4).mean((1, 3)) # (rows from the bottom up)
    bpy.data.images.remove(im); bpy.data.objects.remove(ob); bpy.data.volumes.remove(vol); os.remove(path); os.remove(scene.render.filepath)
    alpha, red = alpha.T, red.T # from the start of the stream on
    if not tail: alpha, red = alpha[::-1], red[::-1]
    # the light, without how solid it is; where there is next to nothing it takes the light of what is beside it, so that no edge is odd
    lit = q[..., 0]; there = q[..., 3]
    def blur(a, r):
        for axis in (0, 1):
            z = np.pad(a, [(r + 1, r) if i == axis else (0, 0) for i in (0, 1)], mode='edge').cumsum(axis=axis); n = a.shape[axis]
            a = (np.take(z, range(2 * r + 1, 2 * r + 1 + n), axis) - np.take(z, range(0, n), axis)) / (2 * r + 1)
        return a
    def filled(v, a): # [v] already times [a]
        total = v.astype(np.float64); share = a.astype(np.float64)
        for r, much in ((1, .05), (3, .01), (8, .001), (20, .0001)): total = total + blur(v.astype(np.float64), r) * much; share = share + blur(a.astype(np.float64), r) * much
        return total / np.maximum(share, 1e-9)
    green = filled(blur(lit.astype(np.float64), 1), blur(there.astype(np.float64), 1)); red = filled(red * alpha, alpha) # (the light is smooth in smoke: what is not is only the grain of the render)
    if k == todo[0]: print('light', [round(float(np.percentile(green[alpha > .1], x)), 2) for x in (2, 25, 50, 75, 98)], 'heat', [round(float(np.percentile(red[alpha > .1], x)), 2) for x in (2, 50, 98)], 'alpha', [round(float(np.percentile(alpha[alpha > .02], x)), 2) for x in (50, 90, 99, 100)])
    LOW, HIGH = (.2, .6)
    green = np.clip((green - LOW) / (HIGH - LOW), 0, 1)
    done = np.dstack([np.clip(red, 0, 1), green, np.zeros_like(red), alpha]).astype(np.float32); done[alpha < 1 / 400] = 0
    im = bpy.data.images.new('o', W, H, alpha=True); im.colorspace_settings.name = 'Non-Color'; im.alpha_mode = 'STRAIGHT'
    im.pixels.foreach_set(done.ravel()); im.filepath_raw = f'{out}/fire_{name}_{k:02d}.png'; im.file_format = 'PNG'; im.save(); bpy.data.images.remove(im)
