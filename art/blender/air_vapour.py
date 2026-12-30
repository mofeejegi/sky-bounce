# What the air_*.py scripts share: vapour as in cloud.py (billows on billows, filled with mist, lit by one light at a time), a
# scene to light it in, and pictures as arrays of numbers. World units here: x to the right, y away from the eye, z up; the
# eye looks straight along y.
import bpy, math, os, time
from mathutils import Vector
import numpy as np
import openvdb as vdb

DENSITY = 22 # (as in cloud.py)

def ease(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

def grow(rng, parents, count, size, spread, up):
    """Smaller billows sitting on the outside of the bigger ones, more of them on top than underneath."""
    kids = []
    for (x, y, z, r) in parents:
        for _ in range(count):
            d = rng.normal(size=3); d /= np.linalg.norm(d)
            if d[2] < -.25: d[2] = -d[2]
            d[2] = d[2] * up; d[1] -= .15; d /= np.linalg.norm(d)
            kids.append((x + d[0] * r * spread, y + d[1] * r * spread, z + d[2] * r * spread, r * rng.uniform(*size)))
    return kids

def billows(rng, big, up=1.25):
    """These big billows with smaller ones on them, and smaller ones on those, as cloud.py heaps them."""
    mid = grow(rng, big, 12, (.36, .60), .74, up); small = grow(rng, mid, 8, (.30, .52), .82, 1.1); tiny = grow(rng, [b for b in small if rng.random() < .5], 4, (.32, .5), .84, 1.0)
    return big + mid + small + tiny

class Air:
    """A box of air from [lo] to [hi], cut into steps of [step]."""
    def __init__(s, lo, hi, step):
        s.lo = np.array(lo, float); s.hi = np.array(hi, float); s.step = step; s.n = np.ceil((s.hi - s.lo) / step).astype(int)
    def empty(s): return np.full(s.n, -1.0, np.float32)
    def axes(s): return np.ogrid[0:s.n[0], 0:s.n[1], 0:s.n[2]]
    def points(s): return [(s.lo[i] + a * s.step).astype(np.float32) for i, a in enumerate(s.axes())]
    def balls(s, field, every):
        """Fills [field] with how far inside the nearest of these balls each point is, in world units."""
        for (x, y, z, r) in every:
            c = (np.array([x, y, z]) - s.lo) / s.step; q = r / s.step + 3
            a = np.maximum(0, np.floor(c - q)).astype(int); b = np.minimum(s.n, np.ceil(c + q)).astype(int)
            if (b <= a).any(): continue
            gx, gy, gz = np.ogrid[a[0]:b[0], a[1]:b[1], a[2]:b[2]]
            d = r - np.sqrt((gx - c[0]) ** 2 + (gy - c[1]) ** 2 + (gz - c[2]) ** 2, dtype=np.float32) * s.step
            view = field[a[0]:b[0], a[1]:b[1], a[2]:b[2]]; np.maximum(view, d, out=view)
        return field
    def noise(s, cell, seed):
        """Smooth lumps of about [cell] world units (or so many along each axis), 0 to 1."""
        cell = np.ones(3) * cell; g = np.random.default_rng(seed).random(tuple(np.ceil((s.hi - s.lo) / cell).astype(int) + 3)).astype(np.float32)
        at = [np.arange(s.n[i]) * s.step / cell[i] for i in range(3)]; i0 = [a.astype(int) for a in at]; f = [(a - i).astype(np.float32) for a, i in zip(at, i0)]
        f = [t * t * (3 - 2 * t) for t in f]
        x = g[i0[0]] * (1 - f[0])[:, None, None] + g[i0[0] + 1] * f[0][:, None, None]
        y = x[:, i0[1]] * (1 - f[1])[None, :, None] + x[:, i0[1] + 1] * f[1][None, :, None]
        return y[:, :, i0[2]] * (1 - f[2])[None, None, :] + y[:, :, i0[2] + 1] * f[2][None, None, :]
    def rough(s, field, seed, much=1.0):
        return field + (s.noise(.11, seed + 1) - .5) * .055 * much + (s.noise(.05, seed + 2) - .5) * .03 * much
    def mist(s, field, base=1.0, soft=.075):
        """How thick the vapour is: loose on the outside, solid inside."""
        d = np.clip(field / soft, 0, 1) ** 1.5 * base * (.5 + .5 * np.clip(field / .25, 0, 1)); d[d < .01] = 0; return d.astype(np.float32)

def sample(grid, u, v, w):
    """[grid] read between its points."""
    out = 0; at = [np.clip(a, 0, k - 1.001) for a, k in zip((u, v, w), grid.shape)]; i = [a.astype(np.int32) for a in at]; f = [(a - b).astype(np.float32) for a, b in zip(at, i)]
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                k = (f[0] if dx else 1 - f[0]) * (f[1] if dy else 1 - f[1]) * (f[2] if dz else 1 - f[2])
                out = out + grid[i[0] + dx, i[1] + dy, i[2] + dz] * k
    return out

# ---- the scene ------------------------------------------------------------------------------------------------------

def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (1.0,)

class Stage:
    def __init__(s, out):
        s.out = out; bpy.ops.wm.read_factory_settings(use_empty=True); s.scene = bpy.context.scene; s.files = []
        m = bpy.data.materials.new('vapour'); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear()
        o = nt.nodes.new('ShaderNodeOutputMaterial'); p = nt.nodes.new('ShaderNodeVolumePrincipled'); nt.links.new(p.outputs[0], o.inputs['Volume'])
        p.inputs['Color'].default_value = (.985, .985, .985, 1); p.inputs['Density'].default_value = DENSITY; p.inputs['Anisotropy'].default_value = .25
        s.vapour = m
        sun = bpy.data.lights.new('sun', 'SUN'); sun.angle = math.radians(4); sun.energy = 2.9
        s.sun = bpy.data.objects.new('sun', sun); s.scene.collection.objects.link(s.sun)
        s.sun.rotation_euler = Vector((-1.0, .62, -1.0)).to_track_quat('-Z', 'Y').to_euler() # from the upper right, a little in front
        w = bpy.data.worlds.new('w'); s.scene.world = w; w.use_nodes = True; nt = w.node_tree; s.bg = nt.nodes['Background']
        s.ramp = nt.nodes.new('ShaderNodeValToRGB'); tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); mp = nt.nodes.new('ShaderNodeMapRange'); mp.inputs['From Min'].default_value = -1
        nt.links.new(tex.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], mp.inputs['Value']); nt.links.new(mp.outputs[0], s.ramp.inputs['Fac']); nt.links.new(s.ramp.outputs[0], s.bg.inputs['Color'])
        cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.sensor_fit = 'HORIZONTAL'; s.cam = bpy.data.objects.new('cam', cam); s.scene.collection.objects.link(s.cam)
        s.cam.rotation_euler = (math.radians(90), 0, 0); s.scene.camera = s.cam
        r = s.scene.render; r.engine = 'CYCLES'; c = s.scene.cycles; c.use_denoising = True; c.volume_bounces = 14; c.max_bounces = 16; c.seed = 1
        c.device = 'CPU'; c.denoising_use_gpu = False # (not the graphics chip: the screen and the browser need its memory)
        r.film_transparent = True; r.image_settings.file_format = 'PNG'; r.image_settings.color_mode = 'RGBA'; r.image_settings.color_depth = '16'
        s.scene.view_settings.view_transform = 'Standard'
    def cloud(s, name, air, dens):
        grid = vdb.FloatGrid(); grid.copyFromArray(np.ascontiguousarray(dens, np.float32)); grid.name = 'density'
        grid.transform = vdb.createLinearTransform([[air.step, 0, 0, 0], [0, air.step, 0, 0], [0, 0, air.step, 0], [*(float(v) for v in air.lo), 1]])
        path = f'{s.out}/_{name}.vdb'; vdb.write(path, grids=[grid]); s.files.append(path)
        vol = bpy.data.volumes.new(name); vol.filepath = path; ob = bpy.data.objects.new(name, vol); s.scene.collection.objects.link(ob); vol.materials.append(s.vapour); return ob
    def shade_of(s, clouds):
        """Solid stand-ins for these clouds, which the eye does not see: they only throw their shade on what is near. (A volume the
        eye does not see throws none inside its own box.)"""
        m = bpy.data.materials.new('stand-in'); m.use_nodes = True; done = []
        for c in clouds:
            me = bpy.data.meshes.new('stand-in'); me.materials.append(m); ob = bpy.data.objects.new('stand-in', me); s.scene.collection.objects.link(ob); k = ob.modifiers.new('from', 'VOLUME_TO_MESH')
            k.object = c; k.grid_name = 'density'; k.threshold = .35; k.resolution_mode = 'GRID'; ob.visible_camera = False; done.append(ob)
        return done
    def frame(s, x0, z1, wide, w, h):
        """The picture's left edge, top edge and width in world units, and its size in pixels."""
        s.view = (x0, z1, wide, w, h); s.cam.data.ortho_scale = wide; s.cam.location = (x0 + wide / 2, -20, z1 - wide * h / w / 2)
        s.scene.render.resolution_x = w; s.scene.render.resolution_y = h
    def shoot(s, samples):
        s.scene.cycles.samples = samples; w, h = s.view[3:]
        s.scene.render.filepath = f'{s.out}/_shot.png'; s.render()
        im = bpy.data.images.load(s.scene.render.filepath); im.colorspace_settings.name = 'Non-Color'
        q = np.empty(w * h * 4, np.float32); im.pixels.foreach_get(q); bpy.data.images.remove(im); os.remove(s.scene.render.filepath); return q.reshape(h, w, 4)[::-1].copy()
    def render(s):
        for go in range(6): # (when others are using the graphics card too it can run out of memory for a moment)
            try: return bpy.ops.render.render(write_still=True)
            except RuntimeError as x:
                if go == 5: raise
                print('again:', str(x)[:90]); time.sleep(8)
    def lights(s, samples):
        """One picture for each light: the sun, the sky above, the glow from below."""
        shots = []
        for light in ('sun', 'sky', 'below'):
            s.sun.hide_render = light != 'sun'; s.bg.inputs['Strength'].default_value = {'sun': 0, 'sky': .85, 'below': .85}[light]
            top = 1 if light == 'sky' else 0; e = s.ramp.color_ramp.elements; e[0].position = .40; e[1].position = .75
            e[0].color = (1 - top,) * 3 + (1,); e[1].color = (top,) * 3 + (1,)
            shots.append(s.shoot(samples))
        return shots
    def daylight(s, ground='8A5A3A', near=True):
        """Ordinary light, for things whose picture is in colour: a white-gold sun, a cool sky, a warm ground (as star.py)."""
        s.sun.hide_render = False; s.sun.data.color = srgb('FFE9C4')[:3]; s.sun.data.energy = 3.4
        s.bg.inputs['Strength'].default_value = .72; e = s.ramp.color_ramp.elements
        e[0].position = 0; e[1].position = 1; e[0].color = srgb(ground); e[1].color = srgb('DDF3EE'); m = e.new(.5); m.color = srgb('F2D9B8')
        def lamp(at, energy, size, colour):
            l = bpy.data.lights.new('lamp', 'AREA'); l.energy = energy; l.size = size; l.color = srgb(colour)[:3]
            o = bpy.data.objects.new('lamp', l); s.scene.collection.objects.link(o); o.location = at; o.rotation_euler = (-o.location).to_track_quat('-Z', 'Y').to_euler(); return o
        if near: s.lamps = [lamp((4.0, -4.6, 4.8), 300, 2.4, 'FFF0D2'), lamp((-5.0, -3.2, -.4), 90, 4.0, 'BFDDF4')]
    def end(s):
        for p in s.files: os.remove(p)

# ---- pictures -------------------------------------------------------------------------------------------------------

def through(air, dens, view, front=None):
    """How much gets through the vapour at each point of the picture (0 to 1): all of it, or only what is nearer than [front] (a depth y for each point)."""
    x0, z1, wide, w, h = view; k = wide / w
    u = (x0 + (np.arange(w) + .5) * k - air.lo[0]) / air.step; v = (z1 - (np.arange(h) + .5) * k - air.lo[2]) / air.step
    if front is None: g = np.concatenate([dens.sum(axis=1, dtype=np.float32)[:, None, :]], 1); d = None
    else: g = np.concatenate([np.zeros((dens.shape[0], 1, dens.shape[2]), np.float32), np.cumsum(dens, axis=1, dtype=np.float32)], 1); d = np.clip((front - air.lo[1]) / air.step, 0, g.shape[1] - 1.001)
    inside = ((u >= 0) & (u <= dens.shape[0] - 1))[None, :] & ((v >= 0) & (v <= dens.shape[2] - 1))[:, None]
    u = np.clip(u, 0, dens.shape[0] - 1.001); v = np.clip(v, 0, dens.shape[2] - 1.001); i = u.astype(int); j = v.astype(int); f = (u - i)[None, :]; e = (v - j)[:, None]
    if d is None: get = lambda a, b: g[a[None, :], 0, b[:, None]]
    else:
        m = d.astype(int); t = d - m; get = lambda a, b: g[a[None, :], m, b[:, None]] * (1 - t) + g[a[None, :], m + 1, b[:, None]] * t
    total = (get(i, j) * (1 - f) + get(i + 1, j) * f) * (1 - e) + (get(i, j + 1) * (1 - f) + get(i + 1, j + 1) * f) * e
    return np.exp(-np.where(inside, total, 0) * air.step * DENSITY).astype(np.float32)

def blur(img, r):
    for axis in (0, 1):
        p = np.pad(img, [(r + 1, r) if i == axis else (0, 0) for i in range(img.ndim)], mode='edge').cumsum(axis=axis, dtype=np.float64)
        img = (np.take(p, range(2 * r + 1, p.shape[axis]), axis) - np.take(p, range(0, p.shape[axis] - 2 * r - 1), axis)) / (2 * r + 1)
    return img
def firm(shade, alpha, most=.75, reach=1):
    """The loose vapour at the edge is lit from all round, and came out as a pale outline: it takes its shade from the cloud just inside it."""
    weight = alpha ** 6 + 1e-7; total = np.zeros_like(shade); share = np.zeros_like(shade)
    for r, k in ((2, 1), (5, .1), (12, .01), (30, .0001)): r = int(r * reach + .5); total = total + blur(shade * weight, r) * k; share = share + blur(weight, r) * k
    t = np.clip((alpha - most) / .24, 0, 1); t = t * t * (3 - 2 * t)
    return shade * t + total / share * (1 - t)
def spread(l, where, low, high): # from the darkest hollow to the brightest crown, so that each light has its whole range to show shape with
    a, b = np.percentile(l[where], [2, 99]); return low + np.clip((l - a) / (b - a), 0, 1.15) * (high - low)
RANGE = ((.02, .88), (.30, .88), (.10, .88))

def smaller(img, k):
    """A picture [k] times smaller, each point the mean of k by k, by how solid they are."""
    h, w = img.shape[0] // k, img.shape[1] // k; p = img[:h * k, :w * k].astype(np.float64); a = p[..., 3:4]; q = np.concatenate([p[..., :3] * (a + 1e-6), a + 1e-6], 2)
    q = q.reshape(h, k, w, k, 4).mean((1, 3)); return np.concatenate([q[..., :3] / q[..., 3:4], q[..., 3:4] - 1e-6], 2)
def save(path, img):
    img = np.clip(img, 0, 1).astype(np.float32); img[img[..., 3] < 1.5 / 255, 3] = 0; h, w = img.shape[:2]
    im = bpy.data.images.new('out', w, h, alpha=True); im.colorspace_settings.name = 'Non-Color'; im.alpha_mode = 'STRAIGHT'
    im.pixels.foreach_set(np.ascontiguousarray(img[::-1]).ravel()); im.filepath_raw = path; im.file_format = 'PNG'; im.save(); bpy.data.images.remove(im)
