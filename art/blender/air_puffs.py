# The cloud her feet knock up: three puffs in eight steps of their life each, and a ring that runs out from where she lands.
#   Blender --background --factory-startup --python art/blender/air_puffs.py -- <out folder> [samples] [puffs] [ring]
# air_puff_<a|b|c>_00..07.png: 96 square; a LIGHT picture, as cloud.py's (red the sun, green the sky, blue the glow from below).
# air_ring_00..07.png: 192 square, seen from straight above; white, and only its alpha says anything: how thick the vapour is.
import sys, os; sys.dont_write_bytecode = True; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from air_vapour import *
args = sys.argv[sys.argv.index('--') + 1:]; out = args[0]; samples = int(args[1]) if len(args) > 1 else 64; want = args[2:] or ['puffs', 'ring']
STEPS = 8; CELL = 2.4; TWICE = 2 # (a cell in world units; drawn twice the size, then halved)

# ---- puffs ----------------------------------------------------------------------------------------------------------
# seed; the big billows of the full puff, as (x, z, radius), in shares of its width, with the ones that open first in front;
# the curls the air winds it into, as (x, z, how far they reach, how hard they turn: + is clockwise)
PUFFS = {
    'a': (5, [(-.25, -.06, .20), (-.05, .16, .23), (.23, .06, .22), (.12, -.17, .20), (-.12, -.19, .15)], [(-.20, .12, .16, 1.6), (.24, .0, .17, 2.0), (-.06, -.18, .13, -1.5)]),
    'b': (12, [(-.26, .04, .18), (-.04, .17, .21), (.24, .10, .20), (.16, -.15, .22), (-.14, -.17, .18)], [(-.20, .10, .16, 2.0), (.25, .06, .16, 1.9), (.02, -.20, .15, -2.2)]),
    'c': (23, [(-.27, -.02, .17), (-.06, .15, .22), (.20, .04, .24), (-.04, -.16, .20), (.10, -.19, .16)], [(-.22, .08, .15, -2.3), (.18, .14, .17, 2.2), (.10, -.16, .16, -1.8)]),
}
# each step: how far through its life (for the curls); how wide the puff is (a share of the cell); how far it has opened from
# within; how much is torn off; how thick what is left is
LIFE = [(.0, .42, .0, .0, 1.0), (.14, .66, .0, .0, 1.0), (.30, .84, .0, .02, 1.0), (.46, .92, .28, .06, .9), (.62, .96, .50, .10, .85), (.76, .98, .65, .135, .8), (.89, 1.0, .76, .16, .72), (1.0, 1.0, .84, .165, .7)]
R = CELL / 2
box = Air((-R, -R, -R), (R, R, R), CELL / 128)

def puff(name):
    seed, big, curls = PUFFS[name]; rng = np.random.default_rng(seed)
    big = [(x, rng.uniform(-.08, .08), z, r) for x, z, r in big]
    mid = grow(rng, big, 9, (.36, .58), .74, 1.0); small = grow(rng, mid, 6, (.32, .52), .80, 1.0)
    tear = box.noise(.30, seed + 5) * .55 + box.noise(.13, seed + 6) * .45
    X, Y, Z = np.broadcast_arrays(*box.points())
    steps = []
    for life, wide, opened, torn, thick in LIFE:
        k = CELL * wide * .98; tight = 1 - .35 * (1 - ease(0, .3, life)) # (to begin with the billows are packed closer, in one ball)
        def at(balls, more=1.0): return [(x * k * tight, y * k * tight, z * k * tight, r * k * more) for x, y, z, r in balls]
        f = box.balls(box.empty(), at(big) + at(mid) + at(small)); f = box.rough(f, seed, .8)
        if opened > 0: # it opens from within, and what is left is the outer side of each billow
            holes = []
            for (x, y, z, r) in big:
                q = r * (.30 + .95 * opened); out_by = r * .50 * (1 - .4 * opened); far = math.hypot(x, z) + 1e-6
                holes.append(((x - x / far * out_by) * k, y * k - .1 * k, (z - z / far * out_by) * k, q * k)) 
            holes.append((0, -.05 * k, -.03 * k, .30 * opened * k))
            f = np.minimum(f, -box.balls(box.empty(), holes) + (tear - .5) * .30)
        f = f - torn * np.clip(tear - .22, 0, 1) * 1.5
        # the air winds it up: where the vapour now at each point was, had the air been still
        x, y, z = X / k, Y / k, Z / k; n = 10
        for _ in range(n):
            vx = 0; vz = 0
            for (cx, cz, reach, turn) in curls:
                dx = x - cx; dz = z - cz; g = turn * life * np.exp(-(dx * dx + dz * dz) / (2 * reach * reach)); vx = vx + g * dz; vz = vz - g * dx
            x, z = x - vx / n, z - vz / n
        f = sample(f, *((a * k + R) / box.step for a in (x, y, z)))
        edge = np.sqrt(X * X + Z * Z) / R; steps.append(box.mist(f, 1) * thick * (1 - ease(.90, .99, edge)).astype(np.float32))
    return steps

if 'puffs' in want:
    stage = Stage(out)
    names = list(PUFFS); every = []
    for row, name in enumerate(names):
        for i, d in enumerate(puff(name)):
            # (staggered in depth, which the eye cannot see, so that none stands in another's sunlight)
            lo = (i * CELL, row * 16.0 + (i % 2) * 4.0, -(row + 1) * CELL); a = Air(lo, [v + CELL for v in lo], box.step); a.n = box.n; every.append((a, d)); stage.cloud(f'puff{name}{i}', a, d)
    w = 96 * TWICE
    stage.frame(0, 0, STEPS * CELL, STEPS * w, len(names) * w)
    shots = stage.lights(samples)
    alpha = np.zeros((len(names) * w, STEPS * w), np.float32)
    for k, (a, d) in enumerate(every):
        row, i = divmod(k, STEPS); alpha[row * w:(row + 1) * w, i * w:(i + 1) * w] = 1 - through(a, d, (i * CELL, -row * CELL, CELL, w, w))
    for row, name in enumerate(names):
        part = slice(row * w, (row + 1) * w); al = alpha[part]
        # each cell for itself, so that no shade is carried from one into the next; but the range is one for its whole life
        lights = [np.hstack([firm(q[part, i * w:(i + 1) * w, 0], al[:, i * w:(i + 1) * w]) for i in range(STEPS)]) for q in shots]
        lights = [spread(l, al > .5, *r) for l, r in zip(lights, RANGE)]
        img = smaller(np.dstack(lights + [al]), TWICE)
        for i in range(STEPS): save(f'{out}/air_puff_{name}_{i:02d}.png', img[:, i * 96:(i + 1) * 96])
    stage.end()

# ---- the ring -------------------------------------------------------------------------------------------------------
# Seen from straight above. The game makes the picture larger as the ring runs out, so here its outer edge stays where it is
# and the roll of vapour gets thinner. It is one strip of billows, laid round the circle: as the ring grows the strip is drawn out.
# each step: how thick the roll is (a share of the cell), how far it has rolled over, how much is torn off, how thick what is left is
RING = [(.150, .0, .00, 1.0), (.136, .4, .02, .8), (.124, .8, .05, .64), (.114, 1.2, .085, .52), (.106, 1.6, .125, .42), (.100, 2.0, .165, .34), (.095, 2.3, .20, .28), (.091, 2.6, .23, .24)]
if 'ring' in want:
    rng = np.random.default_rng(71); LONG = 2 * math.pi * .40 / .135 * .5 # (the strip's length in world units: its roll is about 1 thick)
    strip = Air((0, -.72, -.72), (LONG, .72, .72), .02); LONG = strip.n[0] * strip.step; S, H, A = strip.points() # along it, up from the mat, and outward
    def closed(cell, seed): # (noise that meets itself where the strip's ends do)
        g = strip.noise(cell, seed); t = ease(0, .8, S); return g * t + g[::-1] * (1 - t)
    big = [((k + rng.uniform(-.45, .45)) * LONG / 40, rng.uniform(-.14, .14), rng.uniform(-.08, .20), rng.uniform(.17, .34)) for k in range(40)]
    mid = grow(rng, big, 8, (.36, .62), .74, 1.0); small = grow(rng, mid, 5, (.32, .52), .80, 1.0)
    first = strip.balls(strip.empty(), [(x + k * LONG, y, z, r) for x, y, z, r in big + mid + small for k in (-1, 0, 1)])
    first = np.maximum(first, .15 + .34 * (closed((1.1, .6, .6), 80) - .5) - np.sqrt(H * H + (A + .04) ** 2)) # (a soft roll all the way round, under the billows)
    first += (closed(.11, 81) - .5) * .055 + (closed(.05, 82) - .5) * .03
    tear = closed((1.3, .40, .30), 83) * .5 + closed((.55, .22, .16), 84) * .3 + closed((.22, .10, .08), 85) * .2 # (drawn out along the ring)
    SIDE = 192 * 2; line = (np.arange(SIDE) + .5) / SIDE - .5; px, py = np.meshgrid(line, -line); rho = np.hypot(px, py); along = (np.arctan2(py, px) / (2 * math.pi) % 1) * (strip.n[0] - 1.01)
    for i, (tube, roll, torn, thick) in enumerate(RING):
        slices = 40; total = np.zeros_like(rho); a = (rho - (.470 - tube)) / tube * .62
        for h in ((np.arange(slices) + .5) / slices * 2 - 1) * .72:
            q = np.hypot(a, h); t = np.arctan2(h, a) - roll * np.exp(-(q / .3) ** 2); at = (along, (q * np.sin(t) + .72) / strip.step, (q * np.cos(t) + .72) / strip.step)
            f = sample(first, *at) - torn * np.clip(.15 + 4.5 * (sample(tear, *at) - .42), 0, 2.2)
            total += np.clip(f / .14, 0, 1) ** 1.4 * (q < .71) * 1.44 / slices
        al = (1 - np.exp(-total * 5.5 * thick)) * (1 - ease(.488, .4995, rho))
        al = al.reshape(192, 2, 192, 2).mean((1, 3)); save(f'{out}/air_ring_{i:02d}.png', np.dstack([np.ones((192, 192, 3)), al]))
print('done puffs and ring')
