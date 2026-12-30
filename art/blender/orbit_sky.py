# The pictures of Low Orbit that need no modelling: the open sky, the edge of the Earth at night with its cities lit, and the round
# picture of Space for the menus. Painted by numbers, so the same every time.
#   Blender --background --factory-startup --python art/blender/orbit_sky.py -- <out folder> <sky,earth,planet|all>
import sys, math, struct, zlib
import numpy as np

args = sys.argv[sys.argv.index('--') + 1:]
OUT = args[0]; WHAT = ['sky', 'earth', 'planet'] if args[1] == 'all' else args[1].split(',')

def save(name, img):
    """A picture of floats, 0 to 1, with its opacity last."""
    a = np.clip(img * 255 + 0.5, 0, 255).astype(np.uint8); h, w = a.shape[:2]
    raw = np.concatenate([np.zeros((h, 1), np.uint8), a.reshape(h, -1)], 1).tobytes()
    chunk = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    open(f'{OUT}/{name}.png', 'wb').write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw, 6)) + chunk(b'IEND', b''))
    print('ok', name, w, h)

# ---------------------------------------------------------------- tools
rng = np.random.default_rng(20817)
PERM = np.concatenate([rng.permutation(256)] * 3)
GRAD = rng.normal(size=(256, 3)); GRAD /= np.linalg.norm(GRAD, axis=1)[:, None]
def noise(p):
    """Smooth noise in space, about -1 to 1."""
    i = np.floor(p).astype(int); f = p - i; i &= 255; u = f * f * f * (f * (f * 6 - 15) + 10); out = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                g = GRAD[PERM[PERM[PERM[(i[..., 0] + dx) & 255] + ((i[..., 1] + dy) & 255)] + ((i[..., 2] + dz) & 255)]]
                d = (g * (f - (dx, dy, dz))).sum(-1)
                w = (u[..., 0] if dx else 1 - u[..., 0]) * (u[..., 1] if dy else 1 - u[..., 1]) * (u[..., 2] if dz else 1 - u[..., 2])
                out = out + w * d
    return out * 1.6
def cloud(p, octaves=5, rough=0.5):
    a, s, k = 1.0, 0.0, 0.0
    for o in range(octaves): s = s + a * noise(p * 2 ** o + o * 17.3); k += a; a *= rough
    return s / k
def ease(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
def mix(a, b, k): return a + (b - a) * (k[..., None] if np.ndim(k) else k)
def rgb(h): return np.array([int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)])
def blur(img, r):
    """Softens a picture of light. (It is padded, so that nothing comes round from the other side.)"""
    pad = int(3 * r) + 2; a = np.pad(img, ((pad, pad), (pad, pad)) + ((0, 0),) * (img.ndim - 2)); h, w = a.shape[:2]
    fy, fx = np.fft.fftfreq(h)[:, None], np.fft.rfftfreq(w)[None]; g = np.exp(-2 * (math.pi * r) ** 2 * (fx ** 2 + fy ** 2))
    if a.ndim == 3: g = g[..., None]
    return np.fft.irfft2(np.fft.rfft2(a, axes=(0, 1)) * g, s=(h, w), axes=(0, 1))[pad:-pad, pad:-pad]
def dots(h, w, x, y, light, colour):
    """Points of light, each shared out between the four pixels round it."""
    img = np.zeros((h, w, 3)); ok = (x >= 0) & (y >= 0) & (x < w - 1) & (y < h - 1); x, y, light, colour = x[ok], y[ok], light[ok], colour[ok]
    ix, iy = x.astype(int), y.astype(int); fx, fy = x - ix, y - iy
    for dx, dy, k in ((0, 0, (1 - fx) * (1 - fy)), (1, 0, fx * (1 - fy)), (0, 1, (1 - fx) * fy), (1, 1, fx * fy)): np.add.at(img, (iy + dy, ix + dx), colour * (light * k)[:, None])
    return img

# ---------------------------------------------------------------- the open sky
def sky():
    w, h = 1024, 1536; Y, X = np.mgrid[0:h, 0:w].astype(float); v = Y / h
    stops = [(0, '05071A'), (0.3, '080E2C'), (0.58, '0C1C48'), (0.8, '123566'), (1.0, '1E5C8E')]
    img = np.stack([np.interp(v, [s[0] for s in stops], [rgb(s[1])[c] for s in stops]) for c in range(3)], -1)
    # far drifts of light, and a band of stars from the upper right to the lower left (the next sky's runs the other way)
    P = np.stack([X / 420, Y / 420, np.full_like(X, 3.1)], -1); far = cloud(P, 5, 0.55)
    band = np.exp(-(((Y - 640) + (X - 512) * 0.62 + 70 * cloud(P * 0.7 + 9, 3)) / 150) ** 2)
    img += (rgb('2A2470') * 0.32)[None, None] * (ease(-0.05, 0.6, far) * (1 - 0.7 * v))[..., None]
    img += (rgb('1C5A70') * 0.18)[None, None] * ease(-0.05, 0.7, cloud(P + 5.2, 4))[..., None]
    dust = band * ease(-0.25, 0.5, cloud(P * 2.3 + 2, 6, 0.6)); lane = ease(0.0, 0.35, cloud(P * 1.7 + 31, 5)) * band
    img += (rgb('6E78C8') * 0.30)[None, None] * dust[..., None] + (rgb('D9A48C') * 0.13)[None, None] * (dust ** 3)[..., None]; img *= 1 - 0.35 * lane[..., None]
    n = 9000; x, y = rng.uniform(0, w, n), rng.uniform(0, h, n) ** 1.0
    near = np.exp(-(((y - 640) + (x - 512) * 0.62) / 190) ** 2); keep = rng.random(n) < (0.22 + 0.7 * near) * (1 - ease(0.62, 0.98, y / h)); x, y = x[keep], y[keep]
    light = 0.10 + 0.9 * rng.random(len(x)) ** 9; warm = rng.random(len(x)); tint = np.where(warm[:, None] < 0.3, rgb('FFE2B8'), np.where(warm[:, None] < 0.65, rgb('FFFFFF'), rgb('BFD8FF')))
    s = dots(h, w, x, y, light, tint); img += s + 0.7 * blur(s, 0.8)
    big = rng.random(len(x)) < 0.012; s = dots(h, w, x[big], y[big], np.full(big.sum(), 1.0), tint[big]); img += 5 * blur(s, 1.3) + 26 * blur(s, 6) * 0.35
    img += (rng.random((h, w, 1)) - 0.5) / 255
    save('orbit_sky', np.concatenate([img, np.ones((h, w, 1))], -1))

# ---------------------------------------------------------------- the Earth
LAND_AT = 0.0
def ground(p):
    """What is at these places on the Earth (points on a ball of radius 1): how much land, how high, how many people live there."""
    q = p * 5.5 + 11.7; shape = cloud(q, 9, 0.56); land = ease(LAND_AT - 0.004, LAND_AT + 0.004, shape)
    people = ease(-0.18, 0.36, cloud(p * 26 + 3, 4)) * land * (0.35 + 0.65 * ease(0.16, 0.02, shape))   # (most of them near a coast)
    return land, shape, people
def cities(spots, spread, tries, seed, roads=True):
    """Points of light on the ball: towns where people live, thick in the middle, and the roads between them. [spots] gives random places."""
    r = np.random.default_rng(seed); c = spots(r, tries); live = ground(c)[2]; c = c[r.random(len(c)) < live ** 1.5]
    size = 0.25 + r.pareto(1.6, len(c)).clip(0, 7); pts, light = [], []
    for at, k in zip(c, size):
        n = int(26 * k) + 5; d = r.normal(size=(n, 3)) * spread * (0.5 + 0.5 * k ** 0.55) * r.random((n, 1)) ** 0.6
        pts.append(at + d); light.append((0.25 + 0.75 * r.random(n)) * (0.55 + 0.16 * k))
    if roads and len(c) > 3:
        for i, at in enumerate(c):
            d = np.linalg.norm(c - at, axis=1); d[i] = 9
            for j in np.argsort(d)[:2]:
                if d[j] > spread * 34: continue
                n = int(d[j] / spread * 2.6) + 2; t = r.random((n, 1)); bend = np.sin(t * math.pi) * (r.normal(size=3) * d[j] * 0.10)
                pts.append(at + (c[j] - at) * t + bend + r.normal(size=(n, 3)) * spread * 0.05); light.append(0.10 + 0.2 * r.random(n))
    p = np.concatenate(pts); p /= np.linalg.norm(p, axis=1)[:, None]; l = np.concatenate(light); on = ground(p)[0] > 0.5; p, l = p[on], l[on]
    warm = r.random(len(p))[:, None]; return p, l, np.where(warm < 0.62, rgb('FFA83A'), np.where(warm < 0.9, rgb('FFD893'), rgb('FFF3DC')))

def earth():
    """From some 290 km up, looking at the horizon. The day is coming on the right."""
    w, h, top = 1536, 470, 74; f = w / 2 / math.tan(math.radians(36)); H = 0.045; dip = math.acos(1 / (1 + H)); s, c = math.sin(dip), math.cos(dip)
    eye = np.array([0, 0, 1 + H]); fwd, up, right = np.array([0, c, -s]), np.array([0, s, c]), np.array([1, 0, 0])
    Y, X = np.mgrid[0:h, 0:w].astype(float); D = fwd * f + right * (X - w / 2)[..., None] + up * (top - Y)[..., None]; D /= np.linalg.norm(D, axis=-1)[..., None]
    b = D @ eye; disc = b * b - (eye @ eye - 1); hit = disc > 0; t = -b - np.sqrt(np.maximum(disc, 0)); p = eye + D * t[..., None]
    miss = np.sqrt(np.maximum(eye @ eye - b * b, 0)) - 1          # how high above the ground a ray that misses goes by
    land, shape, people = ground(p); far = ease(0.05, 0.30, t)
    sea = mix(rgb('040E2A'), rgb('08224C'), ease(-0.4, 0.0, shape)); img = mix(sea, mix(rgb('0D1D30'), rgb('1E3448'), ease(0.0, 0.3, shape + 0.25 * cloud(p * 90, 4))), land)
    img = img + rgb('2E7FA8') * (0.16 * np.exp(-(shape / 0.05) ** 2) * (1 - land))[..., None]       # shallow water along the coasts
    # the cities
    def spots(r, n):
        d = np.sqrt(r.random(n)) * 0.33; a = r.uniform(-0.95, 0.95, n); q = np.stack([np.sin(a) * d, np.cos(a) * d, np.ones(n)], -1); return q / np.linalg.norm(q, axis=1)[:, None]
    q, light, tint = cities(spots, 0.00125, 9000, 5); v = q - eye; z = v @ fwd; x = w / 2 + f * (v @ right) / z; y = top - f * (v @ up) / z; seen = (z > 0) & ((v * q).sum(1) < 0)
    q, light, tint, x, y, z = (k[seen] for k in (q, light, tint, x, y, z)); light = light * np.clip(0.085 / z, 0.25, 1.6)
    lamps = dots(h, w, x, y, light, tint); lamps = 1.25 * lamps + 1.5 * blur(lamps, 1.0) + 1.5 * blur(lamps, 3.2) + 1.3 * blur(lamps, 10)
    # thin cloud in the light of the moon, over them
    veil = ease(0.06, 0.50, cloud(p * np.array([13, 20, 13]) + 40 + 0.5 * noise(p * 9)[..., None], 6, 0.58)) * 0.62
    img = img + 1 * (1 - np.exp(-lamps * 1.15)) * (1 - 0.72 * veil)[..., None]
    img = mix(img, mix(rgb('2C4678'), rgb('8AA6D6'), veil), veil * 0.85)
    # the air, thicker the further one looks through it, and the day coming on
    day = ease(0.42, 1.02, X / w); edge = mix(rgb('5CB4F0'), rgb('FFC27A'), ease(0.25, 1.0, day)); img = mix(img, mix(rgb('2A6FC0'), rgb('E98A5E'), 0.75 * day), 0.05 + 0.42 * far ** 2)
    limb = np.exp(-np.maximum(disc, 0) / 0.0022) * hit; img = mix(img, edge, 0.85 * limb)
    lit = np.exp(-miss / 0.0042) ; high = 0.55 * np.exp(-((miss - 0.0135) / 0.0030) ** 2)     # above the edge: the blue of the air, and the thin glow over it
    glow = mix(edge, mix(rgb('4C9CEC'), rgb('FF9E5C'), 0.8 * day), ease(0.0, 0.006, miss)); glow = mix(glow, rgb('8FD8B0'), ease(0.008, 0.013, miss) * (1 - 0.8 * day))
    a = np.where(hit, 1.0, np.clip(lit * 0.95 + high * 0.34 * (1 - 0.3 * day), 0, 1)); img = np.where(hit[..., None], img, glow)
    at = 142; sun = np.exp(-(((X - w * 0.955) / 120) ** 2 + ((Y - at) / 15) ** 2)) + 0.35 * np.exp(-(((X - w * 0.955) / 270) ** 2 + ((Y - at) / 44) ** 2)); img = img + rgb('FFD08C') * (0.8 * sun)[..., None]; a = np.maximum(a, np.where(hit, 1, np.clip(sun, 0, 1)))
    a = a * ease(0, 26, Y)
    save('orbit_earth', np.concatenate([np.clip(img, 0, 1), a[..., None]], -1))

def planet():
    """Space, for the menus: the Earth at night from further out, the day along its edge, and the path of a station round it."""
    k = 768; Y, X = (np.mgrid[0:k, 0:k] + 0.5) / k * 2 - 1; Y = -Y; R = 0.80; r = np.hypot(X, Y); Z = np.sqrt(np.maximum(R * R - r * r, 0)); n = np.stack([X, Y, Z], -1) / R
    turn = lambda q: np.stack([q[..., 0], q[..., 1] * 0.86 - q[..., 2] * 0.51, q[..., 1] * 0.51 + q[..., 2] * 0.86], -1); p = turn(n)
    land, shape, people = ground(p * 0.36 + 0.9); img = mix(mix(rgb('0A1C4C'), rgb('123A78'), ease(-0.4, 0, shape)), mix(rgb('16304A'), rgb('2A4C66'), ease(0, 0.3, shape)), land)
    lamp = land * ease(0.10, 0.46, cloud(p * 13 + 3, 3)) * ease(0.02, 0.42, noise(p * 34)) ; img = img + (1 - np.exp(-(1.9 * lamp + 2.2 * blur(lamp, 5)))) [..., None] * rgb('FFB850')
    veil = ease(0.1, 0.55, cloud(p * np.array([2.2, 4.2, 2.2]) + 21 + 0.6 * noise(p * 2)[..., None], 6, 0.55)); img = mix(img, rgb('8FB0E0'), 0.42 * veil)
    sun = np.array([0.80, 0.42, 0.10]); sun /= np.linalg.norm(sun); d = n @ sun; day = ease(0.18, 0.62, d)
    bright = mix(mix(rgb('2F86C4'), rgb('74BFE0'), ease(-0.4, 0, shape)), mix(rgb('7FA05C'), rgb('D8C48A'), ease(0, 0.3, shape)), land); bright = mix(bright, rgb('FFFFFF'), 0.85 * veil)
    img = mix(img, bright, day); img = mix(img, rgb('FF9A54'), 0.16 * np.exp(-((d - 0.24) / 0.10) ** 2))
    rim = ease(0.55, 1.0, r / R); img = mix(img, mix(rgb('3E8EEA'), rgb('D8F2FF'), day), 0.75 * rim ** 2.2)
    a = np.clip((R - r) * k / 2 + 0.5, 0, 1); halo = np.exp(-np.maximum(r - R, 0) / 0.018) * 0.7 * (r >= R)
    out, al = np.clip(mix(rgb('6FBCFF'), img, a), 0, 1), np.maximum(a, halo)
    # the path of the station: a ring that leans, behind the ball at the top and before it at the bottom, brighter where the station has just been
    lean = math.radians(-24); u, v = X * math.cos(lean) + Y * math.sin(lean), -X * math.sin(lean) + Y * math.cos(lean); A, B = 0.955, 0.25
    way = np.hypot(u / A, v / B); off = np.abs(way - 1) / np.hypot(u / A ** 2, v / B ** 2).clip(1e-3) * way; ang = np.arctan2(-v / B, u / A); behind = (v > 0) & (r < R)
    here = math.radians(52); trail = np.exp(-((ang - here) % (2 * math.pi)) / 2.4)
    line = np.exp(-(off / 0.0075) ** 2) * (0.35 + 0.65 * trail) * ~behind; soft = np.exp(-(off / 0.026) ** 2) * 0.35 * trail * ~behind
    k2 = np.clip(line + soft, 0, 1); out = mix(out, rgb('FFE3A6'), k2); al = np.maximum(al, k2)
    cx, cy = A * math.cos(here), -B * math.sin(here); sx, sy = cx * math.cos(lean) - cy * math.sin(lean), cx * math.sin(lean) + cy * math.cos(lean)
    q = np.hypot(X - sx, Y - sy); star = np.clip(np.exp(-(q / 0.020) ** 2) * 1.6 + 0.55 * np.exp(-(q / 0.062) ** 2), 0, 1); out = mix(out, rgb('FFFBEA'), star); al = np.maximum(al, star)
    save('planet_space', np.concatenate([out, al[..., None]], -1))

for w in WHAT: globals()[w]()
