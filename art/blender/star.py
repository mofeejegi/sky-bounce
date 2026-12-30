# The stars she collects, as solid objects, in the steps of one turn. Run by art/blender/render.sh:
#   Blender --background --factory-startup --python art/blender/star.py -- <out folder> <star|bigstar> <first> <last> <steps> <size>
import bpy, sys, math
out, kind, first, last, steps, size = sys.argv[sys.argv.index('--') + 1:][:6]
first, last, steps, size = int(first), int(last), int(steps), int(size)
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

def srgb(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in c) + (1.0,)

def material(name, colour, metallic, rough, coat=0.0, glow=None):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = colour
    b.inputs['Metallic'].default_value = metallic
    b.inputs['Roughness'].default_value = rough
    b.inputs['Coat Weight'].default_value = coat
    b.inputs['Coat Roughness'].default_value = 0.12
    if glow: b.inputs['Emission Color'].default_value = glow[0]; b.inputs['Emission Strength'].default_value = glow[1]
    return m

def star(name, outer, inner, thick, ridge, mat, bevel):
    """A five-pointed star with a raised middle: each point has a ridge running down it, on both sides."""
    ring = [((outer if i % 2 == 0 else inner) * math.sin(i * math.pi / 5), (outer if i % 2 == 0 else inner) * math.cos(i * math.pi / 5)) for i in range(10)]
    v = [(x, -thick / 2, z) for x, z in ring] + [(x, thick / 2, z) for x, z in ring] + [(0, -thick / 2 - ridge, 0), (0, thick / 2 + ridge, 0)]
    f = []
    for i in range(10):
        j = (i + 1) % 10
        f += [(20, i, j), (21, 10 + j, 10 + i), (i, 10 + i, 10 + j, j)]
    me = bpy.data.meshes.new(name); me.from_pydata(v, [], f); me.validate()
    ob = bpy.data.objects.new(name, me); scene.collection.objects.link(ob)
    me.materials.append(mat)
    bpy.context.view_layer.objects.active = ob; ob.select_set(True)
    bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.mesh.normals_make_consistent(inside=False); bpy.ops.object.mode_set(mode='OBJECT')
    b = ob.modifiers.new('round', 'BEVEL'); b.width = bevel; b.segments = 5; b.limit_method = 'ANGLE'; b.angle_limit = math.radians(18)
    for p in me.polygons: p.use_smooth = True
    ob.modifiers.new('n', 'WEIGHTED_NORMAL')
    return ob

turn = bpy.data.objects.new('turn', None); scene.collection.objects.link(turn)
if kind == 'star':
    parts = [star('star', 1.0, 0.54, 0.26, 0.30, material('gold', srgb('FFB81F'), 0.45, 0.22, 0.7, (srgb('FFA010'), 0.16)), 0.10)]
else:
    rim = star('rim', 1.0, 0.52, 0.30, 0.02, material('rim', srgb('FFC23A'), 0.6, 0.2, 0.5, (srgb('FFA010'), 0.12)), 0.07)
    core = star('core', 0.76, 0.37, 0.36, 0.30, material('core', srgb('D3FBF0'), 0.0, 0.08, 1.0, (srgb('7FEBD8'), 0.14)), 0.012)
    parts = [rim, core]
for p in parts: p.parent = turn

# light: a warm sun from the upper right, a cool sky from the left, a warm edge from behind
def lamp(name, at, energy, size, colour):
    l = bpy.data.lights.new(name, 'AREA'); l.energy = energy; l.size = size; l.color = srgb(colour)[:3]
    o = bpy.data.objects.new(name, l); scene.collection.objects.link(o); o.location = at
    d = -o.location; o.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler()
lamp('sun', (3.0, -3.2, 4.2), 360, 2.0, 'FFE9C4')
lamp('sky', (-4.0, -2.6, -0.4), 70, 4.0, 'BFE3F0')
lamp('edge', (-1.5, 3.4, 3.2), 380, 2.0, 'FFD08A')
w = bpy.data.worlds.new('w'); scene.world = w; w.use_nodes = True
nt = w.node_tree; bg = nt.nodes['Background']
grad = nt.nodes.new('ShaderNodeValToRGB'); tex = nt.nodes.new('ShaderNodeTexCoord'); sep = nt.nodes.new('ShaderNodeSeparateXYZ')
rng = nt.nodes.new('ShaderNodeMapRange'); rng.inputs['From Min'].default_value = -1.0
nt.links.new(tex.outputs['Generated'], sep.inputs[0]); nt.links.new(sep.outputs['Z'], rng.inputs['Value']); nt.links.new(rng.outputs['Result'], grad.inputs['Fac']); nt.links.new(grad.outputs['Color'], bg.inputs['Color'])
grad.color_ramp.elements[0].color = srgb('8A3F10'); grad.color_ramp.elements[1].color = srgb('DDF3EE')
e = grad.color_ramp.elements.new(0.5); e.color = srgb('FFD9A0')
bg.inputs['Strength'].default_value = 0.72

cam = bpy.data.cameras.new('cam'); cam.type = 'ORTHO'; cam.ortho_scale = 2.14
co = bpy.data.objects.new('cam', cam); scene.collection.objects.link(co); co.location = (0, -6, 0.0); co.rotation_euler = (math.radians(90), 0, 0); scene.camera = co
turn.location = (0, 0, -0.04)

scene.render.engine = 'CYCLES'; scene.cycles.samples = 96; scene.cycles.use_denoising = True
try:
    pr = bpy.context.preferences.addons['cycles'].preferences; pr.compute_device_type = 'METAL'; pr.get_devices()
    for d in pr.devices: d.use = True
    scene.cycles.device = 'GPU'
except Exception as x: print('no graphics card:', x)
scene.render.film_transparent = True
scene.render.resolution_x = scene.render.resolution_y = size
scene.render.image_settings.file_format = 'PNG'; scene.render.image_settings.color_mode = 'RGBA'
scene.view_settings.view_transform = 'Standard'
for i in range(first, last + 1):
    # half a turn is a whole cycle: a star looks the same from behind
    turn.rotation_euler = (math.radians(-8), 0, math.pi * i / steps)
    scene.render.filepath = f'{out}/{kind}_{i:02d}.png'
    bpy.ops.render.render(write_still=True)
