# The small things of the game, as solid objects: her safety balloons and the scraps of one that has popped, confetti,
# and what drifts in the air of three worlds (dandelion seeds, clots of dust, crystals of ice).
#   Blender --background --factory-startup --python-exit-code 1 --python art/blender/bits.py -- <out folder> [names] [samples=N] [size=N]
# names: balloon scrap paper seed dust ice (all of them without a name). size=4 makes the pictures four times as big, to look at closely.
# Writes bits_<name>_NN.png. All are in ordinary colours, except the dust, whose picture is light (see cloud.py).
# One unit here is one world unit of the game for the balloon; the others fill their cell and are drawn at any size.
import bpy, sys, math, os, tempfile, shutil
from mathutils import Vector, Matrix
import numpy as np
argv = sys.argv[sys.argv.index('--') + 1:]
out = argv[0]; names = [a for a in argv[1:] if '=' not in a] or ['balloon', 'scrap', 'paper', 'seed', 'dust', 'ice']
opts = dict(a.split('=') for a in argv[1:] if '=' in a); SAMPLES = int(opts.get('samples', 0)); SIZE = int(opts.get('size', 1))
temp = tempfile.mkdtemp(prefix='bits_')
TAU = 2 * math.pi
SUN = Vector((1.0, -.62, 1.0)).normalized() # where the sun is: the upper right, a little in front, as for the clouds

def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (1.0,)
def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

# ---------------------------------------------------------------- a stage: camera, sun, sky

def stage(cell, across, samples, fill, sun=3.0, sun_size=6, sun_colour='FFE7BE', mirrored=True):
    """An empty scene looking straight ahead at a cell of [cell] pixels, [across] units wide. [fill] is the light of the sky: below, level and above."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.sensor_fit = 'HORIZONTAL'; cam.ortho_scale = across; cam.clip_end = 1000
    co = bpy.data.objects.new('cam', cam); s.collection.objects.link(co); co.location = (0, -200, 0); co.rotation_euler = (math.radians(90), 0, 0); s.camera = co
    l = bpy.data.lights.new('sun', 'SUN'); l.energy = sun; l.angle = math.radians(sun_size); l.color = srgb(sun_colour)[:3]
    so = bpy.data.objects.new('sun', l); s.collection.objects.link(so); so.rotation_euler = (-SUN).to_track_quat('-Z', 'Y').to_euler(); so.visible_glossy = mirrored
    w = bpy.data.worlds.new('w'); s.world = w; w.use_nodes = True; nt = w.node_tree; bg = nt.nodes['Background']
    ramp = nt.nodes.new('ShaderNodeValToRGB'); tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); mp = nt.nodes.new('ShaderNodeMapRange'); mp.inputs['From Min'].default_value = -1
    nt.links.new(tex.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], mp.inputs['Value']); nt.links.new(mp.outputs[0], ramp.inputs['Fac']); nt.links.new(ramp.outputs[0], bg.inputs['Color'])
    e = ramp.color_ramp.elements; e[0].color = srgb(fill[0]); e[1].color = srgb(fill[2]); m = e.new(.5); m.color = srgb(fill[1])
    bg.inputs['Strength'].default_value = fill[3]
    # (no stopping early where it looks done: when that happens depends on how busy the Mac is, and the picture must always be the same)
    s.render.engine = 'CYCLES'; c = s.cycles; c.samples = SAMPLES or samples; c.use_denoising = False; c.use_adaptive_sampling = False; c.max_bounces = 12; c.transparent_max_bounces = 24
    c.sample_clamp_indirect = 6; c.caustics_reflective = False; c.caustics_refractive = False; c.seed = 1; c.filter_width = 1.3
    pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
    for d in pr.devices: d.use = True
    c.device = 'GPU'
    s.render.film_transparent = True; s.render.resolution_x = cell[0] * SIZE; s.render.resolution_y = cell[1] * SIZE; s.render.resolution_percentage = 100
    s.render.image_settings.file_format = 'OPEN_EXR'; s.render.image_settings.color_mode = 'RGBA'; s.render.image_settings.color_depth = '32'
    s.view_settings.view_transform = 'Standard'
    return s

def shot():
    """Renders, and gives the picture as light (not colours for the screen), multiplied by how solid it is, from the top down."""
    s = bpy.context.scene; s.render.filepath = f'{temp}/shot.exr'; bpy.ops.render.render(write_still=True)
    im = bpy.data.images.load(s.render.filepath); w, h = im.size
    q = np.empty(w * h * 4, np.float32); im.pixels.foreach_get(q); bpy.data.images.remove(im)
    return q.reshape(h, w, 4)[::-1].copy()

def save(name, rgb, alpha, encode=True):
    """[rgb] is not multiplied by [alpha]. The colour of the edge is carried out into what is empty, so that nothing dark can creep in when it is scaled."""
    if encode: rgb = np.where(rgb <= .0031308, rgb * 12.92, 1.055 * np.maximum(rgb, 1e-6) ** (1 / 2.4) - .055)
    rgb = np.clip(rgb, 0, 1); a = np.clip(alpha, 0, 1); known = (a > .02).astype(np.float32); c = rgb * known[..., None]
    for _ in range(6 * SIZE):
        k = sum(np.roll(np.roll(known, i, 0), j, 1) for i in (-1, 0, 1) for j in (-1, 0, 1)); t = sum(np.roll(np.roll(c, i, 0), j, 1) for i in (-1, 0, 1) for j in (-1, 0, 1))
        new = (known == 0) & (k > 0); c[new] = t[new] / k[new][:, None]; known[new] = 1
    a = np.where(a < 1.5 / 255, 0, a); h, w = a.shape
    im = bpy.data.images.new(name, w, h, alpha=True); im.colorspace_settings.name = 'Non-Color'; im.alpha_mode = 'STRAIGHT'
    im.pixels.foreach_set(np.dstack([c, a]).astype(np.float32)[::-1].ravel()); im.filepath_raw = f'{out}/bits_{name}.png'; im.file_format = 'PNG'; im.save(); bpy.data.images.remove(im)
    edge = max(a[0].max(), a[-1].max(), a[:, 0].max(), a[:, -1].max())
    if edge > .02: print(f'WARNING: {name} reaches the edge of its cell ({edge:.2f})')

def blur(img, r):
    for axis in (0, 1):
        for _ in range(2): p = np.pad(img, [(r + 1, r) if i == axis else (0, 0) for i in range(2)]).cumsum(axis); img = (np.take(p, range(2 * r + 1, p.shape[axis]), axis) - np.take(p, range(0, p.shape[axis] - 2 * r - 1), axis)) / (2 * r + 1)
    return img

def apart(q):
    """The colour and how solid it is. Where light shines off something you can see through, it is as solid as the light is strong."""
    a = np.maximum(q[..., 3], np.clip(q[..., :3].max(-1), 0, 1)); return q[..., :3] / np.maximum(a, 1e-4)[..., None], a

def mesh(name, v, f, mat, flat=False):
    me = bpy.data.meshes.new(name); me.from_pydata([tuple(p) for p in v], [], [tuple(p) for p in f]); me.validate()
    ob = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(ob); me.materials.append(mat)
    for p in me.polygons: p.use_smooth = not flat
    return ob

def grid(nu, nv, closed):
    """The faces of a net of nu by nv points, joined up along the second when [closed]."""
    return [(i * nv + j, i * nv + (j + 1) % nv, (i + 1) * nv + (j + 1) % nv, (i + 1) * nv + j) for i in range(nu - 1) for j in range(nv if closed else nv - 1)]

class Nodes:
    """A material written down in one line each."""
    def __init__(self, name):
        self.m = bpy.data.materials.new(name); self.m.use_nodes = True; self.t = self.m.node_tree; self.t.nodes.clear()
    def add(self, kind, out=0, **inputs):
        n = self.t.nodes.new('ShaderNode' + kind)
        for k, v in inputs.items():
            k = k.replace('_', ' ')
            if k.startswith('set '): setattr(n, k[4:].replace(' ', '_'), v); continue
            s = n.inputs[int(k[1:])] if k[0] == 'i' and k[1:].isdigit() else n.inputs[k]
            if isinstance(v, bpy.types.NodeSocket): self.t.links.new(v, s)
            else: s.default_value = v
        return n.outputs[out]
    def math(self, op, a, b=0.0, c=0.0):
        n = self.t.nodes.new('ShaderNodeMath'); n.operation = op
        for s, v in zip(n.inputs, (a, b, c)):
            if isinstance(v, bpy.types.NodeSocket): self.t.links.new(v, s)
            else: s.default_value = v
        return n.outputs[0]
    def towards(self, d, power):
        """How far the surface faces [d]: 1 for straight at it, 0 from side on; [power] gathers it closer."""
        g = self.t.nodes.new('ShaderNodeNewGeometry'); v = self.t.nodes.new('ShaderNodeVectorMath'); v.operation = 'DOT_PRODUCT'
        self.t.links.new(g.outputs['Normal'], v.inputs[0]); v.inputs[1].default_value = Vector(d).normalized()
        return self.math('POWER', self.math('MAXIMUM', v.outputs['Value'], 0.0), power)
    def done(self, shader):
        o = self.t.nodes.new('ShaderNodeOutputMaterial'); self.t.links.new(shader, o.inputs['Surface']); return self.m

def only_mirrored(ob):
    """A light that is seen in what shines, and lights nothing."""
    for k in ('visible_camera', 'visible_diffuse', 'visible_transmission', 'visible_shadow', 'visible_volume_scatter'): setattr(ob, k, False)

def shining(name, colour, strength):
    n = Nodes(name); return n.done(n.add('Emission', Color=srgb(colour), Strength=strength))

def reflected(nx, ny, nz, far):
    """Where something has to be, to be seen mirrored where the surface faces (nx, ny, nz)."""
    n = Vector((nx, ny, nz)).normalized(); d = Vector((0, 1, 0)); return (d - 2 * d.dot(n) * n) * far

# ---------------------------------------------------------------- her balloon

def balloon():
    stage((112, 144), 32, 400, ('A87C92', '9C90C2', 'CFDDF0', .50), sun=4.3, mirrored=False)
    n = Nodes('rubber'); light = n.t.nodes.new('ShaderNodeLightPath'); thick = n.add('Attribute', out=2, set_attribute_name='thick')
    facing = n.math('SUBTRACT', 1.0, n.add('LayerWeight', out=1, Blend=.5)) # 1 where it faces us, 0 at its outline
    skin = n.add('MixRGB', Fac=thick, Color1=srgb('E57C67'), Color2=srgb('A03428'))
    glow = n.add('MixRGB', Fac=thick, Color1=srgb('F58A68'), Color2=srgb('B83C28'))
    body = n.add('MixShader', i0=.46, i1=n.add('BsdfDiffuse', Color=skin), i2=n.add('BsdfTranslucent', Color=glow))
    # the sun goes in through it, coloured; and we see through its middle a little
    clear = n.math('MULTIPLY', n.math('MULTIPLY', facing, .30), n.math('SUBTRACT', 1.0, thick))
    clear = n.math('ADD', n.math('MULTIPLY', clear, light.outputs['Is Camera Ray']), n.math('MULTIPLY', light.outputs['Is Shadow Ray'], .62))
    body = n.add('MixShader', i0=clear, i1=body, i2=n.add('BsdfTransparent', Color=srgb('FF9A7C')))
    shine = n.math('MULTIPLY', n.math('POWER', n.add('LayerWeight', out=1, Blend=.5), 3.0), .30) # (more at the outline)
    # the sun that has come in through the near side lights the far one from within; and a soft bloom where it falls
    inner = n.math('MULTIPLY', n.towards((-.70, -.16, -.62), 2.6), n.math('SUBTRACT', 1.05, thick))
    body = n.add('AddShader', i0=body, i1=n.add('Emission', Color=srgb('FFA765'), Strength=n.math('MULTIPLY', inner, .92)))
    body = n.add('AddShader', i0=body, i1=n.add('Emission', Color=srgb('FFD2BE'), Strength=n.math('MULTIPLY', n.math('MULTIPLY', n.towards((.50, -.60, .56), 4.0), .44), n.math('SUBTRACT', 1.0, thick))))
    rubber = n.done(n.add('MixShader', i0=n.math('MULTIPLY', n.math('ADD', shine, .05), n.math('SUBTRACT', 1.0, n.math('MULTIPLY', thick, .6))), i1=body, i2=n.add('BsdfAnisotropic', Color=(1, 1, 1, 1), Roughness=n.math('ADD', .13, n.math('MULTIPLY', thick, .3)))))

    # its outline from the top down: a plump body, a throat, the knot, and the lip below it
    u = np.linspace(0, 1, 90) * math.pi; low = (1 - np.cos(u)) / 2
    r = np.sin(u) * (1 - .26 * low ** 2.2); r *= 11.5 / r.max(); z = 14.3 * np.cos(u) - .9 * low ** 5
    keep = ~((low > .5) & (r < 1.25)); r, z = r[keep], z[keep]
    r = np.concatenate([r, [1.05, 1.0, 1.55, 1.75, 1.5, .95, 1.15, 1.75, 2.3, 2.45]]); z = np.concatenate([z, z[-1] - np.array([.35, .7, 1.0, 1.4, 1.8, 2.05, 2.4, 2.9, 3.5, 3.65])])
    neck = z[-10]; sides = 96; ang = np.arange(sides) * TAU / sides
    rr = np.repeat(r[:, None], sides, 1); body_part = z > neck
    # no balloon is quite round; it is gathered into folds above the knot, and its lip is a little ruffled
    rr *= 1 + .012 * np.cos(2 * ang + .6) + .008 * np.cos(3 * ang + 2)
    folds = smooth(neck + 5.5, neck + .2, z)[:, None] * body_part[:, None]; rr *= 1 + .085 * folds * np.cos(9 * ang + 1.2 * np.sin(ang)) + .03 * folds * np.cos(5 * ang + 1)
    lip = smooth(neck - 2.2, neck - 3.6, z)[:, None]; rr *= 1 + .16 * lip * np.cos(3 * ang + .5) + .08 * lip * np.cos(5 * ang)
    x = rr * np.cos(ang); y = rr * np.sin(ang); zz = np.repeat(z[:, None], sides, 1) + lip * .35 * np.cos(2 * ang + 1)
    x = x + .35 * smooth(0, -16, zz) * np.sin(zz * .4) # the throat is not quite straight
    v = np.stack([x, y, zz], -1).reshape(-1, 3)
    ob = mesh('balloon', v, grid(len(r), sides, True), rubber)
    # thin where it is stretched, thick (and deeper in colour) at the throat and in the small teat on top
    t = np.clip(smooth(neck + 5, neck + .5, z) + .75 * smooth(13.2, 14.6, z), 0, 1); a = ob.data.attributes.new('thick', 'FLOAT', 'POINT'); a.data.foreach_set('value', np.repeat(t, sides).astype(np.float32))

    # what is mirrored in it: a window of sky at the upper right, and a soft light from below
    far = 80; at = reflected(.43, -.72, .50, far); q = (-at).to_track_quat('Z', 'Y').to_matrix()
    def pane(x0, x1, y0, y1, strength, round=2.5):
        pts = []; k = 6
        for cx, cy, st in ((x1 - round, y1 - round, 0), (x0 + round, y1 - round, 1), (x0 + round, y0 + round, 2), (x1 - round, y0 + round, 3)):
            pts += [(cx + round * math.cos((st + i / k) * math.pi / 2), cy + round * math.sin((st + i / k) * math.pi / 2)) for i in range(k + 1)]
        only_mirrored(mesh('pane', [at + q @ Vector((a, b, 0)) for a, b in pts], [range(len(pts))], shining('pane', 'FFF6E6', strength)))
    pane(-30, 30, 3.2, 50, 17, 10); pane(-30, 30, -44, -3.2, 10, 10)
    below = reflected(.10, -.45, -.89, far); q2 = (-below).to_track_quat('Z', 'Y').to_matrix()
    n = Nodes('below'); d = n.add('TexGradient', out=1, set_gradient_type='SPHERICAL', Vector=n.add('TexCoord', out=3))
    soft = n.done(n.add('Emission', Color=srgb('FFD9C0'), Strength=n.math('MULTIPLY', d, 9.0)))
    disc = mesh('below', [(math.cos(i * TAU / 48), math.sin(i * TAU / 48), 0) for i in range(48)], [range(48)], soft); disc.matrix_world = Matrix.Translation(below) @ q2.to_4x4() @ Matrix.Diagonal((95, 26, 1, 1)); only_mirrored(disc)

    for k in range(8):
        p = k * TAU / 8
        squeeze = .014 * math.cos(p + .4)
        m = Matrix.Rotation(math.radians(4.5) * math.sin(p), 4, 'Y') @ Matrix.Rotation(math.radians(9) * math.cos(p), 4, 'X') @ Matrix.Rotation(math.radians(26) * math.sin(p + .9), 4, 'Z')
        m = Matrix.Translation((0, 0, 1.6)) @ m @ Matrix.Diagonal((1 + squeeze, 1 + squeeze, 1 - squeeze, 1)); ob.matrix_world = m
        tie = m @ Vector((float(x[-9].mean()), 0, float(z[-10] - .75)))
        c, al = apart(shot()); save(f'balloon_{k:02d}', c, al)
        print(f'balloon {k}: the string is tied at x {.5 + tie.x / 32:.3f} y {.5 - tie.z / (32 * 144 / 112):.3f} of the cell')

# ---------------------------------------------------------------- a torn scrap of one, and a strip of paper

def sheet_material(name, clear, gloss, light='F4F4F4'):
    n = Nodes(name); c = srgb(light)
    body = n.add('MixShader', i0=clear, i1=n.add('BsdfDiffuse', Color=c), i2=n.add('BsdfTranslucent', Color=c))
    return n.done(n.add('MixShader', i0=n.math('ADD', n.math('MULTIPLY', n.add('LayerWeight', out=0, Blend=.3), gloss), gloss * .12), i1=body, i2=n.add('BsdfAnisotropic', Color=(1, 1, 1, 1), Roughness=.22)))

def grey(q, low, high, floor, gamma=1.0):
    """The game multiplies this by a colour: no colour of its own, and its range of light and dark set by the whole tumble ([low] to [high])."""
    a = q[..., 3]; l = q[..., :3].mean(-1) / np.maximum(a, 1e-4); v = floor + (1 - floor) * np.clip((l - low) / (high - low), 0, 1) ** gamma
    return np.repeat(v[..., None], 3, -1), a

def range_of(shots):
    every = np.concatenate([(q[..., :3].mean(-1) / np.maximum(q[..., 3], 1e-4))[q[..., 3] > .9] for q in shots]); return np.percentile(every, [2, 97])

def scrap():
    stage((48, 48), 2.9, 300, ('6A6A70', '8A8A92', 'B8BCC4', .55), sun=4.0)
    n = 41; u, w = np.meshgrid(np.linspace(-1, 1, n), np.linspace(-1, 1, n), indexing='ij'); rng = np.random.default_rng(5)
    a, b = u * np.sqrt(1 - w ** 2 / 2), w * np.sqrt(1 - u ** 2 / 2); ang = np.arctan2(b, a) # a square net pulled into a round one, and that to a torn outline
    torn = 1 + sum(rng.uniform(.04, .16) / (1 + i * .2) * np.cos((i + 2) * ang + rng.uniform(0, TAU)) for i in range(10)); far = np.sqrt(a ** 2 + b ** 2)
    a = 1.12 * a * (1 + (torn - 1) * far ** 2); b = .64 * b * (1 + (torn - 1) * far ** 2)
    b = b + .22 * a ** 2 # (a crescent rather than a leaf)
    bend = 1.55; x = np.sin(a * bend) / bend; y = (1 - np.cos(a * bend)) / bend + .5 * b ** 2 - .07 * np.sin(5 * a + 3 * b); z = b + .12 * a * b
    ob = mesh('scrap', np.stack([x, y - .3, z - .1], -1).reshape(-1, 3), grid(n, n, False), sheet_material('rubber', .30, .5))
    d = ob.modifiers.new('thick', 'SOLIDIFY'); d.thickness = .05; d.offset = 0
    shots = []
    for k in range(8):
        ob.matrix_world = Matrix.Rotation(math.radians(24), 4, 'Y') @ Matrix.Rotation(math.radians(14), 4, 'Z') @ Matrix.Rotation(k * TAU / 8 + .5, 4, 'X') @ Matrix.Rotation(math.radians(18) * math.sin(k * TAU / 8), 4, 'Z'); shots.append(shot())
    lo, hi = range_of(shots)
    for k, q in enumerate(shots): save(f'scrap_{k:02d}', *grey(q, lo, hi, .42, .75))

def paper():
    stage((48, 48), 2.44, 300, ('55555C', '7C7C84', 'A8ACB4', .5), sun=4.0)
    nl, nw = 40, 9; l = np.linspace(-1, 1, nl)[:, None] * 1.06; w = np.linspace(-1, 1, nw)[None, :] * .42
    # a strip cut from a sheet that was rolled up: it curls, more at one end, and is twisted a little
    turn = .72 * l + .38 * l ** 2; step = 1.06 * 2 / (nl - 1)
    x = np.cumsum(np.cos(turn), 0) * step; y = np.cumsum(np.sin(turn), 0) * step; x -= x.mean(); y -= y.mean()
    tw = .30 * l; X = x + 0 * w; Y = y + w * np.sin(tw); Z = w * np.cos(tw)
    ob = mesh('paper', np.stack([X, Y, Z], -1).reshape(-1, 3), grid(nl, nw, False), sheet_material('paper', .16, .35))
    d = ob.modifiers.new('thick', 'SOLIDIFY'); d.thickness = .045; d.offset = 0
    shots = []
    for k in range(12):
        p = k * TAU / 12
        ob.matrix_world = Matrix.Rotation(math.radians(-20 + 13 * math.sin(p)), 4, 'Y') @ Matrix.Rotation(math.radians(16) * math.cos(p), 4, 'Z') @ Matrix.Rotation(p + .35, 4, 'X'); shots.append(shot())
    lo, hi = range_of(shots)
    for k, q in enumerate(shots): save(f'paper_{k:02d}', *grey(q, lo, hi, .40, .7))

# ---------------------------------------------------------------- a dandelion seed

def tube(points, radii, sides=5):
    v = []; pts = [Vector(p) for p in points]
    for i, p in enumerate(pts):
        d = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized(); a = d.cross(Vector((.3, .9, .2))).normalized(); b = d.cross(a)
        v += [p + float(radii[i]) * (a * math.cos(j * TAU / sides) + b * math.sin(j * TAU / sides)) for j in range(sides)]
    return v, grid(len(pts), sides, True)

def join(parts):
    v, f = [], []
    for a, b in parts: f += [tuple(i + len(v) for i in p) for p in b]; v += a
    return v, f

def seed():
    stage((64, 64), 2.3, 300, ('E3CDBE', 'EDE4EC', 'F6FAFC', .95), sun=3.4, sun_colour='FFF6E4')
    n = Nodes('hair'); c = srgb('FFF9E8'); hair = n.done(n.add('MixShader', i0=.55, i1=n.add('BsdfDiffuse', Color=c), i2=n.add('BsdfTranslucent', Color=c)))
    n = Nodes('stalk'); stalk = n.done(n.add('BsdfDiffuse', Color=srgb('CDB68C')))
    n = Nodes('husk'); husk = n.done(n.add('BsdfDiffuse', Color=srgb('8A6238')))
    n = Nodes('fluff'); face = n.add('LayerWeight', out=1, Blend=.5)
    fluff = n.done(n.add('MixShader', i0=n.math('ADD', .12, n.math('MULTIPLY', face, .16)), i1=n.add('BsdfTransparent'), i2=n.add('BsdfTranslucent', Color=c)))
    rng = np.random.default_rng(11); top = Vector((0, 0, .18)); hairs = []; count = 22
    for i in range(count):
        a = (i + rng.uniform(-.3, .3)) * TAU / count; long = .78 * rng.uniform(.9, 1.06); rise = rng.uniform(.30, .62) if i % 2 else rng.uniform(.62, .95)
        out_ = Vector((math.cos(a), math.sin(a), 0)); pts = [top + (out_ * math.cos(rise * (1.25 - .55 * t)) + Vector((0, 0, 1)) * math.sin(rise * (1.25 - .55 * t))) * long * t for t in np.linspace(0, 1, 7)]
        hairs.append(tube(pts, np.linspace(.021, .014, 7)))
        for t in (.45, .62, .78, .92): # the down on each hair
            at = pts[0].lerp(pts[-1], t); d = (pts[-1] - pts[0]).normalized(); side = d.cross(Vector((0, 0, 1))).normalized()
            for sg in (-1, 1): hairs.append(tube([at, at + (d * .6 + side * sg * .8 + Vector((0, 0, rng.uniform(-.3, .3)))) * .12], [.010, .005], 4))
    parts = [mesh('hairs', *join(hairs), hair)]
    line = [Vector((.045 * math.sin(t * 2.6), .02 * math.sin(t * 4), .18 - 1.02 * t)) for t in np.linspace(0, 1, 12)]
    parts.append(mesh('thread', *tube(line, np.full(12, .029), 6), stalk))
    end = line[-1]; parts.append(mesh('husk', *tube([end + Vector((0, 0, .05 - .30 * t)) for t in np.linspace(0, 1, 9)], .062 * np.sin(np.linspace(.12, .97, 9) * math.pi) ** .8 + .004, 8), husk))
    k_, m_ = 9, 40; dome = []
    for t in np.linspace(.12, .97, k_): # (the air held between the hairs)
        up = .66 * (1.25 - .55 * t); dome += [top + Vector((math.cos(a) * math.cos(up), math.sin(a) * math.cos(up), math.sin(up))) * (.76 + .03 * math.cos(5 * a)) * t for a in np.arange(m_) * TAU / m_]
    parts.append(mesh('fluff', dome, grid(k_, m_, True), fluff))
    for k in range(8):
        p = k * TAU / 8
        m = Matrix.Translation((.02, 0, .05)) @ Matrix.Rotation(math.radians(13 + 8 * math.sin(p)), 4, 'Y') @ Matrix.Rotation(math.radians(17 + 8 * math.cos(p)), 4, 'X') @ Matrix.Rotation(math.radians(12) * math.sin(p + 1), 4, 'Z')
        for o in parts: o.matrix_world = m
        c_, a = apart(shot()); save(f'seed_{k:02d}', c_, a)

# ---------------------------------------------------------------- dust

def dust():
    """Loose clots of dust, worked out step by step through the cloud: how much of each light is left when it gets to each point."""
    N = 96; g = (np.arange(N) + .5) / N * 2 - 1; X, Y, Z = np.meshgrid(g, g, g, indexing='ij') # x right, y away from us, z up
    def noise(sd, cells):
        r = np.random.default_rng(sd).random((cells + 2,) * 3).astype(np.float32); at = (g + 1) / 2 * cells; i = at.astype(int); f = at - i; f = f * f * (3 - 2 * f)
        for ax in range(3): r = np.take(r, i, ax) * (1 - f).reshape([-1 if q == ax else 1 for q in range(3)]) + np.take(r, i + 1, ax) * f.reshape([-1 if q == ax else 1 for q in range(3)])
        return r
    def pick(f, p): # the density where the light has come from, a step nearer to its source
        i = [np.clip(np.rint((c + 1) / 2 * N - .5).astype(int), 0, N - 1) for c in p]; inside = np.all([np.abs(c) < 1 for c in p], 0); return f[tuple(i)] * inside
    def left(f, way, thick, steps=26, step=.055):
        t = np.zeros_like(f)
        for s in range(1, steps): t += pick(f, (X + way[0] * step * s, Y + way[1] * step * s, Z + way[2] * step * s))
        return np.exp(-t * step * thick)
    # each is drawn out to the left, where the wind has come from
    clots = {'a': (6, [(.22, 0, .02, .46), (-.16, .05, -.06, .40), (-.52, 0, -.12, .30)]), 'b': (8, [(.44, 0, .10, .34), (.08, 0, .02, .36), (-.30, 0, -.02, .34), (-.62, 0, .06, .24)]), 'c': (14, [(.12, 0, -.04, .50), (-.34, 0, .12, .34), (.48, 0, .16, .26)])}
    def grains(pic, sd):
        """Single grains, big enough to be told apart, thickest where the dust is."""
        rng = np.random.default_rng(sd + 200); yy, xx = np.mgrid[0:N, 0:N]; made = 0
        near = sum(np.roll(np.roll(pic[..., 3], i, 0), j, 1) for i in (-8, 0, 8) for j in (-8, 0, 8)) / 9
        while made < 46:
            x, y = rng.uniform(6, N - 6, 2)
            if near[int(y), int(x)] < rng.uniform(.02, .5): continue
            size = rng.uniform(.8, 1.7); a = np.exp(-((xx - x) ** 2 + (yy - y) ** 2) / size ** 2) * rng.uniform(.35, .85); lit = (rng.uniform(.55, 1), rng.uniform(.5, .9), rng.uniform(.2, .5)); made += 1
            total = a + pic[..., 3] * (1 - a)
            for c in range(3): pic[..., c] = (lit[c] * a + pic[..., c] * pic[..., 3] * (1 - a)) / np.maximum(total, 1e-4)
            pic[..., 3] = total
    for name, (sd, balls) in clots.items():
        f = np.full(X.shape, -1.0)
        for x, y, z, r in balls: f = np.maximum(f, 1 - np.sqrt((X - x) ** 2 + (Y - y) ** 2 + ((Z - z) * 1.12) ** 2) / r)
        f = f + (noise(sd, 5) - .5) * .8 + (noise(sd + 50, 11) - .5) * .6
        f = np.clip(f, 0, None) ** 1.7 * smooth(.98, .5, np.sqrt(X ** 2 + Y ** 2 + Z ** 2)); f *= .3 + 1.2 * noise(sd + 90, 24)
        thick = 5.5; seen = np.exp(-np.cumsum(f, 1) * 2 / N * thick); w = -np.diff(np.concatenate([np.ones((N, 1, N)), seen], 1), axis=1); alpha = w.sum(1)
        ways = {'sun': SUN, 'sky': (0, -.35, .94), 'below': (0, -.3, -.95)}; lights = []
        for d in ways.values(): lights.append((left(f, d, thick * .85) * w).sum(1) / np.maximum(alpha, 1e-3))
        def spread(l, low, high): a, b = np.percentile(l[alpha > .25], [4, 97]); return low + np.clip((l - a) / (b - a), 0, 1.1) * (high - low)
        pic = np.dstack([spread(lights[0], .30, .95), spread(lights[1], .30, .88), spread(lights[2], .12, .85), np.clip(alpha, 0, 1)]).transpose(1, 0, 2)[::-1].copy()
        grains(pic, sd)
        # down to the size of the cell, each point weighed by how solid it is
        size = 48 * SIZE
        if size < N: b = N // size; p = pic[..., :3] * pic[..., 3:]; a = pic[..., 3].reshape(size, b, size, b).mean((1, 3)); c = p.reshape(size, b, size, b, 3).mean((1, 3)) / np.maximum(a, 1e-4)[..., None]
        else: r = size // N; c = pic[..., :3].repeat(r, 0).repeat(r, 1); a = pic[..., 3].repeat(r, 0).repeat(r, 1)
        save(f'dust_{name}', c, a, encode=False)

# ---------------------------------------------------------------- ice

def ice():
    stage((48, 48), 2.62, 300, ('3F68A2', '86B6DA', 'E2F5FE', .75), sun=2.0, sun_size=20, sun_colour='F4F6F2')
    n = Nodes('ice'); face = n.add('LayerWeight', out=1, Blend=.5) # 0 facing us, 1 edge on
    solid = n.add('Attribute', out=2, set_attribute_name='solid')
    tint = n.add('MixRGB', Fac=face, Color1=srgb('D6F1FC'), Color2=srgb('5E94C6'))
    body = n.add('MixShader', i0=.5, i1=n.add('BsdfDiffuse', Color=tint), i2=n.add('BsdfTranslucent', Color=tint))
    see = n.math('MINIMUM', 1.0, n.math('ADD', n.math('MULTIPLY', solid, .8), n.math('MULTIPLY', face, .22)))
    body = n.add('MixShader', i0=see, i1=n.add('BsdfTransparent', Color=(1, 1, 1, 1)), i2=body)
    glass = n.done(n.add('MixShader', i0=n.math('ADD', .10, n.math('MULTIPLY', n.add('LayerWeight', out=0, Blend=.35), .6)), i1=body, i2=n.add('BsdfAnisotropic', Color=(1, 1, 1, 1), Roughness=.33)))
    # a thin plate, six-sided, with a notch in each side; a ridge runs out to each corner, and between them it is as clear as glass
    nr, na = 22, 144; rho = np.linspace(0, 1, nr)[:, None]; ang = np.arange(na)[None, :] * TAU / na; six = TAU / 6
    off = np.abs((ang + six / 2) % six - six / 2) # how far from the nearest corner, as an angle
    rim = np.cos(six / 2) / np.cos(six / 2 - off) * (1 - .20 * smooth(.30, six / 2, off)); rad = rho * rim
    aside = rad * np.sin(off); ridge = smooth(.105, .035, aside) * smooth(1.02, .9, rho); barb = smooth(.05, .02, np.abs(rad * np.cos(off) + aside * .58 - .66)) * smooth(.40, .30, aside); edge = smooth(.86, .97, rho)
    h = .030 + .055 * ridge * (1 - .4 * rho) + .022 * barb - .012 * edge; sol = np.clip(.05 + .80 * ridge + .5 * barb + .75 * edge, 0, 1)
    front = np.stack([rad * np.cos(ang), -h, rad * np.sin(ang)], -1).reshape(-1, 3); back = front * [1, -1, 1]; k = nr * na; g = grid(nr, na, True)
    ob = mesh('ice', np.concatenate([front, back]), g + [tuple(i + k for i in q[::-1]) for q in g] + [((nr - 1) * na + j, (nr - 1) * na + (j + 1) % na, k + (nr - 1) * na + (j + 1) % na, k + (nr - 1) * na + j) for j in range(na)], glass)
    a = ob.data.attributes.new('solid', 'FLOAT', 'POINT'); a.data.foreach_set('value', np.tile(sol.ravel(), 2).astype(np.float32))
    # it turns about a leaning axis, and in one of the steps it faces half way between the sun and us, and throws the sun at us
    flash = (SUN + Vector((0, -1, 0))).normalized(); axis = Vector((-.42, 0, .9)); axis = (axis - axis.dot(flash) * flash).normalized()
    faces = Matrix((axis.cross(-flash), -flash, axis)).transposed().to_4x4()
    for k in range(12): # half a turn is the whole of it: a plate is the same from behind
        ob.matrix_world = Matrix.Rotation(math.pi * (k - 3) / 12, 4, axis) @ faces @ Matrix.Rotation(math.radians(9), 4, 'Y')
        # a flash spills over a little into the air round it
        q = shot(); over = np.clip(q[..., :3].min(-1) - .72, 0, .6); halo = sum(blur(over, r * SIZE) * w for r, w in ((1, .25), (3, .35), (4, .3)))
        q[..., :3] += halo[..., None] * np.array([.86, .95, 1.0]); c, al = apart(q); save(f'ice_{k:02d}', np.minimum(c, [.90, .98, 1.0]), al)

for name in names: {'balloon': balloon, 'scrap': scrap, 'paper': paper, 'seed': seed, 'dust': dust, 'ice': ice}[name](); print('ok', name)
shutil.rmtree(temp)
