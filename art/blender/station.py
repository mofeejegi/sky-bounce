# The space station of Low Orbit, in the parts that go by her, and the keepsake found there: cream hull, brass bands, warm windows,
# in the manner of the trampolines.
#   Blender --background --factory-startup --python art/blender/station.py -- <out folder> <wheel,cabin,wing,truss,keepsake|all> [samples]
import bpy, sys, math
import numpy as np
from mathutils import Vector, Matrix

args = sys.argv[sys.argv.index('--') + 1:]
OUT = args[0]; WHAT = ['wheel', 'cabin', 'wing', 'truss', 'keepsake'] if args[1] == 'all' else args[1].split(',')
SAMPLES = int(args[2]) if len(args) > 2 else 96
tau = 2 * math.pi

def srgb(h, a=1.0):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (a,)

# ---------------------------------------------------------------- the stage
def stage(w, h, eye, at, lens=70, earth=1.0):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    def sun(frm, strength, angle, colour):
        l = bpy.data.lights.new('l', 'SUN'); l.energy = strength; l.angle = math.radians(angle); l.color = srgb(colour)[:3]
        o = bpy.data.objects.new('l', l); s.collection.objects.link(o); o.rotation_euler = Vector(frm).to_track_quat('Z', 'Y').to_euler()
    sun((0.72, -0.50, 0.55), 4.4, 6, 'FFE2B4')          # the sun: upper right, a little in front
    sun((0.2, 0.9, 0.35), 1.3, 20, 'FFC98A')            # a warm edge from behind
    sun((-0.5, -0.35, -0.9), 1.15 * earth, 80, '4F97E8')        # the light of the Earth, from below
    wd = bpy.data.worlds.new('w'); s.world = wd; wd.use_nodes = True; nt = wd.node_tree; L = nt.links.new
    tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ'); rng = nt.nodes.new('ShaderNodeMapRange'); rng.inputs['From Min'].default_value = -1.0
    L(tex.outputs['Generated'], sep.inputs[0]); L(sep.outputs['Z'], rng.inputs['Value'])
    def dome(stops, strength):
        g = nt.nodes.new('ShaderNodeValToRGB'); L(rng.outputs['Result'], g.inputs['Fac']); e = g.color_ramp.elements
        e[0].position, e[0].color = stops[0][0], srgb(stops[0][1]); e[1].position, e[1].color = stops[-1][0], srgb(stops[-1][1])
        for p, c in stops[1:-1]: k = e.new(p); k.color = srgb(c)
        b = nt.nodes.new('ShaderNodeBackground'); L(g.outputs['Color'], b.inputs['Color']); b.inputs['Strength'].default_value = strength; return b
    soft = dome([(0.0, '3E6EB0'), (0.45, '4A5C92'), (0.6, '3A4070'), (1.0, '2C3160')], 0.55)
    shine = dome([(0.0, '1C3E78'), (0.36, '4E9CE6'), (0.44, 'C8E8FF'), (0.48, '2A3C70'), (0.62, '8A6A58'), (0.74, 'FFE9C4'), (0.84, '6A5A70'), (1.0, '20244C')], 0.95)   # what metal mirrors: the Earth below, its bright edge, the sun
    lp = nt.nodes.new('ShaderNodeLightPath'); mx = nt.nodes.new('ShaderNodeMixShader')
    L(lp.outputs['Is Glossy Ray'], mx.inputs[0]); L(soft.outputs[0], mx.inputs[1]); L(shine.outputs[0], mx.inputs[2]); L(mx.outputs[0], nt.nodes['World Output'].inputs['Surface'])
    cam = bpy.data.cameras.new('cam'); cam.lens = lens; cam.clip_end = 5000; o = bpy.data.objects.new('cam', cam); s.collection.objects.link(o); s.camera = o
    o.location = eye; o.rotation_euler = (Vector(at) - Vector(eye)).to_track_quat('-Z', 'Y').to_euler()
    s.render.resolution_x, s.render.resolution_y = w, h; s.render.engine = 'CYCLES'; c = s.cycles
    c.samples = SAMPLES; c.use_denoising = True; c.seed = 7; c.max_bounces = 6; c.transparent_max_bounces = 16; c.pixel_filter_type = 'BLACKMAN_HARRIS'; c.filter_width = 1.4
    try:
        pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
        for d in pr.devices: d.use = True
        c.device = 'GPU'
    except Exception as x: print('no graphics card:', x)
    s.render.film_transparent = True; s.render.image_settings.file_format = 'PNG'; s.render.image_settings.color_mode = 'RGBA'; s.view_settings.view_transform = 'Standard'
    MATS.clear()
def shoot(name): bpy.context.scene.render.filepath = f'{OUT}/{name}.png'; bpy.ops.render.render(write_still=True); print('ok', name)

# ---------------------------------------------------------------- materials
MATS = {}
TONES = dict(hull=('9C8C80', 'E9DFC8', 'FFFBEE'), brass=('7A4414', 'D8963A', 'FFE39A'), teal=('123F44', '2C7476', '7CC4B8'), navy=('10193C', '26386E', '5C78B4'), red=('7A2618', 'C8502E', 'F2A070'),
             steel=('4A5064', '9AA4B4', 'EDF2F6'), foil=('8A4E12', 'E8A53A', 'FFEFB0'), dark=('14161F', '2A2F40', '4E5870'), white=('B4B8C4', 'F2F0EA', 'FFFFFF'))
def paint(kind, metallic=0.0, rough=0.5, scale=0.5, dirt=0.8, edge=0.5, coat=0.0):
    if kind in MATS: return MATS[kind]
    m = bpy.data.materials.new(kind); m.use_nodes = True; nt = m.node_tree; L = nt.links.new; b = nt.nodes['Principled BSDF']; dark, mid, light = (srgb(t) for t in TONES[kind])
    def mix(f, a, c, mode='MIX'):
        n = nt.nodes.new('ShaderNodeMix'); n.data_type = 'RGBA'; n.blend_type = mode
        for sock, v in ((n.inputs[0], f), (n.inputs[6], a), (n.inputs[7], c)):
            if isinstance(v, (int, float, tuple)): sock.default_value = v
            else: L(v, sock)
        return n.outputs[2]
    def ramp(v, a, z, k=1.0):
        n = nt.nodes.new('ShaderNodeMapRange'); n.interpolation_type = 'SMOOTHSTEP'; L(v, n.inputs['Value']); n.inputs['From Min'].default_value = a; n.inputs['From Max'].default_value = z; n.inputs['To Max'].default_value = k; return n.outputs['Result']
    tc = nt.nodes.new('ShaderNodeTexCoord'); no = nt.nodes.new('ShaderNodeTexNoise'); L(tc.outputs['Object'], no.inputs['Vector']); no.inputs['Scale'].default_value = scale; no.inputs['Detail'].default_value = 5
    geo = nt.nodes.new('ShaderNodeNewGeometry'); ao = nt.nodes.new('ShaderNodeAmbientOcclusion'); ao.samples = 8; ao.inputs['Distance'].default_value = 0.9
    col = mix(ramp(no.outputs[0], 0.30, 0.52), mix(0.42, mid, dark), mid); col = mix(ramp(no.outputs[0], 0.52, 0.76, 0.5), col, light)
    col = mix(ramp(geo.outputs['Pointiness'], 0.515, 0.60, edge), col, light); col = mix(ramp(ao.outputs['AO'], 0.95, 0.3, dirt), col, mix(1.0, dark, (0.55, 0.52, 0.78, 1), 'MULTIPLY'))
    L(col, b.inputs['Base Color']); b.inputs['Metallic'].default_value = metallic; b.inputs['Roughness'].default_value = rough; b.inputs['Coat Weight'].default_value = coat; b.inputs['Coat Roughness'].default_value = 0.2
    MATS[kind] = m; return m
hull = lambda: paint('hull', 0.0, 0.42, 0.55, coat=0.25)
brass = lambda: paint('brass', 0.85, 0.30, 0.9)
steel = lambda: paint('steel', 0.8, 0.34, 0.9)
def lamp(name='lamp', colour='D9701E', core='FFCB66', strength=1.25):
    if name in MATS: return MATS[name]
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; L = nt.links.new
    lw = nt.nodes.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value = 0.5; g = nt.nodes.new('ShaderNodeValToRGB'); L(lw.outputs['Facing'], g.inputs[0]); g.color_ramp.elements[0].color = srgb(core); g.color_ramp.elements[1].color = srgb(colour)
    e = nt.nodes.new('ShaderNodeEmission'); L(g.outputs[0], e.inputs[0]); e.inputs[1].default_value = strength; L(e.outputs[0], nt.nodes['Material Output'].inputs['Surface']); MATS[name] = m; return m
def cells():
    """The blue glass of the solar wings: small cells, no two quite alike, that catch the light at their own angle."""
    if 'cells' in MATS: return MATS['cells']
    m = bpy.data.materials.new('cells'); m.use_nodes = True; nt = m.node_tree; L = nt.links.new; b = nt.nodes['Principled BSDF']
    uv = nt.nodes.new('ShaderNodeUVMap'); br = nt.nodes.new('ShaderNodeTexBrick'); L(uv.outputs[0], br.inputs['Vector']); br.offset = 0; br.inputs['Scale'].default_value = 1; br.inputs['Brick Width'].default_value = 0.5; br.inputs['Row Height'].default_value = 0.5
    br.inputs['Mortar Size'].default_value = 0.022; br.inputs['Mortar Smooth'].default_value = 0.2; br.inputs['Color1'].default_value = srgb('17306E'); br.inputs['Color2'].default_value = srgb('2E5FB0'); br.inputs['Mortar'].default_value = srgb('C89A54'); br.inputs['Bias'].default_value = -0.1
    lw = nt.nodes.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value = 0.35; mx = nt.nodes.new('ShaderNodeMix'); mx.data_type = 'RGBA'; L(lw.outputs['Facing'], mx.inputs[0]); L(br.outputs[0], mx.inputs[6]); mx.inputs[7].default_value = srgb('6FB2E8')
    L(mx.outputs[2], b.inputs['Base Color']); b.inputs['Metallic'].default_value = 0.35; b.inputs['Roughness'].default_value = 0.22; b.inputs['Coat Weight'].default_value = 0.6; b.inputs['Coat Roughness'].default_value = 0.08; MATS['cells'] = m; return m

# ---------------------------------------------------------------- shapes (each is made along or round its own axis and then put in its place)
def obj(name, verts, faces, mat, uv=None, smooth=True, bevel=0.0):
    me = bpy.data.meshes.new(name); me.from_pydata([tuple(map(float, v)) for v in verts], [], faces)
    if uv is not None: me.uv_layers.new(name='uv').data.foreach_set('uv', np.asarray(uv, np.float32).ravel())
    if smooth: me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    me.materials.append(mat); me.update(); o = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(o)
    import bmesh; bm = bmesh.new(); bm.from_mesh(me); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(me); bm.free()
    if bevel: b = o.modifiers.new('b', 'BEVEL'); b.width = bevel; b.segments = 3; b.limit_method = 'ANGLE'; b.angle_limit = math.radians(35); o.modifiers.new('n', 'WEIGHTED_NORMAL')
    return o
def rounded(prof, r):
    p = [np.array(q, float) for q in prof]; o = [p[0]]
    for i in range(1, len(p) - 1):
        a, b, c = p[i - 1], p[i], p[i + 1]; da, dc = np.linalg.norm(a - b), np.linalg.norm(c - b)
        if da < 1e-6 or dc < 1e-6: continue
        k = min(r, da / 2.02, dc / 2.02); u, v = b + (a - b) / da * k, b + (c - b) / dc * k; o += [(1 - t) ** 2 * u + 2 * t * (1 - t) * b + t * t * v for t in np.linspace(0, 1, 5)]
    return o + [p[-1]]
def frame(at, axis, up=(0, 0, 1)):
    """Where a thing goes: its own upright axis along [axis]."""
    z = Vector(axis).normalized(); u = Vector(up); u = u if abs(z.dot(u)) < 0.98 else Vector((0, 1, 0)); x = u.cross(z).normalized(); y = z.cross(x)
    return Matrix.Translation(Vector(at)) @ Matrix((x, y, z)).transposed().to_4x4()
def lathe(prof, mat, at=(0, 0, 0), axis=(0, 0, 1), sides=64, r=0.06, sharp=False):
    p = np.array(rounded(prof, r) if r else prof, float); n = len(p); a = np.arange(sides) / sides * tau
    v = [(q[0] * math.cos(t), q[0] * math.sin(t), q[1]) for t in a for q in p]; f = [((i % sides) * n + j, ((i + 1) % sides) * n + j, ((i + 1) % sides) * n + j + 1, (i % sides) * n + j + 1) for i in range(sides) for j in range(n - 1)]
    o = obj('lathe', v, f, mat, smooth=not sharp); o.matrix_world = frame(at, axis); return o
def rod(a, b, r, mat, sides=12): a, b = Vector(a), Vector(b); d = b - a; return lathe([(0, 0), (r, 0), (r, d.length), (0, d.length)], mat, a, d, sides, r=0)
def torus(R, r, mat, at=(0, 0, 0), axis=(0, 0, 1), sides=128, sq=2.0, tall=1.0):
    k = 28; a = np.arange(sides) / sides * tau; c = np.arange(k) / k * tau; f = lambda v: np.sign(v) * abs(v) ** (2 / sq)
    v = [((R + r * f(math.cos(q))) * math.cos(t), (R + r * f(math.cos(q))) * math.sin(t), r * tall * f(math.sin(q))) for t in a for q in c]
    fs = [(i * k + j, ((i + 1) % sides) * k + j, ((i + 1) % sides) * k + (j + 1) % k, i * k + (j + 1) % k) for i in range(sides) for j in range(k)]
    o = obj('torus', v, fs, mat); o.matrix_world = frame(at, axis); return o
def box(size, mat, at=(0, 0, 0), m=None, bevel=0.03):
    x, y, z = (k / 2 for k in size); v = [(i * x, j * y, k * z) for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)]; f = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
    o = obj('box', v, f, mat, bevel=bevel); o.matrix_world = (m or Matrix()) @ Matrix.Translation(Vector(at)); return o
def ball(r, mat, at=(0, 0, 0), sides=48, squash=1.0):
    return lathe([(r * math.sin(t), -r * squash * math.cos(t)) for t in np.linspace(0, math.pi, 25)], mat, at, sides=sides, r=0)
def port(at, out, r, up=(0, 0, 1)):
    """A round window: brass rim, warm light."""
    lathe([(r * 1.36, -0.12 * r), (r * 1.36, 0.34 * r), (r * 1.0, 0.44 * r), (r * 0.98, 0.18 * r)], brass(), at, out, 32, r=0.05 * r); lathe([(0, 0.34 * r), (r * 0.6, 0.29 * r), (r, 0.18 * r)], lamp(), at, out, 32, r=0)
def dish(R, at, out, mat=None, mast=True):
    prof = [(R * k, R * 0.42 * k * k) for k in np.linspace(0.0, 1, 12)]; lathe(prof + [(R * 1.02, R * 0.42), (R * 1.01, R * 0.38)] + [(q[0], q[1] - R * 0.05) for q in prof[::-1]][1:], mat or hull(), at, out, 56, r=0)
    torus(R, R * 0.030, brass(), frame(at, out) @ Vector((0, 0, R * 0.42)), out, 64)
    if mast:
        f = frame(at, out); tip = f @ Vector((0, 0, R * 0.95))
        for k in range(3): rod(f @ Vector((R * 0.72 * math.cos(k * tau / 3 + 0.4), R * 0.72 * math.sin(k * tau / 3 + 0.4), R * 0.22)), tip, R * 0.018, brass())
        ball(R * 0.075, lamp('red lamp', 'E0401C', 'FF9A5C', 1.6), tip, 20)
def truss(a, b, wide, mat, bays, up=(0, 0, 1), r=0.05):
    """A square lattice beam."""
    d = Vector(b) - Vector(a); m = frame(a, d, up); L = d.length; c = [(-1, -1), (1, -1), (1, 1), (-1, 1)]; P = lambda k, z: m @ Vector((c[k % 4][0] * wide / 2, c[k % 4][1] * wide / 2, z))
    for k in range(4): rod(P(k, 0), P(k, L), r, mat)
    for i in range(bays + 1):
        for k in range(4):
            rod(P(k, L * i / bays), P(k + 1, L * i / bays), r * 0.7, mat, 8)
            if i < bays: rod(P(k + (i % 2), L * i / bays), P(k + 1 - (i % 2), L * (i + 1) / bays), r * 0.55, mat, 8)
def wing(at, along, across, long, wide, n, tilt=0.0):
    """A solar wing: [n] panels one after another on a boom."""
    z, x = Vector(along).normalized(), Vector(across); x = (x - z * x.dot(z)).normalized(); y = z.cross(x); m = Matrix.Translation(Vector(at)) @ Matrix((x, y, z)).transposed().to_4x4() @ Matrix.Rotation(tilt, 4, 'Z')
    rod(m @ Vector((0, 0, -0.3)), m @ Vector((0, 0, long + 0.15)), 0.055, brass()); ball(0.10, brass(), m @ Vector((0, 0, long + 0.18)), 20); h = long / n
    for i in range(n):
        for s in (-1, 1):
            w = wide / 2 - 0.10; z0, z1 = i * h + 0.05, (i + 1) * h - 0.05; x0, x1 = s * 0.10, s * (0.10 + w); q = [(x0, -0.045, z0), (x1, -0.045, z0), (x1, -0.045, z1), (x0, -0.045, z1)]
            nx, nz = max(2, round(w / 0.42)), max(2, round((z1 - z0) / 0.42)); uv = [(0, 0), (nx / 2, 0), (nx / 2, nz / 2), (0, nz / 2)]
            for k in (-1, 1): face = obj('cells', [(a, k * 0.06, c) for a, _, c in q], [(0, 1, 2, 3)], cells(), uv, False); face.matrix_world = m
            box((w + 0.08, 0.05, z1 - z0 + 0.08), brass(), ((x0 + x1) / 2, 0.0, (z0 + z1) / 2), m, 0.02)
        rod(m @ Vector((-wide / 2, 0.03, i * h)), m @ Vector((wide / 2, 0.03, i * h)), 0.028, brass(), 8)
def module(a, b, R, stripe='teal', ports=4, cone=(True, True), side=(0, -1, 0.12), count=1):
    """A cabin: a cream drum with brass bands, a painted stripe and a row of windows."""
    a, b = Vector(a), Vector(b); d = b - a; L = d.length; k0, k1 = (0.52 * R if cone[0] else 0), (0.52 * R if cone[1] else 0)
    prof = [(0.0, 0.0), (R * (0.55 if cone[0] else 0.9), 0.0)] + ([(R * 0.62, k0 * 0.12), (R, k0)] if cone[0] else [(R, 0.06 * R)]) + ([(R, L - k1), (R * 0.62, L - k1 * 0.12)] if cone[1] else [(R, L - 0.06 * R)]) + [(R * (0.55 if cone[1] else 0.9), L), (0, L)]
    lathe(prof, hull(), a, d, 80, r=0.10 * R); u = d.normalized()
    for z in (k0 + 0.02, L - k1 - 0.02): torus(R * 1.0, R * 0.055, brass(), a + u * z, d, 96, 3)
    lathe([(R * 1.012, 0), (R * 1.02, 0.02), (R * 1.02, 0.18 * R), (R * 1.012, 0.2 * R)], paint(stripe, 0.0, 0.4, coat=0.3), a + u * (k0 + 0.10 * R), d, 80, r=0); lathe([(R * 1.012, 0), (R * 1.02, 0.02), (R * 1.02, 0.18 * R), (R * 1.012, 0.2 * R)], paint(stripe, 0.0, 0.4, coat=0.3), a + u * (L - k1 - 0.30 * R), d, 80, r=0)
    sd = Vector(side); sd = (sd - u * sd.dot(u)).normalized(); room = L - k0 - k1 - 0.7 * R
    for i in range(1, ports): torus(R * 0.997, R * 0.012, paint('dark', 0.3, 0.6), a + u * (k0 + 0.35 * R + room * i / ports), d, 96)
    for i in range(ports): port(a + u * (k0 + 0.35 * R + room * (i + 0.5) / ports) + sd * R * 0.985, sd, min(R * 0.17, room / ports * 0.29))
def rail(a, b, off, mat=None, n=6):
    a, b, o = Vector(a), Vector(b), Vector(off); rod(a + o, b + o, 0.03, mat or brass(), 8)
    for t in np.linspace(0, 1, n): rod(a.lerp(b, t) + o * 0.3, a.lerp(b, t) + o, 0.022, mat or brass(), 6)

# ---------------------------------------------------------------- the parts
def wheel():
    """The whole of it, a way off: a wheel with people living in its rim."""
    stage(1200, 1000, (12, -43, 11.5), (0.0, 0, -1.5), 74); ax = Vector((0.10, -0.12, 1)).normalized(); m = frame((0, 0, 0), ax); P = lambda r, t, z=0.0: m @ Vector((r * math.cos(t), r * math.sin(t), z)); D = lambda t, z=0.0: (m.to_3x3() @ Vector((math.cos(t), math.sin(t), z))).normalized()
    R = 7.4; torus(R, 0.98, hull(), axis=ax, sides=200, sq=2.8, tall=0.86); torus(R + 0.02, 0.985, paint('teal', 0.0, 0.4, coat=0.3), axis=ax, sides=200, sq=2.8, tall=0.20)
    for z, r in ((0.70, R + 0.78), (-0.70, R + 0.78), (0.72, R - 0.76)): torus(r, 0.07, brass(), P(0, 0, z), ax, 160)
    for i in range(12):
        t = i / 12 * tau; q = P(R, t); tn = m.to_3x3() @ Vector((-math.sin(t), math.cos(t), 0)); torus(0.99, 0.075, brass(), q, tn, 48, 2.6)
    for i in range(48):
        t = (i + 0.5) / 48 * tau
        if min((t * 12 / tau) % 1, 1 - (t * 12 / tau) % 1) > 0.1: port(P(R + 1.0, t, 0.0), D(t), 0.17)
    for i in range(24): t = (i + 0.5) / 24 * tau; port(P(R + 0.28, t, 0.86), D(t, 9), 0.13)
    for i in range(6):
        t = (i + 0.25) / 6 * tau; rod(P(1.3, t), P(R - 0.9, t), 0.30, hull(), 28); torus(0.31, 0.06, brass(), P(1.9, t), D(t), 32); torus(0.31, 0.06, brass(), P(R - 1.4, t), D(t), 32); torus(0.31, 0.03, paint('dark', 0.3, 0.6), P(4.2, t), D(t), 32)
        rod(P(1.3, t, 0.9), P(R - 0.6, t, 0.62), 0.035, steel(), 8)
    lathe([(0, -1.5), (0.8, -1.5), (1.45, -1.0), (1.45, 0.9), (1.05, 1.35), (0.62, 1.5), (0.62, 2.3), (0, 2.3)], hull(), (0, 0, 0), ax, 64, r=0.14); torus(1.45, 0.09, brass(), P(0, 0, 0.85), ax, 80); torus(1.45, 0.09, brass(), P(0, 0, -0.95), ax, 80); torus(0.63, 0.06, brass(), P(0, 0, 2.2), ax, 48)
    for i in range(10): t = i / 10 * tau; port(P(1.42, t, 0.42), D(t), 0.15)
    dish(1.25, P(0, 0, 2.5), (m.to_3x3() @ Vector((-0.55, -0.45, 0.75))))
    lathe([(0, 0), (0.42, 0), (0.42, 2.2), (0.3, 2.4), (0, 2.4)], hull(), P(0, 0, -1.4), -ax, 40); torus(0.43, 0.05, brass(), P(0, 0, -2.6), ax, 40); truss(P(0, 0, -3.6), P(0, 0, -7.4), 0.62, brass(), 6, r=0.05)
    for s in (-1, 1): wing(P(s * 0.35, 0, -6.2), m.to_3x3() @ Vector((s, 0, 0)), m.to_3x3() @ Vector((0, -0.6, 0.8)), 7.0, 3.0, 5)
    shoot('orbit_wheel')
def cabin():
    """Two cabins end to end, close by, with the lookout under them."""
    stage(1200, 820, (3.0, -30, 5.5), (0.1, 0, 0.0), 62); module((-7.6, 0, 0.2), (-0.7, 0, 0.0), 1.75, 'teal', 5); module((0.7, 0, 0), (5.6, 0, -0.15), 1.45, 'red', 3)
    ball(1.22, hull(), (0, 0, 0)); torus(1.22, 0.09, brass(), (0, 0, 0), (0, 0, 1), 64); torus(1.0, 0.10, brass(), (-0.78, 0, 0.0), (1, 0, 0), 64); torus(1.0, 0.10, brass(), (0.78, 0, 0.0), (1, 0, 0), 64); port((0, -1.2, 0.05), (0, -1, 0.04), 0.42)
    lathe([(0, 0), (0.75, 0), (0.75, 0.5), (1.35, 0.8), (1.35, 1.05), (0.8, 1.75), (0, 1.75)], hull(), (0, 0, -1.0), (0, 0, -1), 6, r=0.0, sharp=True); torus(0.78, 0.07, brass(), (0, 0, -1.35), (0, 0, 1), 48); torus(1.36, 0.06, brass(), (0, 0, -1.93), (0, 0, 1), 6)
    for i in range(6):   # the lookout's windows
        t = (i + 0.5) / 6 * tau; c = Vector((math.cos(t), math.sin(t), 0)); q = Vector((0, 0, -2.38)) + c * 0.955; n = Vector((c.x, c.y, -0.78)).normalized(); f = frame(q, n, (0, 0, 1)); box((0.86, 0.60, 0.06), brass(), (0, 0, 0), f, 0.05); box((0.70, 0.45, 0.05), lamp(), (0, 0, 0.03), f, 0.03)
    lathe([(0, 0), (0.55, 0), (0.55, 0.9), (0.72, 1.0), (0.72, 1.25), (0, 1.25)], brass(), (5.6, 0, -0.15), (1, 0, -0.03), 48, r=0.05); ball(0.2, lamp('red lamp', 'E0401C', 'FF9A5C', 1.6), (-7.75, 0, 0.2), 24)
    rod((-4.4, 0.2, 1.7), (-4.4, 0.2, 3.0), 0.10, brass()); dish(1.55, (-4.4, 0.1, 2.9), (0.75, -0.55, 0.62)); rail((-7.0, -0.5, 1.75), (-1.4, -0.5, 1.6), (0, -0.1, 0.42)); rail((1.3, -0.4, 1.32), (5.0, -0.4, 1.22), (0, -0.1, 0.36), n=5)
    rod((3.3, 0, 1.4), (3.3, 0, 3.6), 0.05, brass()); rod((3.3, 0, 3.0), (4.1, 0, 3.5), 0.03, brass()); rod((3.3, 0, 2.6), (2.5, 0, 3.1), 0.03, brass()); ball(0.12, lamp('red lamp', 'E0401C', 'FF9A5C', 1.6), (3.3, 0, 3.7), 20)
    truss((2.0, 0.9, -1.0), (2.0, 0.9, -4.1), 0.6, brass(), 4, r=0.045); shoot('orbit_cabin')
def wings():
    """A pair of solar wings on their beam, seen from close under them."""
    stage(1200, 1000, (-7.5, -31, -7.0), (-0.1, 0, 0.0), 62); truss((-1.0, 0.0, -6.6), (0.4, 0.4, 6.8), 0.95, brass(), 13, up=(0, 1, 0), r=0.06)
    for z in (3.6, -2.8):
        o = Vector((-1.0, 0, -6.6)).lerp(Vector((0.4, 0.4, 6.8)), (z + 6.6) / 13.4); lathe([(0, -0.75), (0.5, -0.75), (0.62, -0.5), (0.62, 0.5), (0.5, 0.75), (0, 0.75)], hull(), o, (1, 0.1, 0.1), 48); torus(0.63, 0.06, brass(), o, (1, 0.1, 0.1), 48)
        wing(o + Vector((0.8, 0.05, 0.05)), (1, 0.12, 0.10), (0.04, -0.62, 0.78), 6.6, 4.6, 5); wing(o + Vector((-0.8, -0.05, -0.05)), (-1, -0.12, -0.10), (0.04, -0.62, 0.78), 6.0, 4.6, 5)
    shoot('orbit_wing')
def beam():
    """A length of the beam with a cooling fan of white plates and a small cabin on its end."""
    stage(1200, 700, (3, -29, 6), (0.5, 0, 0.7), 58); truss((-7.4, 0, -0.9), (4.4, 0, 0.5), 1.0, brass(), 11, r=0.055); m = frame((-2.6, 0, -0.35), (0.12, 0, 1))
    for i in range(6):
        a = 0.13 * (-1) ** i; box((1.02, 0.07, 3.1), paint('white', 0.0, 0.5), (-2.65 + i * 1.06, 0, 2.15), m @ Matrix.Translation((0, 0, 0)) @ Matrix.Rotation(0, 4, 'Z'), 0.03); rod(m @ Vector((-2.65 + i * 1.06, 0.06, 0.4)), m @ Vector((-2.65 + i * 1.06, 0.06, 3.75)), 0.03, brass(), 8)
    rod(m @ Vector((-3.2, 0, 0.6)), m @ Vector((3.2, 0, 0.6)), 0.06, brass()); rod(m @ Vector((-3.2, 0, 3.7)), m @ Vector((3.2, 0, 3.7)), 0.06, brass()); rod((-2.6, 0, -0.3), m @ Vector((0, 0, 0.6)), 0.16, brass())
    module((4.3, 0, 0.5), (8.0, 0, 0.85), 1.25, 'navy', 2); dish(1.1, (-6.2, 0, -1.1), (-0.35, -0.75, -0.75)); rod((-6.2, 0, -0.9), (-6.2, 0, -1.2), 0.08, brass()); shoot('orbit_truss')
def keepsake():
    """The first thing anybody put in orbit, as a tin toy on a stand."""
    stage(768, 768, (2.6, -17, 5.2), (-0.45, 0, -0.1), 76, earth=0.6); tin = paint('steel', 0.92, 0.20, 0.35, dirt=0.5); ball(1.55, tin, (0, 0, 0.75), 96); torus(1.55, 0.05, brass(), (0, 0, 0.75), (0.45, 0.1, 1), 96); torus(1.55, 0.032, brass(), (0, 0, 0.75), (0.45, 0.1, 1), 96)
    ax = Vector((0.45, 0.1, 1)).normalized()
    for i in range(12): t = i / 12 * tau; q = frame((0, 0, 0.75), ax) @ Vector((1.6 * math.cos(t), 1.6 * math.sin(t), 0)); ball(0.055, brass(), q, 16)
    f = frame((0, 0, 0.75), (0.80, -0.34, 0.42))
    for i in range(4):   # its four whiskers, swept back
        t = (i + 0.5) / 4 * tau; root = f @ Vector((0.95 * math.cos(t), 0.95 * math.sin(t), 1.18)); tip = f @ Vector((2.5 * math.cos(t), 2.5 * math.sin(t), -2.7)); lathe([(0, -0.05), (0.17, -0.05), (0.17, 0.16), (0.09, 0.26), (0, 0.26)], brass(), root, tip - root, 24, r=0.02); rod(root, tip, 0.042, tin, 12); ball(0.085, brass(), tip, 20)
    port(f @ Vector((0, 0, 1.53)), f.to_3x3() @ Vector((0, 0, 1)), 0.27)
    rod((0, 0, -0.7), (0, 0, -1.75), 0.11, brass()); torus(0.2, 0.07, brass(), (0, 0, -0.85), (0, 0, 1), 32)
    lathe([(0, 0.62), (0.32, 0.6), (0.5, 0.42), (1.25, 0.34), (1.38, 0.2), (1.38, 0.05), (1.6, 0.0), (1.6, -0.22), (0, -0.22)], paint('teal', 0.0, 0.32, 0.8, coat=0.5), (0, 0, -2.3), (0, 0, 1), 80, r=0.05); torus(1.39, 0.045, brass(), (0, 0, -2.17), (0, 0, 1), 80); torus(1.6, 0.05, brass(), (0, 0, -2.42), (0, 0, 1), 80)
    box((0.95, 0.06, 0.26), brass(), (0, -1.44, -2.17), None, 0.03); shoot('keepsake_orbit')

for w in WHAT: {'wheel': wheel, 'cabin': cabin, 'wing': wings, 'truss': beam, 'keepsake': keepsake}[w]()
