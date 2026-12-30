# The hoops of a hoop run, one for each world: a solid ring in two halves (she flies up between them), the
# pennant that travels round it in 16 steps of a turn, and the lantern under its front.
#   Blender --background --factory-startup --python art/blender/hoop.py -- <out folder> <worlds|all> <ring,flag,lamp|all> [samples]
# Everything is measured in the game's units: the picture of the ring is 160 across, at 3.5 pixels a unit.
import bpy, sys, math, json, os, zlib, struct
import numpy as np
from mathutils import noise as mnoise, Vector

args = sys.argv[sys.argv.index('--') + 1:]
OUT, WORLDS, PIECES = args[0], args[1], args[2]
SAMPLES = int(args[3]) if len(args) > 3 else 128
ALL = ['earth', 'space', 'moon', 'mars', 'storm', 'frost']
WORLDS = ALL if WORLDS == 'all' else WORLDS.split(',')
PIECES = ['ring', 'flag', 'lamp'] if PIECES == 'all' else PIECES.split(',')

PX = 3.5                       # pixels a unit
ELEV = math.radians(11.5)      # how far above level the camera stands
SE, CE = math.sin(ELEV), math.cos(ELEV)
R = 75.0                       # the middle of the ring's section, all the way round
RING_W, RING_H, RING_CY = 560, 180, 92   # the picture of a half, and the row the ring's centre is on
FLAG, STEPS = 72, 16
LAMP_W, LAMP_H = 64, 96
GLOW_Z = -15.8                 # the flame, below the point the lantern hangs from
# the sections of the ring's parts: half their depth, half their height, how square they are
CORE, WRAP, COLLAR = (2.2, 3.4, 2.9), (2.9, 4.6, 3.8), (3.3, 4.65, 2.6)
FLAG_TOP = -0.2                # the height of the pennants' anchor, from the middle of the ring's section

def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (1.0,)

# dark, middle and light of every material; what the pennant shows; the light in the lantern
W = {
    'earth': dict(metal=('8E4C14', 'E3A63C', 'FFE89C'), core=('B07A3C', 'EBCB8E', 'FFF3CF'), wrap=('35613F', '6B9A5C', 'B2D190'), rope=('B08648', 'EAD3A0', 'FFF6DA'),
                  gem=('2E9E55', '8EEB98', 'E9FFE2'), cloth=('357A54', 'F5E3B4', 'F5E3B4'), lamp=('FFF7D2', 'FFC04E', 'F08A1E')),
    'space': dict(metal=('8A5A1E', 'DFAE54', 'FFF0BE'), core=('8E8474', 'EADFC6', 'FFFCF0'), wrap=('16244E', '34518E', '7E9CD2'), rope=('9A8A6C', 'E4D6B4', 'FFFCEE'),
                  gem=('2A6AD8', '8CC4FF', 'F0F8FF'), cloth=('4C7CD0', 'FBE7B4', 'FFF2CC'), lamp=('F4FAFF', '9CCBFF', '4C86E0')),
    'moon': dict(metal=('625F5C', 'C9C6BD', 'FFFFFA'), core=('6C7278', 'B1B6B7', 'E6E9E8'), wrap=('16373A', '2F605D', '6A9B93'), rope=('85868A', 'D6D6D0', 'FFFFFF'),
                 gem=('8FA6C0', 'E3EEF8', 'FFFFFF'), cloth=('E8ECE8', '275A5C', '275A5C'), lamp=('FFFFFF', 'E6EEF2', 'A9BFD2')),
    'mars': dict(metal=('6A2A10', 'CB7430', 'FFC582'), core=('5E1E10', 'AC4527', 'E08452'), wrap=('2C1510', '5B2F20', '96593A'), rope=('8A5828', 'D59D55', 'F8D596'),
                 gem=('E0591A', 'FFB04A', 'FFF0B8'), cloth=('8C2A1B', 'F3BE6C', 'F3BE6C'), lamp=('FFF1BC', 'FFA63E', 'E4601A')),
    'storm': dict(metal=('6E3412', 'CF8436', 'FFD694'), core=('B24C1C', 'E8853A', 'FBE3A0'), wrap=('A06C34', 'E5BF78', 'FFF0C2'), rope=('4A2A1C', '86543A', 'BE8A62'),
                  gem=('E08A1E', 'FFD062', 'FFF8D0'), cloth=('F6DC9E', '5A2C1C', 'C04A20'), lamp=('FFFBE0', 'FFD35C', 'EE8E24')),
    'frost': dict(metal=('94662A', 'E2B96E', 'FFF1C8'), core=('3A7A84', '86C3C2', 'E6FAF8'), wrap=('5F98BA', 'B4DCEB', 'F8FFFF'), rope=('8A9FB0', 'DCE9EE', 'FFFFFF'),
                  gem=('2F96D6', '9ADFFA', 'F2FEFF'), cloth=('1F5F92', 'EAF9FF', 'EAF9FF'), lamp=('F6FFFF', '9FE4FF', '3E9FE0')),
}

# ---------------------------------------------------------------- the stage
def stage(world):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    def sun(name, frm, strength, angle, colour):
        l = bpy.data.lights.new(name, 'SUN'); l.energy = strength; l.angle = math.radians(angle); l.color = srgb(colour)[:3]
        o = bpy.data.objects.new(name, l); s.collection.objects.link(o); o.rotation_euler = Vector(frm).to_track_quat('Z', 'Y').to_euler()
    sun('sun', (0.66, -0.56, 0.74), 4.3, 14, {'moon': 'FFF3E0', 'frost': 'FFEFD2'}.get(world, 'FFE4B8'))        # upper right, a little in front
    sun('edge', (-0.45, 0.80, 0.70), 1.1, 20, 'FFD9A0')       # a warm edge from behind
    sun('sky', (-0.85, -0.60, 0.25), 0.55, 70, 'B9CFF5')      # the open sky, on the side away from the sun
    w = bpy.data.worlds.new('w'); s.world = w; w.use_nodes = True
    nt = w.node_tree; L = nt.links.new
    tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); rng = nt.nodes.new('ShaderNodeMapRange'); rng.inputs['From Min'].default_value = -1.0
    L(tex.outputs['Generated'], sep.inputs[0]); L(sep.outputs['Z'], rng.inputs['Value'])
    def dome(stops, strength):
        g = nt.nodes.new('ShaderNodeValToRGB'); L(rng.outputs['Result'], g.inputs['Fac']); e = g.color_ramp.elements
        e[0].position, e[0].color = stops[0][0], srgb(stops[0][1]); e[1].position, e[1].color = stops[-1][0], srgb(stops[-1][1])
        for p, c in stops[1:-1]: k = e.new(p); k.color = srgb(c)
        b = nt.nodes.new('ShaderNodeBackground'); L(g.outputs['Color'], b.inputs['Color']); b.inputs['Strength'].default_value = strength; return b
    soft = dome([(0.0, '7A5A86'), (0.45, 'B79AA8'), (0.6, 'E9DCD0'), (1.0, 'D6E8F6')], 0.50)               # what cloth, wood and stone stand in: violet from below
    shine = dome([(0.0, '6E3412'), (0.28, '8E4E22'), (0.40, 'F0B878'), (0.47, 'D89C5C'), (0.52, 'B87844'), (0.57, 'FFE6B8'), (0.75, 'FFF6E2'), (1.0, 'CFE4EE')], 0.90)  # what metal mirrors: a dark land under a light sky
    lp = nt.nodes.new('ShaderNodeLightPath'); mx = nt.nodes.new('ShaderNodeMixShader')
    L(lp.outputs['Is Glossy Ray'], mx.inputs[0]); L(soft.outputs[0], mx.inputs[1]); L(shine.outputs[0], mx.inputs[2]); L(mx.outputs[0], nt.nodes['World Output'].inputs['Surface'])
    s.render.engine = 'CYCLES'; c = s.cycles; c.samples = SAMPLES; c.use_denoising = True; c.seed = 7; c.transparent_max_bounces = 48; c.max_bounces = 6; c.use_adaptive_sampling = False
    c.pixel_filter_type = 'BLACKMAN_HARRIS'; c.filter_width = 1.35
    try:
        pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
        for d in pr.devices: d.use = True
        c.device = 'GPU'
    except Exception as x: print('no graphics card:', x)
    s.render.film_transparent = True; s.render.use_persistent_data = True
    s.render.image_settings.file_format = 'PNG'; s.render.image_settings.color_mode = 'RGBA'
    s.view_settings.view_transform = 'Standard'
    return s

def camera(s, width, height, cx=0.0, cz=0.0):
    """Looks at a picture of width x height pixels; (cx, cz) is what is in its middle, across and up the picture, in units."""
    cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.ortho_scale = max(width, height) / PX; cam.clip_end = 2000
    o = bpy.data.objects.new('cam', cam); s.collection.objects.link(o); s.camera = o
    o.rotation_euler = (math.pi / 2 - ELEV, 0, 0)
    o.location = (cx, -500 * CE + cz * SE, 500 * SE + cz * CE)
    s.render.resolution_x, s.render.resolution_y = width, height

# ---------------------------------------------------------------- materials
CUTS = []   # every material's switch: which half of the ring the camera may see
def material(name, tones, metallic=0.0, rough=0.6, coat=0.0, scale=0.25, stretch=(1, 1, 1), along=False, contrast=1.0, bump=0.0, bump_scale=2.0, edge=0.5, dirt=0.75, glow=0.0,
             marble=None, inlay=None, cracks=0.0, snow=0.0, picture=None, through=0.0, sheen=0.0):
    """Paint with three tones: worn light on the edges, the middle tone broken up by soft patches, the dark in the crevices."""
    m = bpy.data.materials.new(name); m.use_nodes = True
    nt = m.node_tree; N = nt.nodes; L = nt.links.new; b = N['Principled BSDF']; out = N['Material Output']
    dark, mid, light = (srgb(t) for t in tones)
    def new(kind, **kw):
        n = N.new(kind)
        for k, v in kw.items(): setattr(n, k, v)
        return n
    def mix(fac, a, c, mode='MIX'):
        n = new('ShaderNodeMix', data_type='RGBA', blend_type=mode)
        for sock, v in ((n.inputs[0], fac), (n.inputs[6], a), (n.inputs[7], c)):
            if isinstance(v, (int, float, tuple)): sock.default_value = v
            else: L(v, sock)
        return n.outputs[2]
    def ramp(v, x0, x1):
        n = new('ShaderNodeMapRange', interpolation_type='SMOOTHSTEP'); L(v, n.inputs['Value']); n.inputs['From Min'].default_value = x0; n.inputs['From Max'].default_value = x1; return n.outputs['Result']
    def times(a, k):
        n = new('ShaderNodeMath', operation='MULTIPLY'); L(a, n.inputs[0])
        if isinstance(k, (int, float)): n.inputs[1].default_value = k
        else: L(k, n.inputs[1])
        return n.outputs[0]
    tc = new('ShaderNodeTexCoord'); mp = new('ShaderNodeMapping'); mp.inputs['Scale'].default_value = stretch
    L(tc.outputs['UV' if along else 'Object'], mp.inputs['Vector'])
    def noise(sc, detail=4.0, dist=0.0):
        n = new('ShaderNodeTexNoise'); L(mp.outputs[0], n.inputs['Vector']); n.inputs['Scale'].default_value = sc; n.inputs['Detail'].default_value = detail; n.inputs['Distortion'].default_value = dist; return n.outputs[0]
    if picture:
        im = new('ShaderNodeTexImage', extension='EXTEND'); im.image = picture; L(tc.outputs['UV'], im.inputs['Vector']); col = im.outputs['Color']
        col = mix(times(ramp(noise(scale), 0.35, 0.7), 0.25), col, mix(1.0, col, (0.62, 0.55, 0.66, 1), 'MULTIPLY'))
    elif marble:   # the bands of Jupiter: long cream and rust streaks that curl along each other
        im = new('ShaderNodeTexImage'); im.image = marble[0]; mu = new('ShaderNodeMapping'); mu.inputs['Scale'].default_value = (*marble[1], 1); L(tc.outputs['UV'], mu.inputs['Vector']); L(mu.outputs[0], im.inputs['Vector']); v = im.outputs['Color']
        col = mix(ramp(v, 0.05, 0.42), dark, mid); col = mix(ramp(v, 0.62, 0.74), col, light); col = mix(times(ramp(noise(scale), 0.45, 0.7), 0.35), col, dark)
    else:
        n = noise(scale)
        col = mix(times(ramp(n, 0.30, 0.52), 1.0), mix(0.5 * contrast, mid, dark), mid); col = mix(times(ramp(n, 0.50, 0.75), 0.55 * contrast), col, light)
    if inlay:      # let into the wood
        im = new('ShaderNodeTexImage'); im.image = inlay[0]; mu = new('ShaderNodeMapping'); mu.inputs['Scale'].default_value = (*inlay[1], 1); L(tc.outputs['UV'], mu.inputs['Vector']); L(mu.outputs[0], im.inputs['Vector'])
        sp = new('ShaderNodeSeparateColor'); L(im.outputs['Color'], sp.inputs[0]); n = noise(scale)
        col = mix(sp.outputs[1], col, srgb('A9651E')); col = mix(sp.outputs[0], col, mix(ramp(n, 0.3, 0.7), srgb(inlay[2][0]), srgb(inlay[2][1])))
    bumps = None
    if cracks:
        v = new('ShaderNodeTexVoronoi', feature='DISTANCE_TO_EDGE'); L(mp.outputs[0], v.inputs['Vector']); v.inputs['Scale'].default_value = cracks
        line = ramp(v.outputs['Distance'], 0.0, 0.07); col = mix(line, mix(0.55, col, dark), col); bumps = line
    # worn edges take the light tone, crevices the dark one
    geo = new('ShaderNodeNewGeometry')
    if edge: col = mix(times(ramp(geo.outputs['Pointiness'], 0.515, 0.60), edge), col, light)
    if dirt:
        ao = new('ShaderNodeAmbientOcclusion', samples=8); ao.inputs['Distance'].default_value = 1.6
        shade = mix(1.0, dark, (0.62, 0.50, 0.66, 1), 'MULTIPLY')
        col = mix(times(ramp(ao.outputs['AO'], 0.95, 0.35), dirt), col, shade)
    rough_in = rough
    if snow:       # frost lies on whatever looks up
        sep = new('ShaderNodeSeparateXYZ'); L(geo.outputs['Normal'], sep.inputs[0])
        add = new('ShaderNodeMath', operation='ADD'); L(sep.outputs['Z'], add.inputs[0]); L(times(noise(0.55, 5.0), 1.0), add.inputs[1])
        lie = times(ramp(add.outputs[0], 1.28 - 0.5 * snow, 1.42 - 0.5 * snow), 0.92); col = mix(lie, col, srgb('F4FCFF'))
        mt = new('ShaderNodeMath', operation='SUBTRACT'); mt.inputs[0].default_value = 1.0; L(lie, mt.inputs[1]); L(times(mt.outputs[0], metallic), b.inputs['Metallic'])
    else: b.inputs['Metallic'].default_value = metallic
    L(col, b.inputs['Base Color']); b.inputs['Roughness'].default_value = rough_in
    b.inputs['Coat Weight'].default_value = coat; b.inputs['Coat Roughness'].default_value = 0.2
    if sheen: b.inputs['Sheen Weight'].default_value = sheen
    if glow: L(col, b.inputs['Emission Color']); b.inputs['Emission Strength'].default_value = glow
    if bump or bumps:
        bp = new('ShaderNodeBump'); bp.inputs['Distance'].default_value = 0.35; bp.inputs['Strength'].default_value = bump or 0.6
        h = noise(bump_scale, 5.0)
        if bumps: h = times(h, bumps) if bump else bumps
        L(h, bp.inputs['Height']); L(bp.outputs[0], b.inputs['Normal'])
    surface = b.outputs[0]
    if through:    # cloth lets some of the sun through
        t = new('ShaderNodeBsdfTranslucent'); L(col, t.inputs['Color']); x = new('ShaderNodeMixShader'); x.inputs[0].default_value = through; L(surface, x.inputs[1]); L(t.outputs[0], x.inputs[2]); surface = x.outputs[0]
    cut(nt, surface, geo)
    return m

def cut(nt, surface, geo=None):
    """The camera does not see what is on the wrong side of the ring's widest points; the light still does, so the halves match."""
    N = nt.nodes; L = nt.links.new
    geo = geo or N.new('ShaderNodeNewGeometry'); sep = N.new('ShaderNodeSeparateXYZ'); L(geo.outputs['Position'], sep.inputs[0])
    side = N.new('ShaderNodeMath'); side.operation = 'MULTIPLY_ADD'; L(sep.outputs['Y'], side.inputs[0]); side.inputs[1].default_value = 0.0; side.inputs[2].default_value = 0.0
    hide = N.new('ShaderNodeMath'); hide.operation = 'GREATER_THAN'; L(side.outputs[0], hide.inputs[0]); hide.inputs[1].default_value = 0.0
    either = N.new('ShaderNodeMath'); either.operation = 'MAXIMUM'; L(hide.outputs[0], either.inputs[0]); L(geo.outputs['Backfacing'], either.inputs[1])   # nor the hollow inside, where it is cut open
    lp = N.new('ShaderNodeLightPath'); both = N.new('ShaderNodeMath'); both.operation = 'MULTIPLY'; L(either.outputs[0], both.inputs[0]); L(lp.outputs['Is Camera Ray'], both.inputs[1])
    clear = N.new('ShaderNodeBsdfTransparent'); x = N.new('ShaderNodeMixShader'); L(both.outputs[0], x.inputs[0]); L(surface, x.inputs[1]); L(clear.outputs[0], x.inputs[2])
    L(x.outputs[0], N['Material Output'].inputs['Surface']); CUTS.append(side)

def see(half):
    # the far half runs on a little under the near one, so that no line shows where they meet
    for side in CUTS: side.inputs[1].default_value, side.inputs[2].default_value = {'front': (1.0, 0.0), 'back': (-1.0, -1.2), 'all': (0.0, 0.0)}[half]

def glass(name, tones, strength=1.0):
    """What shines: almost white round the flame, deep at the rims."""
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; N = nt.nodes; L = nt.links.new
    white, mid, deep = (srgb(t) for t in tones)
    tc = N.new('ShaderNodeTexCoord'); mp = N.new('ShaderNodeMapping'); mp.vector_type = 'TEXTURE'; mp.inputs['Location'].default_value = (0.5, 0, GLOW_Z); mp.inputs['Scale'].default_value = (5.4, 1e4, 7.2); L(tc.outputs['Object'], mp.inputs['Vector'])
    ln = N.new('ShaderNodeVectorMath'); ln.operation = 'LENGTH'; L(mp.outputs[0], ln.inputs[0])
    g = N.new('ShaderNodeValToRGB'); L(ln.outputs['Value'], g.inputs['Fac']); e = g.color_ramp.elements
    e[0].position, e[0].color = 0.16, white; e[1].position, e[1].color = 0.98, deep; k = e.new(0.52); k.color = mid
    em = N.new('ShaderNodeEmission'); L(g.outputs[0], em.inputs['Color']); em.inputs['Strength'].default_value = strength
    gl = N.new('ShaderNodeBsdfGlossy'); gl.inputs['Roughness'].default_value = 0.15; add = N.new('ShaderNodeMixShader'); add.inputs[0].default_value = 0.10; L(em.outputs[0], add.inputs[1]); L(gl.outputs[0], add.inputs[2])
    cut(nt, add.outputs[0]); return m

# ---------------------------------------------------------------- shapes
def mesh(name, verts, faces, mat, uvs=None, smooth=True):
    me = bpy.data.meshes.new(name); me.from_pydata([tuple(map(float, v)) for v in verts], [], faces)
    if uvs is not None:
        lay = me.uv_layers.new(name='uv'); lay.data.foreach_set('uv', np.asarray(uvs, dtype=np.float32).ravel())
    if smooth: me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    me.materials.append(mat); me.update()
    ob = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(ob); return ob

def grid(name, P, mat, closed_u=False, closed_v=False, uv=None, smooth=True, inside=None):
    """A sheet of points P[i, j]; closed ways round share their first and last points. [inside] is a point or a sheet of points on the inner side."""
    nu, nv = P.shape[:2]; mu, mv = (nu - 1 if closed_u else nu), (nv - 1 if closed_v else nv)
    I, J = np.meshgrid(np.arange(nu - 1), np.arange(nv - 1), indexing='ij'); I, J = I.ravel(), J.ravel()
    corner = lambda i, j: (i % mu) * mv + (j % mv)
    q = [(I, J), (I + 1, J), (I + 1, J + 1), (I, J + 1)]
    n = np.cross(P[1:, :-1] - P[:-1, :-1], P[:-1, 1:] - P[:-1, :-1]); c = P[:-1, :-1]
    if inside is not None:
        ins = np.broadcast_to(np.asarray(inside, dtype=float), P.shape)[:-1, :-1]
        if (n * (c - ins)).sum() < 0: q = q[::-1]
    F = np.stack([corner(i, j) for i, j in q], 1)
    if uv is None: uv = np.stack(np.meshgrid(np.linspace(0, 1, nu), np.linspace(0, 1, nv), indexing='ij'), -1)
    U = np.stack([uv[i, j] for i, j in q], 1).reshape(-1, 2)
    return mesh(name, P[:mu, :mv].reshape(-1, 3), F.tolist(), mat, U, smooth)

def section(a, b, n, count):
    """An evenly walked rounded rectangle in (outward, up), its normals and the length walked."""
    t = np.linspace(0, 2 * math.pi, 4001); f = lambda c: np.sign(c) * np.abs(c) ** (2 / n)
    x, z = a * f(np.cos(t)), b * f(np.sin(t)); d = np.concatenate([[0], np.cumsum(np.hypot(np.diff(x), np.diff(z)))])
    w = np.linspace(0, d[-1], count + 1); x, z = np.interp(w, d, x), np.interp(w, d, z)
    nx, nz = np.abs(x / a) ** (n - 1) * np.sign(x) / a, np.abs(z / b) ** (n - 1) * np.sign(z) / b; k = np.hypot(nx, nz) + 1e-9
    return np.stack([x, z], 1), np.stack([nx / k, nz / k], 1), w

def smooth(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)

def around(name, mat, sec, at=None, length=None, off=None, step=0.5, count=64, lift=0.0, sink=1.0, soft=0.5):
    """Sweeps a section round the ring: all of it, or [length] units of it centred on the angle [at]. off(s, w, f) swells it."""
    pts, nrm, w = section(*sec, count); whole = at is None
    s = np.linspace(0, 2 * math.pi * R, int(2 * math.pi * R / step) + 1) if whole else np.linspace(-length / 2, length / 2, int(length / step) + 1)
    a = s / R + (0 if whole else math.radians(at))
    S, V = np.meshgrid(s, w, indexing='ij'); o = off(S, V, V / w[-1]) if off else np.zeros_like(S)
    if not whole: o = o * smooth(0, soft, length / 2 - np.abs(S)) - sink * (1 - smooth(0, soft, length / 2 - np.abs(S)))   # its ends run into what it is wrapped on
    r = R + pts[None, :, 0] + o * nrm[None, :, 0]; z = lift + pts[None, :, 1] + o * nrm[None, :, 1]; A = a[:, None]
    P = np.stack([r * np.cos(A), -r * np.sin(A), z * np.ones_like(A)], -1)
    mid = np.stack([R * np.cos(A) * np.ones_like(r), -R * np.sin(A) * np.ones_like(r), lift * np.ones_like(r)], -1)
    return grid(name, P, mat, closed_u=whole, closed_v=True, uv=np.stack([S, V], -1), inside=mid)

def place(ob, angle, out=0.0, up=0.0):
    """Stands a thing made round the origin (its front to -Y) on the ring at an angle, [out] from the middle of the section."""
    t = math.radians(angle); ob.rotation_euler = (0, 0, math.pi / 2 - t); ob.location = ((R + out) * math.cos(t), -(R + out) * math.sin(t), up); return ob

def lathe(name, prof, mat, sides=48, smooth_=True, turn=0.0):
    """Turns a profile [(radius, height)...] round the upright axis; few sides make it cut like a stone."""
    p = np.array(prof, float); a = np.linspace(0, 2 * math.pi, sides + 1) + turn
    P = np.stack([p[None, :, 0] * np.cos(a)[:, None], p[None, :, 0] * np.sin(a)[:, None], np.broadcast_to(p[None, :, 1], (sides + 1, len(p)))], -1)
    return grid(name, P, mat, closed_u=True, smooth=smooth_, inside=(0, 0, float((p[:, 1].min() + p[:, 1].max()) / 2)))

def round_prof(prof, r=0.25, n=4):
    """The same profile with its corners rounded off."""
    p = [np.array(q, float) for q in prof]; o = [p[0]]
    for i in range(1, len(p) - 1):
        a, b, c = p[i - 1], p[i], p[i + 1]; da, dc = np.linalg.norm(a - b), np.linalg.norm(c - b); k = min(r, da / 2.01, dc / 2.01)
        u, v = b + (a - b) / da * k, b + (c - b) / dc * k
        o += [(1 - t) ** 2 * u + 2 * t * (1 - t) * b + t * t * v for t in np.linspace(0, 1, n)]
    return o + [p[-1]]

def tube(name, path, radius, mat, closed=False, sides=14):
    """A wire along a path; [radius] may differ from point to point."""
    p = np.array(path, float); n = len(p); rad = np.broadcast_to(np.asarray(radius, float), (n,))
    tan = np.gradient(p, axis=0) if not closed else np.roll(p, -1, 0) - np.roll(p, 1, 0)
    tan /= np.linalg.norm(tan, axis=1)[:, None] + 1e-9
    up = np.array([0.0, 1.0, 0.0]) if np.abs(tan[:, 1]).max() < 0.95 else np.array([1.0, 0.0, 0.0]); v = up - tan[0] * (up @ tan[0]); rows, mids = [], []
    for i in range(n):
        v = v - tan[i] * (v @ tan[i]); v /= np.linalg.norm(v); u = np.cross(tan[i], v); a = np.linspace(0, 2 * math.pi, sides + 1)
        rows.append(p[i] + rad[i] * (np.cos(a)[:, None] * v + np.sin(a)[:, None] * u)); mids.append(np.broadcast_to(p[i], (sides + 1, 3)))
    if closed: rows.append(rows[0]); mids.append(mids[0])
    return grid(name, np.array(rows), mat, closed_u=closed, closed_v=True, inside=np.array(mids))

def slab(name, outline, thick, mat, bevel=0.2, front=0.0):
    """A flat shape cut out of a plate that faces -Y, with rounded edges."""
    n = len(outline); v = [(x, front, z) for x, z in outline] + [(x, front + thick, z) for x, z in outline]
    f = [tuple(range(n)), tuple(range(2 * n - 1, n - 1, -1))] + [(i, i + n, (i + 1) % n + n, (i + 1) % n) for i in range(n)]
    ob = mesh(name, v, f, mat, None, True); ob.data.update()
    import bmesh
    bm = bmesh.new(); bm.from_mesh(ob.data); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(ob.data); bm.free()
    b = ob.modifiers.new('round', 'BEVEL'); b.width = bevel; b.segments = 3; b.limit_method = 'ANGLE'; b.angle_limit = math.radians(40)
    ob.modifiers.new('n', 'WEIGHTED_NORMAL'); return ob

def jewel(name, w, h, d, mat):
    """A long cut stone, its table to -Y."""
    ring = lambda k, y: [(k * w / 2 * x, y, k * h / 2 * z) for x, z in ((0, 1), (0.8, 0.45), (0.8, -0.45), (0, -1), (-0.8, -0.45), (-0.8, 0.45))]
    v = ring(1.0, 0) + ring(0.55, -d); f = [(6 + i, 6 + (i + 1) % 6, (i + 1) % 6, i) for i in range(6)] + [tuple(range(11, 5, -1))]
    return mesh(name, v, f, mat, None, False)

# ---------------------------------------------------------------- the pictures on the pennants
def inside(poly, X, Z):
    c = np.zeros(X.shape, bool); n = len(poly)
    for i in range(n):
        (x0, z0), (x1, z1) = poly[i], poly[(i + 1) % n]
        if z0 == z1: continue
        c ^= ((z0 > Z) != (z1 > Z)) & (X < (x1 - x0) * (Z - z0) / (z1 - z0) + x0)
    return c
def off_line(X, Z, a, b):
    ax, az = a; bx, bz = b; k = np.clip(((X - ax) * (bx - ax) + (Z - az) * (bz - az)) / ((bx - ax) ** 2 + (bz - az) ** 2 + 1e-9), 0, 1)
    return np.hypot(X - ax - k * (bx - ax), Z - az - k * (bz - az))
def leaf(cx, cz, ang, ln, wd):
    t = np.linspace(0, 1, 16); side = wd / 2 * np.sin(np.pi * t ** 0.8); p = [(k * ln, s) for k, s in zip(t, side)] + [(k * ln, -s) for k, s in zip(t[-2:0:-1], side[-2:0:-1])]
    c, s = math.cos(ang), math.sin(ang); return [(cx + x * c - y * s, cz + x * s + y * c) for x, y in p]

FLAG_W, FLAG_L = 13.0, 14.2
CUT = {  # the cut of the pennant: half its width by how far down (in shares of its length), and how long it is from one side to the other
    'earth': (1.00, [(0, 1), (1, 0)], [(-1, 1), (1, 1)]),
    'space': (0.95, [(0, 1), (0.62, 0.78), (1, 0.30)], [(-1, 1), (1, 1)]),
    'moon': (0.86, [(0, 1), (0.5, 1)] + [(0.5 + 0.44 * math.sin(a), math.cos(a) ** 0.9) for a in np.linspace(0.1, math.pi / 2, 14)], [(-1, 0.94), (1, 0.94)]),
    'mars': (0.92, [(0, 1), (1, 0.86)], [(-1, 0.98), (0, 0.72), (1, 0.98)]),
    'storm': (0.95, [(0, 1), (0.6, 0.60), (1, 0.40)], [(-1, 0.90), (-0.15, 0.78), (1, 1.0)]),
    'frost': (0.86, [(0, 1), (0.55, 0.88), (1, 0)], [(-1, 1), (1, 1)])}
def spread(world, S, T):
    """Where the cloth lies flat: S from one side to the other (-1..1), T from the rod to the hem (0..1)."""
    half, wide, deep = CUT[world]; k = T * np.interp(S, *zip(*deep)); return S * FLAG_W / 2 * half * np.interp(k, *zip(*wide)), -k * FLAG_L
def outline(world):
    one = np.linspace(0, 1, 24); x, z = spread(world, np.concatenate([-np.ones(24), 2 * one - 1, np.ones(24)]), np.concatenate([one, np.ones(24), one[::-1]])); return list(zip(x, z))

def cloth_picture(world):
    k = 48; w, h = int(FLAG_W * k), int((FLAG_L + 0.6) * k); ss = 1
    X, Z = np.meshgrid((np.arange(w) + 0.5) / k - FLAG_W / 2, -(np.arange(h) + 0.5) / k)
    base, trim, mark = (np.array(srgb(c)[:3]) for c in W[world]['cloth']); img = np.broadcast_to(base, (h, w, 3)).copy()
    def paint(mask, c): img[mask] = c
    o = outline(world); d = np.min([off_line(X, Z, o[i], o[(i + 1) % len(o)]) for i in range(len(o) - 1)], axis=0)   # the hem, but not along the rod
    paint(d < 0.85, trim)
    if world == 'earth':
        for a, n in ((90, 4.6), (32, 3.7), (148, 3.7)): paint(inside(leaf(0, -6.3, math.radians(a), n, 1.9), X, Z), mark)
        paint(off_line(X, Z, (0, -6.2), (0, -7.9)) < 0.33, mark)
    if world == 'space':   # the planet and what goes round it
        ox, oz = X * 0.90 + (Z + 5.8) * 0.44, (Z + 5.8) * 0.90 - X * 0.44; e = np.hypot(ox / 4.7, oz / 1.75)
        paint((np.abs(e - 1) < 0.15) & ~((np.hypot(X, Z + 5.8) < 2.75) & (oz > 0)), mark); paint(np.hypot(X, Z + 5.8) < 2.1, mark); paint(np.hypot(X - 3.75, Z + 3.5) < 0.95, mark)
    if world == 'moon':
        paint((np.hypot(X, Z + 6.0) < 3.4) & (np.hypot(X - 1.5, Z + 5.1) > 2.9), mark); paint(np.hypot(X - 1.7, Z + 4.9) < 0.75, mark)
    if world == 'mars':
        paint(np.hypot(X - 2.3, Z + 3.1) < 1.25, mark); paint(inside([(-4.6, -9.0), (-1.9, -4.0), (-0.9, -4.0), (0.5, -6.6), (1.5, -5.7), (2.4, -5.7), (4.6, -9.0)], X, Z), mark)
    if world == 'storm':
        r, a = np.hypot(X, (Z + 5.0) * 1.12), np.arctan2(Z + 5.0, X)
        paint((np.abs((a - 1.9 * r + 0.4) % math.pi - math.pi / 2) < 0.80) & (r < 3.7) & (r > 0.8), mark); paint(r < 1.15, mark)
    if world == 'frost':
        for i in range(6):
            a = math.radians(90 + 60 * i); c, s = math.cos(a), math.sin(a); paint(off_line(X, Z, (0, -5.8), (3.7 * c, -5.8 + 3.7 * s)) < 0.38, mark)
            for t in (-1, 1): e = a + t * 0.9; paint(off_line(X, Z, (2.0 * c, -5.8 + 2.0 * s), (2.0 * c + 1.5 * math.cos(e), -5.8 + 2.0 * s + 1.5 * math.sin(e))) < 0.32, mark)
    px = np.ones((h, w, 4), np.float32); px[..., :3] = img[::-1]
    im = bpy.data.images.new('cloth', w, h, float_buffer=True); im.colorspace_settings.name = 'Linear Rec.709'; im.pixels.foreach_set(px.ravel()); im.update(); return im

def inlay_picture():
    """Long leaves of green let into the ring's painted wood, one in every panel, outside and inside. Red: the leaf; green: the line round it."""
    k = 8; round_ = 2 * math.pi * R; per = section(*CORE, 8)[2][-1]; w, h = int(round_ * k), int(per * k)
    S, V = np.meshgrid((np.arange(w) + 0.5) / k, (np.arange(h) + 0.5) / k); m = np.zeros((h, w, 4), np.float32); m[..., 3] = 1
    for q in range(8):
        for at, half, up in ((16.0, 8.6, 1.55), (38.4, 5.2, 1.35)):
            c = (q // 2) * round_ / 4 + (at if q % 2 == 0 else -at)
            for v in (0, per / 2, per):
                x = np.abs((S - c + round_ / 2) % round_ - round_ / 2) / half; e = up * np.clip(1 - x ** 1.7, 0, 1) - np.abs(V - v); m[..., 0] = np.maximum(m[..., 0], (e > 0) & (x < 1)); m[..., 1] = np.maximum(m[..., 1], (e > -0.42) & (x < 1.06))
    im = bpy.data.images.new('inlay', w, h); im.colorspace_settings.name = 'Non-Color'; im.pixels.foreach_set(m.ravel()); im.update(); return im, (1 / round_, 1 / per), ('3F7D50', '8DBB7C')

def bands_picture():
    k = 8; round_ = 2 * math.pi * R; per = section(*CORE, 8)[2][-1]; w, h = int(round_ * k), int(per * k)
    S, V = np.meshgrid((np.arange(w) + 0.5) / w * 2 * math.pi, (np.arange(h) + 0.5) / h * 2 * math.pi)
    p = 3 * V + 1.5 * np.sin(17 * S + 0.6 * np.sin(V)) + 1.0 * np.sin(29 * S + V + 1.3) + 0.55 * np.sin(47 * S - 2 * V + 0.4) + 0.3 * np.sin(83 * S + V)
    f = 0.5 + 0.5 * np.sin(p) * (0.80 + 0.20 * np.sin(11 * S + 2 * V + 2.0)); f += 0.16 * np.sin(3 * p + 5 * np.sin(13 * S)); m = np.ones((h, w, 4), np.float32); m[..., :3] = np.clip(f, 0, 1)[..., None]
    im = bpy.data.images.new('bands', w, h); im.colorspace_settings.name = 'Non-Color'; im.pixels.foreach_set(m.ravel()); im.update(); return im, (1 / round_, 1 / per)

# ---------------------------------------------------------------- the pieces
def kit(world):
    w = W[world]; ice = 0.9 if world == 'frost' else 0.0
    k = dict(metal=material('metal', w['metal'], 0.72 if world != 'moon' else 0.5, 0.26, 0.3, 0.22, contrast=0.8, bump=0.10, bump_scale=0.9, edge=0.75, dirt=0.85, snow=ice * 0.55))
    k['core'] = {
        'earth': lambda: material('core', w['core'], 0, 0.5, 0.25, 0.5, (0.10, 1.4, 1), True, 0.95, 0.12, 1.2, inlay=inlay_picture()),                       # painted wood, the grain along it
        'space': lambda: material('core', w['core'], 0, 0.38, 0.5, 0.16, contrast=0.5, bump=0.06, bump_scale=0.8, edge=0.6, dirt=0.7),    # enamelled plates, like the station's hull
        'moon': lambda: material('core', w['core'], 0, 0.85, 0, 0.22, contrast=1.0, bump=0.25, bump_scale=0.8),                        # moon rock
        'mars': lambda: material('core', w['core'], 0, 0.8, 0, 0.20, contrast=1.1, bump=0.55, bump_scale=0.7, cracks=0.16),            # red rock with cracks
        'storm': lambda: material('core', w['core'], 0, 0.28, 0.6, 0.42, (0.2, 0.75, 1), True, marble=bands_picture(), edge=0.3),                # polished, banded like Jupiter
        'frost': lambda: material('core', w['core'], 0, 0.45, 0.3, 0.25, contrast=1.0, bump=0.25, bump_scale=1.0, snow=ice),
    }[world]()
    k['wrap'] = material('wrap', w['wrap'], 0, 0.75 if world != 'mars' else 0.5, 0.0, 0.35, contrast=0.8, bump=0.15, bump_scale=2.2, edge=0.6, dirt=0.9, sheen=0.25, snow=ice * 0.8)
    k['rope'] = material('rope', w['rope'], 0, 0.8, 0.0, 0.5, contrast=0.6, edge=0.4, dirt=1.0, snow=ice * 0.6)
    k['gem'] = material('gem', w['gem'], 0, 0.08, 1.0, 0.45, contrast=1.0, edge=0, dirt=0, glow=0.5)
    if world == 'frost': k['ice'] = material('ice', ('6FB8DC', 'BFE8F8', 'FFFFFF'), 0, 0.12, 0.6, 0.5, contrast=0.9, edge=0.5, dirt=0.3, glow=0.18)
    return k

def finial(world, k, angle):
    """What stands on the ring at its four corners, and tells the worlds apart from far off."""
    up = COLLAR[1] + 0.5
    if world == 'earth':
        for a, n in ((90, 5.0), (35, 4.2), (145, 4.2)): place(slab('leaf', leaf(0, 0, math.radians(a), n, 2.0), 0.8, k['metal'], 0.22, -0.4), angle, 0, up)
    if world == 'space':
        # a tin satellite, its aerials swept to both sides
        place(lathe('ball', [(0.7, -0.6), (0.6, 1.0)] + [(1.75 * math.cos(t), 2.5 + 1.75 * math.sin(t)) for t in np.linspace(-1.2, math.pi / 2, 14)], k['metal'], 24), angle, 0, up)
        for sgn in (-1, 1):
            for drop in (0.0, 1.0): place(tube('aerial', [(sgn * 1.2, 0, 2.7 - drop), (sgn * 3.3, 0, 1.75 - drop * 1.05)], np.array([0.34, 0.24]), k['metal']), angle, 0, up)
    if world == 'moon':
        tilt = lambda x, z: (x * math.cos(0.75) + (z - 2.9) * math.sin(0.75), 2.9 - x * math.sin(0.75) + (z - 2.9) * math.cos(0.75))
        o = [tilt(2.5 * math.cos(t), 2.9 + 2.5 * math.sin(t)) for t in np.linspace(math.radians(133), math.radians(407), 26)]; i = [tilt(2.0 * math.cos(t), 3.65 + 2.0 * math.sin(t)) for t in np.linspace(math.radians(392), math.radians(148), 24)]
        place(slab('crescent', o + i, 0.9, k['metal'], 0.2, -0.45), angle, 0, up); place(lathe('foot', [(1.3, -0.6), (1.2, 0.2), (0.4, 0.75), (0, 0.8)], k['metal'], 20), angle, 0, up)
    if world == 'mars':
        # the planet and its two moons
        for x, q, h in ((0, 1.75, 2.3), (-2.9, 0.95, 1.2), (2.7, 0.7, 1.7)):
            ob = place(lathe('orb', [(0.9, -0.6), (0.5, h - q + 0.05)] + [(q * math.cos(t), h + q * math.sin(t)) for t in np.linspace(-1.2, math.pi / 2, 14)], k['metal'], 24), angle, 0, up); t = math.radians(angle); ob.location.x += x * math.sin(t); ob.location.y += x * math.cos(t)
    if world == 'storm':
        for sgn in (-1, 1):
            t = np.linspace(0, 1, 60); a = t * 1.5 * 2 * math.pi; r = 1.75 * (1 - 0.72 * t)
            p = [(sgn * (1.75 - rr * math.cos(aa)), 0, 1.7 + rr * math.sin(aa)) for rr, aa in zip(r, a)]; p = [(sgn * 0.0, 0, -0.6)] + p
            place(tube('curl', p, np.linspace(0.62, 0.34, len(p)), k['metal']), angle, 0, up)
    if world == 'frost':
        for x, h, w_, lean in ((0, 5.0, 1.15, 0), (-1.9, 3.3, 0.95, -0.28), (1.9, 3.6, 0.95, 0.28)):
            ob = place(lathe('crystal', [(w_ * .75, -0.6), (w_, h * .62), (0, h)], k['ice'], 6, False), angle, 0, up); t = math.radians(angle); ob.location.x += x * math.sin(t); ob.location.y += x * math.cos(t); ob.rotation_euler[1] = lean

def ring(world, k):
    rnd = np.random.default_rng(11)
    # the body
    core_off = None
    if world == 'moon':   # craters
        per = section(*CORE, 8)[2][-1]; cs = [(rnd.uniform(0, 2 * math.pi * R), rnd.uniform(0, per), rnd.choice([0.8, 1.1, 1.5, 2.1, 2.6])) for _ in range(135)]
        def core_off(S, V, F):
            o = np.zeros_like(S)
            for s, v, r in cs:
                d = np.hypot(np.minimum(np.abs(S - s), 2 * math.pi * R - np.abs(S - s)), np.minimum(np.abs(V - v), per - np.abs(V - v))) / r; near = d < 1.6
                o[near] += (np.where(d < 1, -0.42 * (1 - d ** 2), 0) + 0.12 * np.exp(-((d - 1.05) / 0.22) ** 2))[near] * min(1, r / 1.2)
            return o
    if world == 'mars':   # hewn: broad uneven faces
        def core_off(S, V, F):
            a = S / R; f = np.vectorize(lambda x, y, z: mnoise.noise(Vector((x, y, z)))); return 0.55 * f(np.cos(a) * 14, np.sin(a) * 14, F * 5) + 0.25 * f(np.cos(a) * 40, np.sin(a) * 40, F * 12)
    if world == 'frost': core_off = lambda S, V, F: 0.35 + 0.18 * np.sin(S * 0.9) * np.sin(S * 0.37)
    around('core', k['core'], CORE, off=core_off, step=0.3 if world in ('moon', 'mars') else 0.6, count=96)
    for z in (-3.45, 3.45): around('rail', k['metal'], (2.5, 0.85, 2.6), lift=z, step=0.8, count=36)
    # four wraps of cloth, each lashed with rope at both ends
    pitch = 3.1; ln = 21.0
    lap = lambda S, V, F: 0.55 * (((S / pitch + F) % 1.0) ** 1.4) * smooth(0, 0.12, (S / pitch + F) % 1.0) * smooth(1.0, 0.86, (S / pitch + F) % 1.0) + 0.05
    rp = 1.45
    def cord(S, V, F): p = (S / rp + F) % 1.0; return 0.35 + 0.72 * np.sqrt(np.clip(1 - (2 * p - 1) ** 2, 0, 1)) + 0.10 * np.sin(2 * math.pi * (V / 1.5 + p * 0.9))
    for at in (45, 135, 225, 315):
        around('wrap', k['wrap'], WRAP, at, ln, lap, 0.11, 72)
        for e in (-1, 1): around('rope', k['rope'], WRAP, at + e * math.degrees((ln / 2 - 0.2) / R), rp * 4, cord, 0.07, 220, soft=0.35)
    # collars, with a rivet outside and inside
    lip = lambda half: (lambda S, V, F: 0.32 * smooth(half - 0.95, half - 0.7, np.abs(S)))
    for at in np.arange(22.5, 360, 45):
        around('collar', k['metal'], COLLAR, at, 4.4, lip(2.2), 0.08, 72, soft=0.35, sink=1.6)
        for o in (-1, 1):
            t = np.linspace(0, math.pi / 2, 7); place(lathe('rivet', [(0.85 * math.cos(x), 0.55 * math.sin(x)) for x in t], k['metal'], 20), at, 0).rotation_euler = (o * math.pi / 2, 0, math.pi / 2 - math.radians(at))
            ob = bpy.context.scene.collection.objects[-1]; q = math.radians(at); ob.location = ((R + o * 3.15) * math.cos(q), -(R + o * 3.15) * math.sin(q), 0)
    # the four corners: a broad plate with a stone, and the world's sign on top
    for at in (0, 90, 180, 270):
        around('plate', k['metal'], (3.5, 4.85, 2.5), at, 10.4, lambda S, V, F: 0.12 + 0.36 * smooth(4.0, 4.35, np.abs(S)), 0.12, 72, soft=0.4, sink=1.8)
        n = len(bpy.context.scene.collection.objects); finial(world, k, at)
        if at in (0, 180):   # at the two ends the sign is turned to be read from the front
            for ob in list(bpy.context.scene.collection.objects)[n:]:
                c = ob.location.copy(); q = math.radians(at); x0 = R * math.cos(q); ob.location = (x0 - (c.y) * (1 if at == 0 else -1), 0, c.z); ob.rotation_euler[2] = 0.0
            continue
        for o in (-1, 1):
            bez = jewel('bezel', 5.0, 7.6, 0.55, k['metal']); st = jewel('stone', 3.7, 6.0, 1.25, k['gem'])
            for ob, d in ((bez, 3.3), (st, 3.6)): place(ob, at, o * d); ob.rotation_euler[2] += 0 if o > 0 else math.pi
    # the eye the lantern hangs from
    a = np.linspace(0, 2 * math.pi, 40, endpoint=False); place(tube('eye', [(0.0, 1.3 * math.cos(t), 1.5 * math.sin(t)) for t in a], 0.42, k['metal'], True), 90, 0.6, -5.4)
    if world == 'frost':   # icicles, and a crust of snow along the top
        nz = np.vectorize(lambda x, y, z: mnoise.noise(Vector((x, y, z)))); snow = material('snow', ('A9CFE6', 'EAF6FD', 'FFFFFF'), 0, 0.7, 0, 0.5, contrast=0.4, bump=0.2, edge=0.2, dirt=0.5)
        crust = lambda S, V, F: -0.42 + 0.85 * smooth(-0.30, 0.22, nz(np.cos(S / R) * 7, np.sin(S / R) * 7, 3 + 0.2 * np.sin(V))) + 0.22 * nz(np.cos(S / R) * 30, np.sin(S / R) * 30, np.sin(V * 0.6))
        around('snow', snow, (2.45, 0.66, 2.2), lift=3.85, off=crust, step=0.45, count=40)
        for i in range(58):
            at = rnd.uniform(0, 360)
            if abs((at + 45) % 90 - 45) < 5: continue
            h = rnd.uniform(1.8, 6.0) * (1 if i % 3 else 0.6); w_ = 0.42 + 0.09 * h
            place(lathe('icicle', [(w_ * 1.5, 0.6), (w_, -0.1), (w_ * .62, -h * .45), (w_ * .3, -h * .8), (0, -h)], k['ice'], 10), at, rnd.uniform(-1.4, 1.8), -4.1)

def flag(world, k):
    """One pennant round the origin, which is its anchor: the outer face to -Y. Returns its parts."""
    n0 = len(bpy.context.scene.collection.objects)
    # the clip: two prongs that hold the lower rail, outside and inside
    zb, d = -5.9 - FLAG_TOP, 3.25
    p = [(0, -d, -1.5)] + [(0, -d, z) for z in np.linspace(-1.9, zb + 1.2, 5)] + [(0, -d * math.cos(t), zb + 1.2 - 1.2 * math.sin(t)) for t in np.linspace(0.2, math.pi - 0.2, 14)] + [(0, d, z) for z in np.linspace(zb + 1.2, -1.9, 5)] + [(0, d, -1.5)]
    tube('clip', p, 0.62, k['metal'])
    for s in (-1, 1): lathe('knob', [(0.85 * math.cos(t), 0.85 * math.sin(t)) for t in np.linspace(-math.pi / 2, math.pi / 2, 13)], k['metal'], 18).location = (0, s * d, -1.75)
    zr = zb - 0.55                          # the rod the cloth is sewn round
    half = FLAG_W / 2 * CUT[world][0]
    tube('rod', [(x, 0, zr) for x in np.linspace(-half - 0.9, half + 0.9, 9)], 0.42, k['metal'])
    for s in (-1, 1): lathe('end', [(0.75 * math.cos(t), 0.75 * math.sin(t)) for t in np.linspace(-math.pi / 2, math.pi / 2, 11)], k['metal'], 16).location = (s * (half + 0.9), 0, zr)
    # the cloth
    S, T = np.meshgrid(np.linspace(-1, 1, 73), np.linspace(0, 1, 57), indexing='ij'); x, z = spread(world, S, T); t = -z / FLAG_L; f = x / half
    y = 1.25 * np.sin(3.7 * f + 0.4 + 1.7 * t) * (0.35 + 0.65 * t) * smooth(0, 0.25, t) + 1.5 * t * t * np.cos(1.6 * f)   # it curls, more towards its end
    P = np.stack([x + 0.9 * t * t * (1 - 0.3 * f), -y, zr + 0.5 + z * (1 - 0.04 * t)], -1); UV = np.stack([x / FLAG_W + 0.5, 1 + z / (FLAG_L + 0.6)], -1)
    mat = material('cloth', W[world]['metal'], 0, 0.85, 0, 0.3, picture=cloth_picture(world), edge=0, dirt=0.35, through=0.22, sheen=0.2, bump=0.05, bump_scale=2.0)
    c = grid('cloth', P, mat, uv=UV); m = c.modifiers.new('thick', 'SOLIDIFY'); m.thickness = 0.42; m.offset = 0
    tube('sleeve', [(x, 0, zr) for x in np.linspace(-half, half, 21)], 0.72, material('sleeve', [W[world]['cloth'][1]] * 3, 0, 0.85, dirt=0.4, edge=0, contrast=0.3))
    return list(bpy.context.scene.collection.objects)[n0:]

def lamp(world, k):
    """The lantern, hung from the origin."""
    w = W[world]; g = glass('glass', w['lamp'], 1.0); M = k['metal']
    a = np.linspace(0, 2 * math.pi, 40, endpoint=False)
    link = lambda z, flat: tube('link', [((0.95 if not flat else 0.0) * math.cos(t), (0.95 if flat else 0.0) * math.cos(t), z + 1.45 * math.sin(t)) for t in a], 0.42, M, True)
    link(-2.4, False); link(-4.5, True)
    lathe('hook', round_prof([(0, -5.2), (0.8, -5.3), (0.9, -6.4), (0.5, -6.9), (0.5, -7.4)], 0.2), M, 24)
    ribs, top, bot = 6, -10.4, -20.4
    if world == 'moon':        # a small moon in a cradle
        r = 5.0; c = -15.2; lathe('glass', [(r * math.cos(t), c + r * math.sin(t)) for t in np.linspace(-math.pi / 2, math.pi / 2, 40)], g)
        lathe('cap', round_prof([(0, -7.0), (1.0, -7.2), (1.3, -8.6), (3.6, -10.0), (4.3, -11.0), (4.2, -11.7), (3.2, -11.6)], 0.3), M)
        lathe('foot', round_prof([(3.2, -18.9), (4.1, -19.0), (4.1, -19.7), (2.6, -20.9), (1.0, -21.4), (0.7, -22.6), (0, -23.4)], 0.3), M)
        for i in range(ribs): t = i * 2 * math.pi / ribs + 0.26; tube('rib', [((r + 0.35) * math.cos(e) * math.cos(t), (r + 0.35) * math.cos(e) * math.sin(t), c + (r + 0.35) * math.sin(e)) for e in np.linspace(-0.85, 0.85, 20)], 0.40, M)
        return
    prof = {  # the glass: radius by height
        'earth': [(3.4, bot), (4.6, bot + 6.4), (4.2, top)], 'mars': [(4.9, bot + 0.6), (4.9, bot + 5.6), (3.6, top)], 'space': [(4.0, bot), (4.5, bot + 2.4), (4.5, bot + 7.6), (4.0, top)],
        'storm': [(2.6, bot - 0.2), (4.9, bot + 3.2), (4.9, bot + 5.0), (3.0, top)], 'frost': [(2.8, bot), (4.9, bot + 5.6), (3.9, top)]}[world]
    sides = {'earth': 6, 'space': 36, 'mars': 4, 'storm': 36, 'frost': 6}[world]; turn = {4: math.radians(28), 6: math.radians(12)}.get(sides, 0.0); pr = round_prof(prof, 2.2, 8) if world in ('storm', 'space') else prof
    lathe('glass', pr, g, sides, world in ('storm', 'space'), turn)
    ribs = 6 if sides == 36 else sides
    for i in range(ribs): t = i * 2 * math.pi / ribs + turn; tube('rib', [((q + 0.1) * math.cos(t), (q + 0.1) * math.sin(t), z) for q, z in pr], 0.46, M)
    r1, r0 = prof[-1][0], prof[0][0]; rs = sides if sides != 36 else 48; sm = sides == 36
    roof = {'earth': [(r1 - .6, top - .2), (r1 + 1.7, top - .3), (r1 + 1.7, top + .5), (r1 - .4, top + 2.0), (1.1, top + 3.1), (.9, top + 3.8), (0, top + 4.0)],
            'mars': [(r1 - .6, top - .3), (r1 + 2.2, top - .5), (r1 + 2.2, top + .4), (1.2, top + 3.0), (1.0, top + 3.8), (0, top + 4.0)],
            'space': [(r1 - .6, top - .3), (r1 + .9, top - .3), (r1 + .9, top + .7), (r1 - 1.0, top + 2.2), (1.2, top + 2.7), (.8, top + 3.8), (0, top + 4.0)],
            'storm': [(r1 - .6, top - .3), (r1 + 1.5, top - .4), (r1 + 1.6, top + .3), (1.9, top + 1.5), (1.0, top + 3.2), (.8, top + 3.8), (0, top + 4.0)],
            'frost': [(r1 - .6, top - .2), (r1 + 1.5, top - .3), (r1 + 1.5, top + .6), (r1 - .8, top + 2.2), (1.0, top + 3.2), (0, top + 4.0)]}[world]
    foot = [(r0 - .6, bot + .4), (r0 + 1.0, bot + .3), (r0 + 1.0, bot - .5), (1.3, bot - 1.5), (.8, bot - 1.9), (1.0, bot - 2.6), (0.55, bot - 3.6), (0, bot - 4.0)]
    lathe('roof', round_prof(roof, 0.3) if sm else roof, M, rs, sm, turn); lathe('foot', round_prof(foot, 0.3) if sm else foot, M, rs, sm, turn)
    if world == 'frost':
        for i in range(6): t = i * math.pi / 3 + turn; ob = lathe('icicle', [(0.55, 0.4), (0.38, -0.3), (0.2, -1.6), (0, -2.7 + 0.5 * (i % 2))], k['ice'], 8); ob.location = ((r1 + 1.0) * math.cos(t), (r1 + 1.0) * math.sin(t), top - 0.4)

# ---------------------------------------------------------------- pictures
def shoot(s, path): s.render.filepath = path; bpy.ops.render.render(write_still=True)
def read(path):
    im = bpy.data.images.load(path); im.colorspace_settings.name = 'Non-Color'; w, h = im.size
    a = np.empty(w * h * 4, np.float32); im.pixels.foreach_get(a); bpy.data.images.remove(im); return np.round(a.reshape(h, w, 4)[::-1] * 255).astype(np.uint8)
def write(path, a):
    h, w = a.shape[:2]; chunk = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    with open(path, 'wb') as f: f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>2I5B', w, h, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(b''.join(b'\0' + r.tobytes() for r in a), 9)) + chunk(b'IEND', b''))

for world in WORLDS:
    if 'ring' in PIECES:
        CUTS.clear(); s = stage(world); ring(world, kit(world)); camera(s, RING_W, RING_H, 0, (RING_CY - RING_H / 2) / PX)
        for half in ('back', 'front'): see(half); shoot(s, f'{OUT}/hoop_{world}_{half}.png')
        # where the far half ends, under the near one, one would look into its hollow inside: its cut face takes the near half's picture
        far, near = (read(f'{OUT}/hoop_{world}_{half}.png').copy() for half in ('back', 'front')); X, Y = np.meshgrid((np.arange(RING_W) + 0.5 - RING_W / 2) / PX, (np.arange(RING_H) + 0.5 - RING_CY) / PX)
        face = (np.abs((np.abs(X) - R) / 4.15) ** 2.5 + np.abs((Y - 1.2 * SE) / 5.5) ** 2.5 < 1) & (near[..., 3] > 0) & (near[..., 3] >= far[..., 3]); far[face] = near[face]; write(f'{OUT}/hoop_{world}_back.png', far)
    if 'flag' in PIECES:
        CUTS.clear(); s = stage(world); k = kit(world); parts = flag(world, k); stride = 2 * FLAG
        # all the steps side by side: the light is the same everywhere. A piece of the ring hides what is behind it.
        for i in range(STEPS):
            t = 2 * math.pi * i / STEPS; x = ((i + 0.5) * stride - STEPS * stride / 2) / PX; turn = bpy.data.objects.new('turn', None); s.collection.objects.link(turn); turn.location = (x, 0, 0); turn.rotation_euler = (0, 0, math.pi / 2 - t)
            for p in parts:
                q = p.copy(); s.collection.objects.link(q); q.parent = turn
            # the ring here, a hair smaller than it is drawn, so that the clip still covers its edge
            a = np.linspace(-0.13, 0.13, 25); pr = section(2.55, 4.0, 4.5, 40)[0]; P = np.stack([np.stack([(R + pr[:, 0]) * math.sin(b), R - (R + pr[:, 0]) * math.cos(b), pr[:, 1] - FLAG_TOP], 1) for b in a])
            h = grid('ring', P, k['core'], closed_v=True); h.parent = turn; h.is_holdout = True; h.visible_shadow = h.visible_diffuse = h.visible_glossy = False
        for p in parts: s.collection.objects.unlink(p)
        camera(s, STEPS * stride, FLAG, 0, -FLAG / 2 / PX); sheet = f'{OUT}/hoop_{world}_flags.tmp.png'; shoot(s, sheet)
        row = read(sheet); os.remove(sheet)
        for i in range(STEPS): x = i * stride + (stride - FLAG) // 2; write(f'{OUT}/hoop_{world}_flag_{i:02d}.png', row[:, x:x + FLAG])
    if 'lamp' in PIECES:
        CUTS.clear(); s = stage(world); lamp(world, kit(world)); camera(s, LAMP_W, LAMP_H, 0, -LAMP_H / 2 / PX); shoot(s, f'{OUT}/hoop_{world}_lamp.png')

# where everything goes, in pixels of the ring's picture
lamp_y = RING_CY + ((R + 0.6) * SE - (-5.4 - 1.5) * CE) * PX - 1.35 * PX
json.dump({w: dict(ring=dict(size=[RING_W, RING_H], centre=[0.5, round(RING_CY / RING_H, 5)], pixelsPerUnit=PX),
                   pennants=dict(centre=[0.5, round((RING_CY - FLAG_TOP * CE * PX) / RING_H, 5)], halfWidth=round(R * PX, 2), halfHeight=round(R * SE * PX, 2), steps=STEPS, cell=[FLAG, FLAG], anchor=[0.5, 0.0]),
                   lamp=dict(cell=[LAMP_W, LAMP_H], anchor=[0.5, 0.0], hangsAt=[0.5, round(lamp_y / RING_H, 5)], glowCentre=[0.5, 0.56], glow='#' + W[w]['lamp'][1]))
           for w in ALL}, open(f'{OUT}/hoop_notes.json', 'w'), indent=1)
