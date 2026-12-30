# Clouds as real vapour: billows grown on billows, filled with mist, and lit by one light at a time.
#   Blender --background --factory-startup --python art/blender/cloud.py -- <out folder> <name> <width in pixels> [samples]
# Writes one picture, <name>.png, which is not a picture to look at: its red is how much of the SUN reaches each point, its
# green the light of the SKY above, its blue the glow from BELOW. The game gives each light the colour of the hour and
# adds them up (see CloudLight in Renderer.kt), so a cloud's light changes with the sky it is in.
import bpy, sys, math, os
from mathutils import Vector
import numpy as np
out, name, width = sys.argv[sys.argv.index('--') + 1:][:3]
rest = sys.argv[sys.argv.index('--') + 4:]
width = int(width); samples = int(rest[0]) if rest else 64

# seed, big billows as (x, y depth, z height, radius), how ragged the flat base is
CLOUDS = {
    # drifting clouds: two big, three middling, two thin
    'tower': (3, [(-2.5, 0, .20, .34), (-1.9, .1, .36, .50), (-1.45, 0, .75, .56), (-1.25, .1, 1.3, .40), (-.75, .1, .50, .60), (.0, 0, .62, .66), (.55, .1, 1.35, .62), (.95, 0, 2.0, .54), (1.35, 0, 1.55, .52), (1.25, .1, .85, .70), (2.0, 0, .42, .50), (2.6, .1, .24, .36)], .20),
    'broad': (8, [(-2.7, 0, .18, .32), (-2.1, .1, .40, .50), (-1.55, 0, .80, .50), (-.95, .1, .45, .56), (-.25, 0, .55, .62), (.25, .1, 1.15, .60), (.85, 0, .62, .66), (1.6, .1, .55, .56), (2.0, 0, .85, .42), (2.6, .1, .24, .36)], .20),
    'plump': (14, [(-1.1, 0, .28, .42), (-.5, .1, .55, .60), (.15, 0, .95, .62), (.6, .1, .50, .60), (1.2, 0, .26, .40)], .20),
    'low': (21, [(-2.4, 0, .12, .20), (-1.8, 0, .18, .28), (-1.1, .1, .26, .36), (-.35, 0, .34, .44), (.45, .1, .52, .54), (1.05, 0, .36, .46), (1.65, .1, .18, .30)], .18),
    'wave': (27, [(-1.3, 0, .22, .36), (-.75, .1, .42, .50), (-.2, 0, .85, .54), (.3, .1, 1.3, .46), (.75, 0, 1.45, .34), (.45, .1, .5, .56), (1.1, 0, .28, .40)], .20),
    'streak_a': (33, [(-2.5, 0, .06, .10), (-1.9, 0, .10, .15), (-1.2, .1, .13, .20), (-.5, 0, .18, .25), (.2, .1, .20, .28), (.9, 0, .15, .22), (1.6, .1, .10, .16), (2.3, 0, .06, .11)], .10),
    'streak_b': (39, [(-2.4, 0, .07, .13), (-1.7, .1, .13, .21), (-1.0, 0, .17, .24), (-.1, .1, .10, .16), (.7, 0, .09, .14), (1.4, .1, .11, .17), (2.1, 0, .07, .12)], .10),
    # heaps for the floor of cloud at the bottom of the screen and the cushions: full underneath, for they stand side by side
    'heap_a': (45, [(-1.8, .1, .30, .62), (-1.2, 0, .80, .66), (-.5, .1, .50, .76), (.2, 0, .55, .70), (.9, .1, .30, .70), (1.6, 0, .12, .56), (-.9, -.3, .15, .5), (.4, -.35, .10, .55)], 0),
    'heap_b': (51, [(-1.8, .1, .12, .58), (-1.1, 0, .30, .62), (-.35, .1, .62, .70), (.2, 0, .95, .62), (.7, .1, .45, .70), (1.4, 0, .28, .62), (1.95, .1, .10, .50), (-.5, -.35, .10, .55), (.9, -.3, .05, .5)], 0),
    'heap_c': (57, [(-1.8, .1, .25, .58), (-1.25, 0, .72, .62), (-.6, .1, .30, .60), (.1, 0, .15, .52), (.7, .1, .50, .66), (1.25, 0, .85, .60), (1.75, .1, .35, .60), (-.2, -.35, .02, .5), (1.0, -.3, .10, .5)], 0),
    'heap_d': (63, [(-1.9, .1, .05, .50), (-1.3, 0, .20, .55), (-.65, .1, .38, .62), (.05, 0, .55, .68), (.75, .1, .80, .70), (1.35, 0, 1.05, .60), (1.75, .1, .45, .62), (-.9, -.3, .05, .45), (.3, -.35, .15, .55)], 0),
}
seed, big, ragged = CLOUDS[name]
rng = np.random.default_rng(seed)

def grow(parents, count, size, spread, up):
    """Smaller billows sitting on the outside of the bigger ones, more of them on top than underneath."""
    kids = []
    for (x, y, z, r) in parents:
        for _ in range(count):
            d = rng.normal(size=3); d /= np.linalg.norm(d)
            if d[2] < -.25: d[2] = -d[2]
            d[2] = d[2] * up; d[1] -= .15; d /= np.linalg.norm(d)
            q = r * rng.uniform(*size)
            kids.append((x + d[0] * r * spread * long, y + d[1] * r * spread, z + d[2] * r * spread, q))
    return kids
thin = name.startswith('streak'); heap = name.startswith('heap')
long = 3.0 if thin else 1.0 # (billows drawn out sideways, for the thin ones)
# the gaps low down between one big billow and the next are filled, so the underside is one flat floor and not a row of balls
low = sorted(b for b in big if b[2] - b[3] < .12)
big = big + [((a[0] + b[0]) / 2, 0, min(a[2], b[2]) * .75, min(a[3], b[3]) * .92) for a, b in zip(low, low[1:])]
mid = grow(big, 12, (.36, .60), .72, 1.25)
small = grow(mid, 8, (.30, .52), .80, 1.1)
tiny = grow([s for s in small if rng.random() < .5], 4, (.32, .5), .84, 1.0)

STEP = .016; DENSITY = 22
every = big + mid + small + tiny # (only as much air round it as it needs)
wide = np.array([long, 1, 1])
lo = np.array([min(b[i] - b[3] * wide[i] for b in every) - .12 for i in range(3)]); hi = np.array([max(b[i] + b[3] * wide[i] for b in every) + .12 for i in range(3)])
if not heap: lo[2] = -.3
n = np.ceil((hi - lo) / STEP).astype(int)
field = np.full(n, -1.0, np.float32) # how far inside the cloud each point is, in world units
def ball(x, y, z, r):
    c = (np.array([x, y, z]) - lo) / STEP; q = r / STEP + 3
    a = np.maximum(0, np.floor(c - q * wide)).astype(int); b = np.minimum(n, np.ceil(c + q * wide)).astype(int)
    if (b <= a).any(): return
    gx, gy, gz = np.ogrid[a[0]:b[0], a[1]:b[1], a[2]:b[2]]
    d = r - np.sqrt(((gx - c[0]) / long) ** 2 + (gy - c[1]) ** 2 + (gz - c[2]) ** 2, dtype=np.float32) * STEP
    view = field[a[0]:b[0], a[1]:b[1], a[2]:b[2]]; np.maximum(view, d, out=view)
for s in big + mid + small + tiny: ball(*s)

def noise(cell, sd):
    """Smooth lumps of about [cell] world units."""
    g = np.random.default_rng(sd).random(tuple(np.ceil((hi - lo) / cell).astype(int) + 3)).astype(np.float32)
    at = [np.arange(n[i]) * STEP / cell for i in range(3)]; i0 = [a.astype(int) for a in at]; f = [(a - i).astype(np.float32) for a, i in zip(at, i0)]
    f = [t * t * (3 - 2 * t) for t in f]
    x = g[i0[0]] * (1 - f[0])[:, None, None] + g[i0[0] + 1] * f[0][:, None, None]
    y = x[:, i0[1]] * (1 - f[1])[None, :, None] + x[:, i0[1] + 1] * f[1][None, :, None]
    return y[:, :, i0[2]] * (1 - f[2])[None, None, :] + y[:, :, i0[2] + 1] * f[2][None, None, :]
z = lo[2] + np.arange(n[2]) * STEP
lump = noise(.42, seed); fine = noise(.11, seed + 1); finer = noise(.05, seed + 2)
field += (fine - .5) * .055 + (finer - .5) * .03
if thin: field += (noise(.3, seed + 3) - .55) * .16
# a flat, torn underside, or for a heap one that dissolves
base = np.clip((z[None, None, :] + .38) / .7, 0, 1) ** 2 if heap else np.clip((z[None, None, :] - (lump - .5) * ragged * 2.6 - .10) / .30, 0, 1) ** 1.5
soft = .075 # how deep the loose vapour on the outside is
dens = np.clip(field / soft, 0, 1) ** 1.5 * base * (.5 + .5 * np.clip(field / .25, 0, 1))
dens[dens < .01] = 0

import openvdb as vdb
grid = vdb.FloatGrid(); grid.copyFromArray(dens.astype(np.float32)); grid.name = 'density'
grid.transform = vdb.createLinearTransform([[STEP, 0, 0, 0], [0, STEP, 0, 0], [0, 0, STEP, 0], [lo[0], lo[1], lo[2], 1]])
path = f'{out}/{name}.vdb'; vdb.write(path, grids=[grid])

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
vol = bpy.data.volumes.new(name); vol.filepath = path
ob = bpy.data.objects.new(name, vol); scene.collection.objects.link(ob)
m = bpy.data.materials.new('vapour'); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear()
o = nt.nodes.new('ShaderNodeOutputMaterial'); p = nt.nodes.new('ShaderNodeVolumePrincipled'); nt.links.new(p.outputs[0], o.inputs['Volume'])
p.inputs['Color'].default_value = (.985, .985, .985, 1); p.inputs['Density'].default_value = DENSITY; p.inputs['Anisotropy'].default_value = .25
vol.materials.append(m)
sun = bpy.data.lights.new('sun', 'SUN'); sun.angle = math.radians(4); sun.energy = 2.9
so = bpy.data.objects.new('sun', sun); scene.collection.objects.link(so)
so.rotation_euler = Vector((-1.0, .62, -1.0)).to_track_quat('-Z', 'Y').to_euler() # from the upper right, a little in front
w = bpy.data.worlds.new('w'); scene.world = w; w.use_nodes = True; nt = w.node_tree; bg = nt.nodes['Background']
ramp = nt.nodes.new('ShaderNodeValToRGB'); tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); mp = nt.nodes.new('ShaderNodeMapRange'); mp.inputs['From Min'].default_value = -1
nt.links.new(tex.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], mp.inputs['Value']); nt.links.new(mp.outputs[0], ramp.inputs['Fac']); nt.links.new(ramp.outputs[0], bg.inputs['Color'])
ramp.color_ramp.elements[0].position = .40; ramp.color_ramp.elements[1].position = .75

# seen from straight in front, so that how solid each point of the picture is can be added up from the vapour itself
through = np.exp(-dens.sum(axis=1) * STEP * DENSITY)
solid = np.argwhere(through < .97); a = solid.min(0) - 6; b = solid.max(0) + 6
height = int(round(width * (b[1] - a[1]) / (b[0] - a[0])))
cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.sensor_fit = 'HORIZONTAL'; cam.ortho_scale = (b[0] - a[0]) * STEP
co = bpy.data.objects.new('cam', cam); scene.collection.objects.link(co)
co.location = (lo[0] + (a[0] + b[0]) / 2 * STEP, -12, lo[2] + (a[1] + b[1]) / 2 * STEP); co.rotation_euler = (math.radians(90), 0, 0); scene.camera = co
scene.render.resolution_x = width; scene.render.resolution_y = height
scene.render.engine = 'CYCLES'; c = scene.cycles; c.samples = samples; c.use_denoising = True; c.volume_bounces = 14; c.max_bounces = 16
pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
for d in pr.devices: d.use = True
c.device = 'GPU'
scene.render.film_transparent = True; scene.render.image_settings.file_format = 'PNG'; scene.render.image_settings.color_mode = 'RGBA'; scene.render.image_settings.color_depth = '16'
scene.view_settings.view_transform = 'Standard'

px = a[0] + (np.arange(width) + .5) * (b[0] - a[0]) / width; pz = b[1] - (np.arange(height) + .5) * (b[1] - a[1]) / height
def pick(g, u, v):
    u = np.clip(u, 0, g.shape[0] - 1.001); v = np.clip(v, 0, g.shape[1] - 1.001); i = u.astype(int); j = v.astype(int); f = (u - i)[:, None]; h = (v - j)[None, :]
    return (g[i][:, j] * (1 - f) + g[i + 1][:, j] * f) * (1 - h) + (g[i][:, j + 1] * (1 - f) + g[i + 1][:, j + 1] * f) * h
alpha = (1 - pick(through, px, pz)).T

def blur(img, r):
    for axis in (0, 1):
        p = np.pad(img, [(r + 1, r) if i == axis else (0, 0) for i in range(img.ndim)], mode='edge').cumsum(axis=axis)
        img = (np.take(p, range(2 * r + 1, p.shape[axis]), axis) - np.take(p, range(0, p.shape[axis] - 2 * r - 1), axis)) / (2 * r + 1)
    return img
def firm(shade):
    """The loose vapour at the edge is lit from all round, and came out as a pale outline: it takes its shade from the cloud just inside it."""
    weight = alpha ** 6 + 1e-7; total = np.zeros_like(shade); share = np.zeros_like(shade)
    for r, k in ((2, 1), (5, .1), (12, .01), (30, .0001)): total += blur(shade * weight, r) * k; share += blur(weight, r) * k
    t = np.clip((alpha - .75) / .24, 0, 1); t = t * t * (3 - 2 * t)
    return shade * t + total / share * (1 - t)

lights = []
for light in ('sun', 'sky', 'below'):
    so.hide_render = light != 'sun'; bg.inputs['Strength'].default_value = {'sun': 0, 'sky': .85, 'below': .85}[light]
    top = 1 if light == 'sky' else 0; ramp.color_ramp.elements[0].color = (1 - top,) * 3 + (1,); ramp.color_ramp.elements[1].color = (top,) * 3 + (1,)
    scene.render.filepath = f'{out}/{name}_{light}.png'; bpy.ops.render.render(write_still=True)
    im = bpy.data.images.load(scene.render.filepath); im.colorspace_settings.name = 'Non-Color'
    q = np.empty(width * height * 4, np.float32); im.pixels.foreach_get(q); q = q.reshape(height, width, 4)[::-1]
    lights.append(firm(q[..., 0])); os.remove(scene.render.filepath)
def spread(l, low, high): # from the darkest hollow to the brightest crown, so that each light has its whole range to show shape with
    a, b = np.percentile(l[alpha > .5], [2, 99]); return low + np.clip((l - a) / (b - a), 0, 1.15) * (high - low)
lights = [spread(lights[0], .02, .88), spread(lights[1], .30, .88), spread(lights[2], .10, .88)]
done = np.dstack(lights + [alpha]).astype(np.float32)[::-1]
print('brightest', [round(float(np.percentile(l[alpha > .9], 99)), 2) for l in lights], 'usual', [round(float(np.median(l[alpha > .9])), 2) for l in lights])
im = bpy.data.images.new(name, width, height, alpha=True); im.colorspace_settings.name = 'Non-Color'; im.alpha_mode = 'STRAIGHT'
im.pixels.foreach_set(np.clip(done, 0, 1).ravel()); im.filepath_raw = f'{out}/{name}.png'; im.file_format = 'PNG'; im.save(); os.remove(path)
