#!/usr/bin/env python3
"""Genesis Lab — realistic miniature edition. Run with Python 3, no packages.

Author in mm, Y up, -Z forward. GLB and island_height use metres. Shore assets
share one pivot and receive their 29 mm lift from MicroWorld, never from here.
The pipeline is independent of generate_models.py and never reads production meshes.
"""
import argparse
import json
import math
import random
import struct
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
RECIPES = HERE.parent / "app/src/main/assets/data/elements_recipes.json"
PI, TAU, sin, cos = math.pi, math.tau, math.sin, math.cos
O, X, Y, Z = (0, 0, 0), (1, 0, 0), (0, 1, 0), (0, 0, 1)
GOLD, BRONZE, DARK, COPPER = "FFD378", "B67B37", "192438", "EA8652"
TIMBER, BARK, STONE, LIGHT, IVORY = "AC6738", "593125", "827E79", "FFBA54", "FFF2CF"
UNLIT = "KHR_materials_unlit"
# metallic, roughness, seamless tile, nominal tile size (mm), alpha
PBR = {
    "sea":     (.04, .14, "ripples", 76, 1),
    "brass":   (.74, .26, "brushed", 38, 1),
    "snow":    (0, .46, "frost", 29, 1),
    "granite": (.06, .58, "gneiss", 42, 1),
    "soil":    (0, .88, "loam", 49, 1),
    "leaf":    (0, .52, "lichen", 21, 1),
    "wood":    (0, .66, "oak", 27, 1),
    "tile":    (.02, .39, "pantile", 16, 1),
    "coat":    (0, .88, "silk", 20, 1),
    "cloud":   (0, .88, "vapour", 31, 1),
    "glass":   (.04, .11, "frost", 36, .24),
    "gem":     (.08, .14, "frost", 38, .68),
    "flame":   (.02, .31, "frost", 24, 1),
    "opal":    (.18, .21, "frost", 32, 1),
    "window":  (0, .29, None, 1, 1),
    "molten":  (0, .36, None, 1, 1),
    "corona":  (.06, .24, None, 1, 1),
    "scales":  (.04, .25, "scales", 12, 1),
    "mist":    (0, .88, "vapour", 60, .54),
    "rainbow": (0, 1, "vapour", 60, 1),
    "light":   (0, 1, None, 1, 1),
    "beam":    (0, 1, None, 1, 1),
    "stellar": (0, 1, "halo", 1, 1),
}
LIGHTS = {"light", "beam", "stellar", "rainbow"}
# Linear radiance on lit surfaces only. Unlit geometry uses its vertex hue
# directly, including the alpha falloff on the beacon and stars.
EMISSION = {
    "window": (.98, .41, .065), "molten": (.93, .085, .006),
    "corona": (1., .47, .075), "cloud": (.115, .14, .175),
    "flame": (.66, .045, .003),
    "snow": (.095, .115, .14), "brass": (.045, .02, .003),
}
FINE_TILES = {"brushed", "oak", "pantile", "ripples", "gneiss"}


def check(ok, message):
    if not ok:
        raise ValueError(message)


def add(a, b):
    return a[0]+b[0], a[1]+b[1], a[2]+b[2]


def sub(a, b):
    return a[0]-b[0], a[1]-b[1], a[2]-b[2]


def mul(a, f):
    return a[0]*f, a[1]*f, a[2]*f


def dot(a, b):
    return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]


def cross(a, b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])


def length(a):
    return math.sqrt(dot(a, a))


def unit(a):
    return mul(a, 1/length(a))


def lerp(a, b, t):
    return add(a, mul(sub(b, a), t))


def clamp(t):
    return min(1., max(0., t))


def smooth(a, b, x):
    t = clamp((x-a)/(b-a))
    return t*t*(3-2*t)


def rgb(c):
    return tuple(i/255 for i in bytes.fromhex(c)) if isinstance(c, str) else c


def shade(c, f):
    return tuple(clamp(v*f) for v in rgb(c))


def mix(a, b, t):
    return lerp(rgb(a), rgb(b), clamp(t))


def alpha(c, a):
    return (*rgb(c)[:3], a)


def linear(c):
    c = rgb(c)
    return tuple(v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4 for v in c[:3]) + (c[3:] or (1.,))


def bounds(points):
    axes = list(zip(*points))
    return list(map(min, axes)), list(map(max, axes))


def metres(p):
    return struct.unpack("<3f", struct.pack("<3f", *mul(p, .001)))


def around(n, start=0):
    return [start+TAU*i/n for i in range(n)]


def edges(loop):
    return zip(loop, loop[1:]+loop[:1])


def polar(r, a, y=0):
    return r*cos(a), y, r*sin(a)


def circle(p, r, n, phase=0, u=X, v=Z):
    return [add(p, add(mul(u, r*cos(a)), mul(v, r*sin(a)))) for a in around(n, phase)]


def frame(t):
    u = unit(cross(t, X if abs(t[0]) < .85 else Z))
    return u, cross(u, t)


# Periodic value noise: each octave wraps at lattice boundaries. PNG samples
# modulate sRGB reflectance in linear space after the glTF texture decode.
def png_chunk(name, data):
    return struct.pack(">I", len(data))+name+data+struct.pack(">I", zlib.crc32(name+data))


TILES = {}


def texture(name):
    if name in TILES:
        return TILES[name]
    rng = random.Random("Genesis M6 "+name)
    n = 256 if name in FINE_TILES else 128
    grids = {s: [rng.uniform(-1, 1) for _ in range(s*s)] for s in (4, 8, 16, 32, 64)}

    def noise(u, v, s):
        x, y = u*s, v*s
        i, j = math.floor(x), math.floor(y)
        f, g = smooth(0, 1, x-i), smooth(0, 1, y-j)
        def row(k):
            a = (k % s)*s
            return (1-f)*grids[s][a+i % s]+f*grids[s][a+(i+1) % s]
        return (1-g)*row(j)+g*row(j+1)

    raw = bytearray()
    for y in range(n):
        raw.append(0)
        for x in range(n):
            u, v = (x+.5)/n, (y+.5)/n
            a, b, c, d, e = [noise(u, v, k) for k in grids]
            grit = rng.uniform(-1, 1)
            f = .52*a+.28*b+.17*c+.1*d+.07*e
            if name == "halo":
                t = math.hypot(u-.5, v-.5)
                raw.extend((255, 255, 255, round(255*clamp(math.exp(-70*t*t)+.22*math.exp(-18*t*t)-.003))))
                continue
            if name == "brushed":
                value = 241+7*sin(71*TAU*v+.42*a)+10*noise(u,v*12,8)+5*b+3*grit
            elif name == "oak":
                grain = sin(TAU*(13*v+1.3*a+.5*b+.12*c))
                value = 230+19*f+11*grain-38*max(grain,0)**9+6*sin(59*TAU*v+7*f)+6*grit
            elif name == "pantile":
                t = (v*5) % 1
                roll = cos(8*TAU*u)
                value = 231+17*roll-22*max(0,-roll)**6-52*smooth(.11,0,t)+16*t+11*f+5*grit
            elif name == "ripples":
                crest = cos(TAU*(7*v+1.1*f+u))
                crosswind = cos(TAU*(4*u-11*v+.78*b))
                value = 229+11*f+28*crest**12+16*crosswind**14+4*d
            elif name == "gneiss":
                seam = sin(4*TAU*v+6*f+1.4*c)
                value = 227+21*f+13*d+11*grit-31*abs(seam)**16+17*max(0,e)**4
            elif name == "lichen":
                value = 222+22*b+19*c+15*d+13*e+12*grit
            elif name == "silk":
                value = 239+7*f+8*noise(u, 5*v, 16)+4*grit
            elif name == "scales":
                t = (v*8) % 1
                r = (u*5+.5*(int(v*8) % 2)) % 1-.5
                value = 240-30*(abs(t+.9*r*r-.78) < .09)+9*f
            elif name == "frost":
                value = 247+8*f+3*d
            elif name == "vapour":
                value = 242+17*f+4*d
            else:
                value = 229+26*f+15*d+11*e+11*grit
            # Quantise the fine monochrome grain before lossless PNG compression.
            step = 3 if name in FINE_TILES else 1
            g = max(0, min(255, step*round(value/step)))
            raw.extend((g, g, g))
    header = struct.pack(">IIBBBBB", n, n, 8, 6 if name == "halo" else 2, 0, 0, 0)
    data = (b"\x89PNG\r\n\x1a\n"+png_chunk(b"IHDR", header)
            +png_chunk(b"IDAT", zlib.compress(raw, 9))+png_chunk(b"IEND", b""))
    TILES[name] = data
    return data


class Mesh:
    """A smoothing group shares angle-weighted normals even across UV seams.
    Group 0 splits at every crease. Deduplication happens after normal averaging.
    """
    def __init__(self):
        self.faces = {}
        self.contacts = set()
        self.serial = 0
        self.meta = {}
        self.water_surface = None

    def group(self):
        self.serial += 1
        return self.serial

    def tri(self, a, b, c, colour, mat, out, group=0, uv=None):
        pts = (a, b, c)
        colors = colour if isinstance(colour, list) else [colour]*3
        normal = unit(cross(sub(b, a), sub(c, a)))
        if not uv:
            # Planar projection for cut stone, structural lumber and metal trim.
            axis = max(range(3), key=lambda i: abs(normal[i]))
            i, j = [(2, 1), (0, 2), (0, 1)][axis]
            size = PBR[mat][3]
            uv = [(p[i]/size, p[j]/size) for p in pts]
        if dot(normal, out) < 0:
            pts = (a, c, b)
            colors = [colors[0], colors[2], colors[1]]
            uv = [uv[0], uv[2], uv[1]]
        self.faces.setdefault(mat, []).append((pts, colors, group, uv))

    def quad(self, a, b, c, d, colour, mat, out, group=0, uv=None):
        colors = colour if isinstance(colour, list) else [colour]*4
        for i, j in [(1, 2), (2, 3)]:
            p = (a, b, c, d)
            self.tri(a, p[i], p[j], [colors[0], colors[i], colors[j]], mat, out, group,
                     [uv[0], uv[i], uv[j]] if uv else None)

    def cap(self, loop, c, mat, out):
        for i in range(1, len(loop)-1):
            self.tri(loop[0], loop[i], loop[i+1], c, mat, out)

    def points(self):
        return [p for faces in self.faces.values() for pts, *_ in faces for p in pts]

    def centre(self, radius):
        pts = self.points()
        mid = lerp(*bounds(pts), .5)
        scale = radius/max(length(sub(p, mid)) for p in pts)
        for mat, faces in self.faces.items():
            self.faces[mat] = [(tuple(mul(sub(p, mid), scale) for p in tri), *rest)
                               for tri, *rest in faces]

    def indexed(self):
        normals = {}
        for faces in self.faces.values():
            for tri, _, group, _ in faces:
                if not group:
                    continue
                for i, p in enumerate(tri):
                    a, b = sub(tri[i-1], p), sub(tri[i-2], p)
                    n = cross(b, a)
                    weight = math.atan2(length(n), dot(a, b))
                    key = group, p
                    normals[key] = add(normals.get(key, O), mul(unit(n), weight))
        normals = {key: unit(n) for key, n in normals.items()}
        # Very steep saddles can pull a weighted mean behind an adjacent
        # triangle. Bias just those shared normals toward its front hemisphere.
        for faces in self.faces.values():
            for tri, _, group, _ in faces:
                if not group:
                    continue
                a,b,c = tri
                face = unit(cross(sub(b,a),sub(c,a)))
                for p in tri:
                    n = normals[group,p]
                    if dot(n,face) < 0:
                        normals[group,p] = unit(add(n,mul(face,.065-dot(n,face))))
        # Keep the inner waterline planar under the island, but retain a fine
        # capillary-wave normal field in the earlier ocean-only stage.
        if self.water_surface is not None:
            for (group,p),n in normals.items():
                if group == self.water_surface:
                    x,_,z = p
                    a,b = cos(.115*x+.172*z),cos(.213*x-.079*z)
                    normals[group,p] = unit(add(n,(-.027*a-.021*b,0,-.04*a+.008*b)))
        for mat, faces in self.faces.items():
            lookup, ids, vertices, groups = {}, [], [], []
            for (a, b, c), colors, g, uv in faces:
                face = unit(cross(sub(b, a), sub(c, a)))
                for p, color, st in zip((a, b, c), colors, uv):
                    n = normals[g, p] if g else face
                    vertex = (metres(p), n, linear(color), st)
                    if vertex not in lookup:
                        lookup[vertex] = len(vertices)
                        vertices.append(vertex)
                    ids.append(lookup[vertex])
                groups.append(g)
            yield mat, vertices, ids, groups


def skin(m, rows, centres, colors, mat, smooth_sides=True, caps=True, closed=False):
    """Join circular/elliptic stations. Single-vertex ends are triangle fans."""
    n = max(map(len, rows))
    g = m.group() if smooth_sides else 0
    tile = PBR[mat][3]
    wraps = max(1, round(TAU*max(math.dist(row[0], p) for row, p in zip(rows, centres))/tile))
    distance = 0
    for i in range(len(rows) if closed else len(rows)-1):
        k = (i+1) % len(rows)
        lo, hi = rows[i], rows[k]
        step = math.dist(centres[i], centres[k])/tile
        for j in range(n):
            a, b = lo[j % len(lo)], lo[(j+1) % len(lo)]
            d, c = hi[j % len(hi)], hi[(j+1) % len(hi)]
            out = add(sub(lerp(a, b, .5), centres[i]), sub(lerp(c, d, .5), centres[k]))
            u, v = wraps*j/n, wraps*(j+1)/n
            st = [(u, distance), (v, distance), (v, distance+step), (u, distance+step)]
            tint = [colors[i], colors[i], colors[k], colors[k]]
            if a == b:
                m.tri(a, c, d, [tint[0], *tint[2:]], mat, out, g, [st[0], *st[2:]])
            elif c == d:
                m.tri(a, b, c, tint[:3], mat, out, g, st[:3])
            else:
                m.quad(a, b, c, d, tint, mat, out, g, st)
        distance += step
    if caps and not closed:
        for i, j in ((0, 1), (-1, -2)):
            m.cap(rows[i], colors[i], mat, sub(centres[i], centres[j]))


def lathe(m, p, profile, mat, n=12, smooth_sides=True, caps=True, phase=0):
    rows, centres, colors = [], [], []
    for y, r, c, *offset in profile:
        centre = add(p, (offset[0] if offset else 0, y, offset[1] if len(offset) > 1 else 0))
        rows.append(circle(centre, r, n, phase) if r else [centre])
        centres.append(centre)
        colors.append(c)
    skin(m, rows, centres, colors, mat, smooth_sides, caps)


def ell(m, p, radii, c, mat="soil", n=10, steps=6, top=None, rough=0, ang=0):
    rx, ry, rz = radii
    rows, centres, colors = [], [], []
    for j in range(steps+1):
        t = j/steps
        y, r = -ry*cos(PI*t), sin(PI*t)
        q = add(p, (0, y, 0))
        row = []
        for a in around(n):
            f = 1+rough*(.59*sin(3*a+4*t+p[0])+.41*cos(a*5-7*t+p[2]))
            x, z = rx*cos(a)*r*f, rz*sin(a)*r*f
            row.append(add(q, (x*cos(ang)-z*sin(ang), 0, z*cos(ang)+x*sin(ang))))
        rows.append(row if j and j < steps else [q])
        centres.append(q)
        colors.append(mix(shade(c, .79), top or shade(c, 1.1), t))
    skin(m, rows, centres, colors, mat)


def pipe(m, path, radii, color, mat, n=6, caps=True, rounded=True):
    rows = []
    u = None
    for i, (p, r) in enumerate(zip(path, radii)):
        axis = unit(sub(path[min(i+1, len(path)-1)], path[max(0, i-1)]))
        u = frame(axis)[0] if u is None else unit(sub(u, mul(axis, dot(axis, u))))
        rows.append(circle(p, r, n, 0, u, cross(u, axis)) if r else [p])
    skin(m, rows, path, color if isinstance(color, list) else [color]*len(path), mat, rounded, caps)


def rod(m, a, b, r, c, mat="wood", end=None, n=6, caps=True):
    pipe(m, [a, b], [r, r if end is None else end], c, mat, n, caps, mat not in ("wood", "brass"))


def ring(m, p, r, wire, color=GOLD, n=40, tilt=0, bank=0, sides=5, mat="brass"):
    u, v = (cos(bank), sin(bank), 0), (-sin(bank)*sin(tilt), cos(bank)*sin(tilt), cos(tilt))
    path = circle(p, r, n, 0, u, v)
    rows = [circle(q, wire, sides, 0, unit(sub(q, p)), cross(v, u)) for q in path]
    skin(m, rows, path, [color]*n, mat, True, False, True)
    return path


def block(m, p, size, c, mat="wood", yaw=0, roll=0):
    dx, dy, dz = mul(size, .5)
    u, v = polar(1, yaw), polar(1, yaw+PI/2)
    a, b = add(mul(u, cos(roll)), mul(Y, sin(roll))), sub(mul(Y, cos(roll)), mul(u, sin(roll)))
    basis = [mul(a, dx), mul(b, dy), mul(v, dz)]
    for i, axis in enumerate(basis):
        left, up = basis[i-2], basis[i-1]
        for s in (-1, 1):
            centre = add(p, mul(axis, s))
            pts = [add(centre, add(mul(left, k), mul(up, l))) for k, l in ((-1,-1),(1,-1),(1,1),(-1,1))]
            w, h = 2*length(left), 2*length(up)
            if i == 1 or (mat == "wood" and w < h):
                pts = pts[1:]+pts[:1]
                w, h = h, w
            if mat == "tile":
                pts = pts[1:]+pts[:1]
                w, h = h, w
            tile = PBR[mat][3]
            m.quad(*pts, c, mat, mul(axis, s), uv=[(0,0),(w/tile,0),(w/tile,h/tile),(0,h/tile)])


def casting(m, p, profile, n, phase=0):
    """Closed radial cross-section, hard shoulders and cylindrical UVs."""
    rows = [circle(add(p, (0, y, 0)), r, n, phase) for r, y, *_ in profile]
    for (lo, hi), ((r, y, c, mat), (s, h, *_)) in zip(edges(rows), edges(profile)):
        g = m.group()
        repeats = max(1, round(TAU*r/PBR[mat][3]))
        for i, (a, b) in enumerate(edges(lo)):
            j = (i+1) % n
            out = add(mul(unit(cross(Y, sub(b, a))), h-y), (0, r-s, 0))
            u, v = repeats*i/n, repeats*(i+1)/n
            t = math.hypot(s-r, h-y)/PBR[mat][3]
            m.quad(a, b, hi[j], hi[i], c, mat, out, g, [(u,0),(v,0),(v,t),(u,t)])


# ---- The island is a warped grid. Its centre columns follow the river, so
# banks, cataracts, stone footings and the shore all use the exported planes.
def patch_height(x, z, radius):
    hills = 36+4*sin(x*.064+z*.04)+3*cos(z*.085)+2*sin(x*.14-z*.053)
    ridge = max(176-1.49*math.hypot(x+35-.19*(z+83), z+83),
                143-1.45*math.hypot(x-63+.24*(z+69), z+69),
                115-1.12*math.hypot(x+3, 1.36*(z+105)))
    crags = 6*sin(x*.19+z*.07)+4*cos(x*.23-z*.19)+3*sin(z*.38)
    h = max(hills, ridge+crags, min(49, 102-1.08*math.hypot(x+116, z+6)),
            min(60-.22*z, 112-math.hypot(x-63, z-80)))
    h += 2.3*sin(.53*h)*smooth(54, 100, h)
    h = h+(13-h)*smooth(161, 194, radius)
    h = h+(1.35-h)*smooth(193, 215, radius)
    # Level benches match the ECS actor feet, beacon lens and chimney caps.
    for u, v, r, target in [(-102,65,30,59), (8,92,21,42.5), (5,111,15,42.5),
                             (150,71,22,56), (52,49,18,49), (99,92,18,41),
                             (-35,-83,7,175), (63,-69,4,141)]:
        h += (target-h)*smooth(r+17, r, math.hypot(x-u, z-v))
    return h


def river(z):
    # Within each pair of sections, interpolate X, half-width and bed level.
    knots = [(-214,0,4,0),(-122,4,4,97),(-92,15,5,109),(-77,17,5,102),
             (-69,15,5,100),(-63,12,5,76),(-45,7,5,66),(-38,8,5,64),
             (-32,12,6,46),(-10,-4,6,39),(20,-8,5,33),(52,-28,7,30),
             (80,-24,6,28),(110,-39,6,24),(127,-37,7,22),(146,-30,8,19),
             (173,-47,8,14),(195,-43,9,7),(213,-23,10,.05)]
    for (a, *l), (b, *r) in zip(knots, knots[1:]):
        if a <= z <= b:
            return lerp(l, r, (z-a)/(b-a))
    raise ValueError(z)


def landscape():
    grid, faces = [], []
    levels = [-213,-208,-201,-193,-185,-177,-169,-161,-153,-145,-137,-129,-121,
              -113,-105,-98,-92,-88,-83,-77,-72,-69,-63,-58,-52,-45,-38,-32,
              -26,-18,-10,-2,6,14,22,30,38,46,54,62,70,78,86,94,102,110,118,
              126,134,142,150,158,166,174,182,190,197,203,208,213]
    for z in levels:
        mid, w, bed = river(z)
        row = []
        for j in range(-24, 25):
            sign = -1 if j < 0 else 1
            shore = sign*math.sqrt(218**2-z*z)*(1+.026*sin(z*.064+sign)+.017*cos(z*.096-sign))
            t = max(0, (abs(j)-2)/22)
            bank = mid+sign*(w+5)
            x = bank+(shore-bank)*t if abs(j) >= 2 else mid+j*w
            r = math.hypot(x, z)
            radius = r+(215-math.hypot(shore, z))*t**5
            h = patch_height(x, z, radius)
            if z >= -92:
                if abs(j) <= 1:
                    h = bed+abs(j)*.3
                elif abs(j) == 2:
                    h = bed+min(9, max(2, (h-bed)*.45))*(1-smooth(189, 214, z))
            row.append(mul(metres((x, h, z)), 1000))
        if grid:
            prev = grid[-1]
            for j in range(len(row)-1):
                a, b, c, d = prev[j], prev[j+1], row[j+1], row[j]
                if abs(a[1]-c[1]) < abs(b[1]-d[1]):
                    faces.extend(((a,d,c), (a,c,b)))
                else:
                    faces.extend(((a,d,b), (b,d,c)))
        grid.append(row)
    return match_rain(grid,faces)


# MicroWorld.landing in shore-local mm. Lanes 0 and 11 deliberately fall at sea.
RAIN = [
    (-122,56,57),(-94,67,59),(-66,78,57),(-38,45,33),(-10,56,36),
    (18,67,45),(46,78,43),(74,45,50),(102,56,48),(130,67,55),
    (-158,-26,47),(-130,-15,49),(-102,-4,49),(-74,7,49),(-46,-26,91),(-18,-15,62),
    (10,-4,45),(38,7,46),(66,-26,81),(94,-15,50),(122,-4,34),(150,7,40)]


def match_rain(grid,faces):
    """Apply local radial corrections with unit interpolated response at each lane.
    Supports are disjoint. Pin the river, hoof pads and beacon platform.
    """
    fixed = {p for row in grid for p in row[23:26]}
    points = [p for row in grid for p in row if p not in fixed and
              all(math.hypot(p[0]-x,p[2]-z)>r for x,z,r in
                  [(-115,66,11),(-91,52,10),(12,81,10),(150,71,16)])]
    surface = Surface(faces)
    corrected = {}
    for x,z,h in RAIN:
        delta = h-surface.height(x,z)
        if abs(delta)<.00001:
            continue
        weights = {p:smooth(15,0,math.hypot(p[0]-x,p[2]-z)) for p in points
                   if math.hypot(p[0]-x,p[2]-z)<15}
        response = sum(weights.get(p,0)*w for p,w in surface.weights(x,z))
        check(response>.01,"rain constraint on fixed terrain")
        for p,f in weights.items():
            q = add(p,(0,delta*f/response,0))
            corrected[p] = mul(metres(q),1000)
    return ([[corrected.get(p,p) for p in row] for row in grid],
            [tuple(corrected.get(p,p) for p in tri) for tri in faces])


class Surface:
    """Piecewise affine Y query, accelerated by an XZ bin index."""
    def __init__(self, triangles):
        self.bins = {}
        for a, b, c in triangles:
            n = cross(sub(b, a), sub(c, a))
            check(n[1] > 0, "overturned terrain cell")
            lo, hi = bounds((a, b, c))
            for i in range(math.floor(lo[0]/12), math.floor(hi[0]/12)+1):
                for k in range(math.floor(lo[2]/12), math.floor(hi[2]/12)+1):
                    self.bins.setdefault((i, k), []).append((a, b, c, n))

    def weights(self, x, z):
        for a, b, c, n in self.bins.get((math.floor(x/12), math.floor(z/12)), ()):
            w = [((x-u[0])*(v[2]-u[2])-(z-u[2])*(v[0]-u[0]))/n[1]
                 for u, v in ((b,c),(c,a),(a,b))]
            if min(w) >= -1e-7:
                return zip((a,b,c),w)
        raise ValueError(f"outside island ({x:g}, {z:g})")

    def height(self, x, z):
        return sum(p[1]*w for p,w in self.weights(x,z))


GRID, TERRAIN = landscape()
SURFACE = Surface(TERRAIN)


def island_height(x, z):
    """Shore-local terrain height in metres, at metre coordinates."""
    return .001*SURFACE.height(x*1000, z*1000)


def seat(m, x, z):
    p = (x, 1000*island_height(x*.001, z*.001), z)
    m.contacts.add(p)
    return p


def footing(m, x, z, r, n=8, rise=1, c=STONE, mat="granite", rect=None, level=None):
    if rect:
        w, d = rect
        outline = [(x+i*w, 0, z+j*d) for i, j in ((-1,-1),(1,-1),(1,1),(-1,1))]
    else:
        outline = circle((x,0,z), r, n)
    # Cut each skirt at terrain edges. Sampling only its corners would bridge
    # small gullies and leave daylight underneath.
    feet = []
    for a, b in edges(outline):
        delta = sub(b, a)
        cuts = {0.}
        cells = set()
        for j in range(math.ceil(length(delta)/4)+1):
            q = lerp(a, b, j/math.ceil(length(delta)/4))
            for i in (-1,0,1):
                for k in (-1,0,1):
                    cells.update(SURFACE.bins.get((math.floor(q[0]/12)+i, math.floor(q[2]/12)+k), ()))
        for u, v, w, _ in cells:
            for start, end in ((u,v),(v,w),(w,u)):
                e, d = sub(end, start), sub(start, a)
                det = cross(delta, e)[1]
                if abs(det) > 1e-9:
                    t, s = cross(d, e)[1]/det, cross(d, delta)[1]/det
                    if 0 < t < 1 and 0 <= s <= 1:
                        cuts.add(t)
        for t in sorted(cuts):
            q = lerp(a, b, t)
            if t and (math.dist(q, b) < .002 or math.hypot(q[0]-feet[-1][0], q[2]-feet[-1][2]) < .002):
                continue
            feet.append(seat(m, q[0], q[2]))
    h = level if level is not None else max(q[1] for q in feet)+rise
    check(h > max(q[1] for q in feet), f"buried footing {x}, {z}")
    p = (x,h,z)
    roof = [(q[0],h,q[2]) for q in feet]
    for (a,b), (d,e) in zip(edges(feet), edges(roof)):
        m.quad(a,b,e,d,[shade(c,.62)]*2+[c]*2,mat,sub(d,p))
        m.tri(d,e,p,c,mat,Y)
    return p


def workbench(m):
    casting(m, O, [(324,0,DARK,"granite"), (335,5,BRONZE,"brass"), (335,9,GOLD,"brass"),
                   (332,11,"293850","granite"), (327,15,"122034","granite"),
                   (327,25,BRONZE,"brass"), (333,29,GOLD,"brass"), (333,31,"FFE4A0","brass"),
                   (329,34,"223249","granite"), (274,34,BRONZE,"brass"), (272,35,GOLD,"brass"),
                   (269,34,"35485F","granite"), (266,31,DARK,"granite"), (266,6,BRONZE,"brass"),
                   (271,0,"202830","granite")], 96)
    for r,w,c in ((325,.62,GOLD),(316,.49,GOLD),(281,.65,GOLD)):
        casting(m,O,[(r-w,33.9,c,"brass"),(r+w,34.04,c,"brass"),(r,34.42,c,"brass")],96)
    for i, a in enumerate(around(144)):
        size = 11 if i%6 == 0 else 7 if i%3 == 0 else 3.4
        p = polar(324-size*.5,a,34.15)
        u, v = polar(size/2,a), polar(.9 if i%3==0 else .48,a+PI/2)
        m.quad(sub(sub(p,u),v),add(sub(p,u),v),add(add(p,u),v),sub(add(p,u),v),
               GOLD if i%3==0 else BRONZE,"brass",Y)
    for index,a in enumerate(around(8)):
        p = polar(299,a,34)
        for i,b in enumerate(around(8,a)):
            q = add(p, polar((15 if i%4==0 else 25) if not i%2 else 9,b))
            for s in (-1,1):
                m.tri(q, add(p,polar(5.5,b+s*PI/4)), add(p,(0,2.7,0)),
                      GOLD if s>0 else BRONZE,"brass",Y)
        hue = ("39FFF2","FFAE42","82FF87","9AD8FF")[index%4]
        lathe(m,p,[(.5,5.4,BRONZE),(2.45,4.9,GOLD),(2.8,4.1,"FFF0B2")],"brass",8,False)
        lathe(m,p,[(2.8,4.1,hue),(4.4,2.8,hue),(4.95,0,"FFFFF4")],"light",8,False,False)
    trays = [polar(301,a,34) for a in around(8, PI/8)[:4]]
    m.meta["trayCentres"] = [metres(add(p,(0,5,0))) for p in trays]
    for p in trays:
        casting(m,p,[(24,0,BRONZE,"brass"),(27,2,BRONZE,"brass"),(26,5,GOLD,"brass"),
                     (22,4.82,"574130","brass"),(21,4,"B48049","brass"),(19,1,DARK,"granite"),
                     (19,0,DARK,"granite")],24)
        m.cap(circle(add(p,Y),19,24),"15243A","granite",Y)
        for i,t in enumerate(around(16)):
            if i%4 == 0:
                block(m,add(p,polar(16.5,t,1.55)),(6,1,3.8),GOLD,"brass",t)
                block(m,add(p,polar(17,t,2.08)),(5,.1,1.4),"7EFBE8","light",t)
            a,b = [add(p,polar(22.5,t+s*.013,4.89)) for s in (-1,1)]
            m.tri(a,b,add(p,polar(25.5,t,5)),DARK,"granite",Y)


def ocean(m):
    n = 96
    g, last, old = m.group(), [(0,29,0)]*n, ["092D79"]*n
    m.water_surface = g
    rings = [20,43,66,89,110,130,149,166,179,191,201,206,211,215,219,223,228,234,240,247,253,259,264]
    for r in rings:
        row, colors = [], []
        for a in around(n):
            x, _, z = polar(r,a)
            wave = .55*sin(.24*x+.18*z)+.34*cos(.12*x-.32*z)+.16*sin(29*a+r*.65)
            y = 29+wave*smooth(201,214,r)*smooth(265,258,r)
            shoal = smooth(62,215,r)*smooth(265,215,r)
            depth = clamp(shoal+.055*sin(7*a+.11*r)+.04*wave)
            c = mix("103D9B","008FD1",smooth(0,.53,depth))
            c = mix(c,"31F3D8",smooth(.43,1,depth))
            row.append((x,y,z))
            colors.append(shade(c,1+.08*wave))
        for j in range(n):
            k = (j+1)%n
            pt = [last[j],last[k],row[k],row[j]]
            tints = [old[j],old[k],colors[k],colors[j]]
            if r == rings[0]:
                m.tri(*pt[1:],tints[1:],"sea",Y,g)
            else:
                m.quad(*pt,tints,"sea",Y,g)
        last,old = row,colors
    lathe(m,O,[(0,242,"081C51"),(6,258,"0E3B80"),(17,265,"0B64A8"),(29,264,"103D9B")],
          "sea",n,caps=False)
    m.cap(circle(O,242,n),"193E4A","granite",mul(Y,-1))
    rng = random.Random(787)
    for i,a in enumerate(around(64)):
        r = 217+6*sin(a*9)+rng.uniform(0,8)
        span = rng.uniform(.035,.12)
        pts = []
        for j in range(5):
            t = j/4
            w = .08+sin(PI*t)*rng.uniform(.4,1.5)
            p = [polar(r+s*w+1.8*sin(6*t),a+t*span,30.13+.18*sin(t*PI)) for s in (-1,1)]
            if pts:
                m.quad(*pts,*reversed(p),mix("6AF2E5","FCFFFA",rng.random()),"cloud",Y)
            pts = p
    m.meta.update(waterline=.029, radius=.265)


def bridge(m):
    ends = [footing(m,x,124,0,rect=(4,8),rise=1.4) for x in (-58,-16)]
    def deck(t):
        return add(lerp(*ends,t),(0,3+30*t*(1-t),0))
    for i in range(11):
        l, r = deck(i/11),deck((i+1)/11)
        # Arch voussoirs, a deeper springing at the abutments.
        loops = []
        for p in (l,r):
            d = 3.2+3.6*(abs(p[0]+37)/21)**3
            loops.append([add(p,(0,y,z)) for y,z in [(0,-7.6),(0,7.6),(-d,7.6),(-d,-7.6)]])
        centre = add(lerp(l,r,.5),(0,-1.5,0))
        color = shade("B5AA95",.92+.085*sin(i*8))
        for (a,b),(d,e) in zip(edges(loops[0]),edges(loops[1])):
            m.quad(a,b,e,d,color,"granite",sub(lerp(a,b,.5),centre))
        block(m,add(lerp(l,r,.5),(0,.85,0)),(math.dist(l,r)-.16,1.7,17),
              shade("B08156",1+.12*sin(i*12)),"wood",0,math.atan2(r[1]-l[1],r[0]-l[0]))
    for s in (-1,1):
        path = []
        for i in range(7):
            q = add(deck(i/6),(0,0,s*7))
            block(m,add(q,(0,5,0)),(1.4,10,1.4),BARK)
            path.append(add(q,(0,9.4,0)))
        pipe(m,path,[.92]*7,TIMBER,"wood",4,True,False)


def island(m):
    rng = random.Random(207)
    g = m.group()
    def tint(q):
        x,h,z = q
        f = .5+.26*sin(.08*x+.04*z)+.15*cos(.22*z-.079*x)+.09*sin(.39*x)
        c = mix("196944","A3CD50",f)
        c = mix(mix("75523B","F2CF8C",smooth(1,9,h)),c,smooth(10,25,h))
        rock = mix("354255","AB9B85",.32+f*.38+.22*cos(.56*h))
        c = mix(c,rock,smooth(55,92,h+f*14-8))
        snow = (130 if x < 30 else 106)+10*sin(.17*x+.13*z)+4*cos(z*.38)
        return mix(c,"FFFEFB",smooth(snow-7,snow+4,h))
    # Emit terrain first in each primitive. Read-back reconstructs the surface
    # from precisely these indexed triangles, independent of the modelling grid.
    for a,b,c in TERRAIN:
        n = unit(cross(sub(b,a),sub(c,a)))
        cliff = n[1] < .66 and min(a[1],b[1],c[1]) > 17
        colors = [tint(q) for q in (a,b,c)]
        if cliff:
            colors = [mix(col,"646472",.45*smooth(117,79,q[1])) for q,col in zip((a,b,c),colors)]
        mat = "snow" if min(min(col) for col in colors)>.72 else "granite" if cliff else "soil"
        m.tri(a,b,c,colors,mat,Y,g,[(x/42,(z+.67*h)/42) for x,h,z in (a,b,c)])
    m.meta["terrainFaces"] = {k:len(v) for k,v in m.faces.items()}
    coast = GRID[0]+[r[-1] for r in GRID[1:-1]]+GRID[-1][::-1]+[r[0] for r in GRID[-2:0:-1]]
    rim = m.group()
    for a,b in edges(coast):
        u,v = [(x*.993,-1.9,z*.993) for x,_,z in (a,b)]
        m.quad(a,b,v,u,["BAA584"]*2+["614C3C"]*2,"soil",sub(lerp(a,b,.5),(0,a[1],0)),rim)
        m.tri(u,v,(0,-1.9,0),"665041","soil",mul(Y,-1))
    wet = m.group()
    last = None
    for row in GRID:
        if row[24][2] < -92.01:
            continue
        strip = [add(q,(0,.62 if i!=24 else .99,0)) for i,q in enumerate(row) if 23<=i<=25]
        if last:
            for j in (0,1):
                a,b,d,e = last[j],last[j+1],strip[j],strip[j+1]
                colors = ["78FBE0","0789BD"] if not j else ["0789BD","74F4DF"]
                if a[1]-d[1] > 9:
                    colors = ["ECFFFF","A4DFDF"]
                    for k in range(5):
                        base = lerp(d,e,k/5)
                        ell(m,add(base,(0,.7,1)),(1.7,rng.uniform(1,3),2.6),"ECF9F7","cloud",5,3)
                    for k in (.21,.64):
                        rod(m,add(lerp(a,b,k),(0,.4,.4)),add(lerp(d,e,k),(0,.5,.6)),.52,
                            "F1FFFF","cloud",.86,4,False)
                m.quad(a,b,e,d,colors+colors[::-1],"sea",Y,wet,[(x/15,(z-h)/23) for x,h,z in (a,b,e,d)])
        last = strip
    # Across the lip and out into foam at the mouth of the river.
    mouth = [(x*1.17,-.48,220) for x,_,_ in last]
    for j in range(2):
        m.quad(last[j],last[j+1],mouth[j+1],mouth[j],
               ["B9E3DE","B9E3DE","E4F2E9","D5E8DE"],"sea",Y,wet)
    for j in range(7):
        q = lerp(mouth[0],mouth[2],(j+.5)/7)
        ell(m,add(q,(0,.85,-2.7+sin(2*j))),(2.45,.96,1.82),"DCFAF5","cloud",5,2)
    # Basalt shelves and talus, interspersed with smaller river pebbles.
    for i in range(93):
        if i < 34:
            z = rng.uniform(-74,191)
            x,w,_ = river(z)
            x += rng.choice((-1,1))*(w+rng.uniform(.5,4))
            r = rng.uniform(1.25,3.1)
        elif i < 63:
            x,z = rng.choice([(-103,-96),(112,-64),(-68,-39),(100,-112)])
            x,z = x+rng.uniform(-21,21),z+rng.uniform(-30,30)
            r = rng.uniform(3.5,9.5)
        else:
            a = rng.choice([.54,2.11,2.91,3.8,5.9])+rng.uniform(-.12,.12)
            x,_,z = polar(rng.uniform(187,202),a)
            r = rng.uniform(1.9,5.5)
        color = rng.choice(["746E63","9B9284","635F59"])
        outline = [(x+r*cos(a)*(1.27+.19*sin(i+a*3)),z+r*.92*sin(a)) for a in around(6,i)]
        base = [seat(m,u,v) for u,v in outline]
        # Follow the gradient instead of extruding the highest point of a steep footprint.
        y = SURFACE.height(x,z)
        centre = (x,y,z)
        crown = (x,y+r*.84,z)
        shoulder = [add(lerp(point,crown,.075),(0,r*.33,0)) for point in base]
        rim = m.group()
        cap = m.group() if max(abs(q[1]-y) for q in base)>r else rim
        for (a,b),(d,e) in zip(edges(base),edges(shoulder)):
            out = sub(lerp(a,b,.5),centre)
            m.quad(a,b,e,d,[shade(color,.61)]*2+[color]*2,"granite",(out[0],0,out[2]),rim)
            m.tri(d,e,crown,[color,color,shade(color,1.16)],"granite",Y,cap)
    bridge(m)


def tree(m, p, h, seed, broad=False, detail=True):
    rng = random.Random(seed)
    def q(x,y,z):
        return add(p,mul((x,y,z),h))
    bend = rng.uniform(-.07,.07)
    pipe(m,[p,q(bend,.29,.03),q(.02,.55,-.035),q(-.03,.86,.01)],
         [h*.055,h*.041,h*.026,h*.01],["503B2A",BARK,TIMBER,"846949"],"wood",5,False)
    base = rng.choice(["086049","126A44","246334"]) if not broad else rng.choice(["78A932","439347"])
    for j,a in enumerate(around(5 if detail else 3,seed)):
        t = j/(4 if detail else 2)
        side = (.16 if broad else .12)*(1-.42*t)
        centre = q(side*cos(a),(.56 if broad else .38)+(.28 if broad else .4)*t,side*sin(a))
        start = q(bend*(1-t),(.35 if broad else .25)+.36*t,0)
        pipe(m,[start,add(lerp(start,centre,.57),(0,-.037*h,0)),centre],
             [.025*h,.017*h,.008*h],BARK,"wood",4,False)
        r = (.205 if broad else .174)*(1-.28*t)
        color = shade(base,.84+.39*t+rng.uniform(-.08,.09))
        if broad:
            ell(m,centre,mul((r,r*.87,r*.94),h),color,"leaf",7,4,shade(color,1.32),.23,a)
        else:
            lathe(m,centre,[(-h*.108,0,shade(color,.58)),(-h*.06,r*h,color),
                            (h*.021,.84*r*h,shade(color,1.1),h*.025),
                            (h*.14,.38*r*h,shade(color,1.24)),(h*.236,0,shade(color,1.32),-h*.03)],
                  "leaf",7,phase=a)
    if detail:
        # Small asymmetric sprays around the main crown break the tier silhouette.
        for j,a in enumerate(around(4,seed+.61)):
            f = .45+.081*j
            w = .192-.016*j
            offshoot = q(w*cos(a),f,w*sin(a))
            ell(m,offshoot,mul((.119,.112 if broad else .141,.095),h),
                shade(base,1.02+.06*j),"leaf",5,3,shade(base,1.39),.27,a)
        ell(m,q(0,.8,0),mul((.138,.219,.145),h),shade(base,1.08),"leaf",7,4,shade(base,1.4),.2)


def forest(m):
    rng = random.Random(231)
    sites = [(-151,43),(-130,56),(-74,80),(-59,100),(-57,57),(-99,120),(-146,-61),
             (-116,-76),(32,4),(60,11),(94,7),(136,6),(136,-38),(150,-83),(99,-126),(-44,19)]
    for i,(x,z) in enumerate(sites):
        h = rng.uniform(34,57)
        p = footing(m,x,z,h*.057,5,.48,BARK,"wood")
        tree(m,p,h,28+i,i%3==1)


def blade(m, a, b, width, axis, c, tip, mat="leaf", arch=.22, count=5):
    # Cambered leaf/feather with a shared midrib and tapering edges.
    along = unit(sub(b,a))
    u = unit(cross(along,axis))
    v = unit(cross(u,along))
    g = m.group()
    last = None
    for j in range(count+1):
        t = j/count
        w = width*(sin(PI*t)**.72 if 0<j<count else .018)
        q = add(lerp(a,b,t),mul(v,arch*width*sin(PI*t)))
        row = [add(q,mul(u,-w)),add(q,mul(v,.26*w)),add(q,mul(u,w))]
        color = mix(c,tip,t)
        if last:
            for i in (0,1):
                m.quad(last[i],last[i+1],row[i+1],row[i],[old,old,color,color],mat,v,g,
                       [(i*.5,(j-1)/count),((i+1)*.5,(j-1)/count),((i+1)*.5,t),(i*.5,t)])
        last,old = row,color


def flowers(m):
    rng = random.Random(122)
    for x,z in [(-113,90),(-82,153),(25,154),(81,139),(-78,38),(119,38)]:
        for a in around(4,rng.random()):
            u,v = x+10*cos(a),z+9*sin(a)
            p = footing(m,u,v,.63,3,.25,"4D723E","leaf")
            q = add(p,polar(2,a,rng.uniform(11,20)))
            rod(m,p,q,.56,"567932","leaf",.38,3,False)
            blade(m,lerp(p,q,.3),add(lerp(p,q,.69),polar(5,a)),1.5,Y,"406135","839348",count=2)
            c = rng.choice(["EDBC51","CD644F","DDD4FF","F4EBDD","AC86CD"])
            for t in around(5,a):
                l,r = [add(q,polar(3.9,t+s*.46,1.2)) for s in (-1,1)]
                tip = add(q,polar(5,t,2.6))
                m.quad(q,l,tip,r,["A86736",c,shade(c,1.13),c],"coat",Y,m.group())
            ell(m,add(q,(0,.7,0)),(1.6,1.2,1.6),"EFB147","soil",5,2)


def quartz(m,p,r,h,a,c):
    lean = polar(h*.23,a)
    rows,centres = [],[]
    for j,(t,k) in enumerate(((0,.76),(.15,1),(.72,.92),(.84,.76),(1,0))):
        q = add(p,add((0,h*t,0),mul(lean,t)))
        centres.append(q)
        rows.append(circle(q,r*k,6,a+.5) if k else [q])
    skin(m,rows,centres,["302157",shade(c,.69),c,mix(c,"F8EFFF",.45),"F6ECFF"],"gem",False)
    # A second, narrow crystal sits inside the transparent cut, following its lean.
    if h >= 32:
        lathe(m,p,[(h*t,r*w,col,lean[0]*t,lean[2]*t) for t,w,col in
                   ((.09,0,c),(.52,.62,mix(c,"FFFFFF",.77)),(.89,0,"FFF7FF"))],"light",5,False)


def crystals(m):
    for x,z,s in [(-162,77,1),(-126,130,.73),(125,130,.86),(173,-20,.74)]:
        for j,a in enumerate(around(4,x)):
            r = (6-j*.7)*s
            p = footing(m,x+7*s*cos(a),z+7*s*sin(a),r,6,.48,"665D69")
            quartz(m,p,r,(48-j*7)*s,a,"AD58F7" if j%2==0 else "52C4F3")


# ---- Masonry, carpentry and small light sources
def cottage(m, p, s, roof, yaw=0, chimney=None):
    def pos(x,y,z):
        return add(p,mul(add(polar(x,yaw,y),polar(z,yaw+PI/2)),s))
    def box(x,y,z,w,h,d,c,mat="wood",angle=0):
        block(m,pos(x,y,z),mul((w,h,d),s),c,mat,yaw,angle)
    box(0,6.5,0,19,13,14,"E4D3B6","soil")
    for sign in (-1,1):
        a,b,c = pos(-9.5,13,7*sign),pos(9.5,13,7*sign),pos(0,20.4,7*sign)
        m.tri(a,b,c,"E0C6A0","soil",polar(sign,yaw+PI/2))
        box(sign*5.5,16.45,0,14.4,1.55,18,roof,"tile",-sign*.663)
        box(sign*10.8,11.96,0,1.1,1.5,18.3,BARK)
        box(sign*8.85,6.4,7.08,1.3,13.1,1.02,BARK)
        box(sign*5.6,7.1,7.16,4.55,5.8,.72,BARK)
        box(sign*5.6,7.1,7.57,3.62,4.82,.28,LIGHT,"window")
        box(sign*5.6,7.1,7.76,.46,5,.28,BARK)
        box(sign*5.6,7.65,7.8,3.7,.44,.28,BARK)
        box(sign*9.65,7.1,0,.45,4.4,3.5,"FFA637","window")
    rod(m,pos(0,20.8,-9.4),pos(0,20.8,9.4),1.12*s,shade(roof,1.18),"tile",n=8)
    for sign in (-1,1):
        box(sign*5.45,16.16,9.02,14.1,.92,.83,TIMBER,"wood",-sign*.663)
        box(sign*5.6,7.1,-7.1,3.5,4.7,.36,LIGHT,"window")
    box(0,12.5,7.34,19.2,1.25,1,BARK)
    box(0,4.6,7.16,4.5,9.2,.8,TIMBER)
    box(0,15.6,7.16,2.6,2.55,.3,"FFD076","window")
    q = chimney or pos(-5,25,-2)
    block(m,add(q,(0,-5*s,0)),mul((3.4,10,3.3),s),"948474","granite",yaw)
    block(m,add(q,(0,-.7*s,0)),mul((4.1,1.4,4),s),"634F40","granite",yaw)


def village(m):
    for x,z,s,a,c,cap in [(27,73,1.02,.45,"DA5026",None),(52,49,1.18,.22,"B53920",(45.1,80.5,46.4)),
                          (87,57,1.05,-.42,"38516A",None),(99,92,.93,-.67,"F06B31",(97.2,66.4,86.5)),
                          (49,109,.82,.25,"C94723",None)]:
        p = footing(m,x,z,13.1*s,8,1.4,"91836F")
        cottage(m,p,s,c,a,cap)
    # A ramp terminates in a longer piled jetty, with two mooring lamps.
    landing = footing(m,52,153,0,rect=(11,3),level=41)
    def ramp(z):
        return 17.8+(landing[1]-17.8)*clamp((196-z)/40)
    for i in range(-2,17):
        z = 166+4.4*i
        h = ramp(z)
        pitch = -.526 if z < 196 else 0
        block(m,(52,h,z),(4.93 if pitch else 4.27,1.8,22),
              shade("A77E57",1+.09*sin(i*4)),"wood",PI/2,pitch)
    for s in (-1,1):
        x = 52+s*9
        for z in (166,179.2,192.4,205.6,218.8,232):
            h = ramp(z)
            p = footing(m,x,z,1.44,5,.35,BARK,"wood") if z < 207 else (x,-3,z)
            rod(m,p,(x,h+4,z),1.6,BARK,"wood",1.45,5)
            rod(m,(x,h+2,z),(x,h+3,z),1.65,BRONZE,"brass",n=5)
        # Weathered rope between the bollards, sagging under its own weight.
        for z in (205.6,218.8):
            path = [(x,21.6-2.6*sin(PI*j/4),z+13.2*j/4) for j in range(5)]
            pipe(m,path,[.39]*5,"CBAD7E","wood",4,False)
        p = (x,18.7,218.8)
        lathe(m,p,[(0,1.8,DARK),(3,1.2,DARK),(16,.6,DARK),(17,2.7,BRONZE)],"brass",6,False)
        lathe(m,p,[(17,2,LIGHT),(21,2.25,"FFEFCE")],"light",6)
        lathe(m,p,[(21,3,DARK),(24,.45,BRONZE)],"brass",6,False)
        for a in around(4):
            q = add(p,polar(2.25,a,17))
            rod(m,q,add(q,(0,4,0)),.34,DARK,"brass",n=4,caps=False)


def lighthouse(m):
    p = footing(m,150,71,15,12,level=58.5)
    def q(h):
        return add(p,(0,h,0))
    # Stepped red and limewashed masonry courses with narrow mortar reveals.
    for j in range(12):
        y = 4.85*j
        r = 13-j*.48
        c = "D5341D" if j//3%2 else "F4E9D4"
        lathe(m,p,[(y,r,c),(y+4.53,r-.44,c),(y+4.85,r-.48,shade(c,.7))],
              "soil",16,caps=False)
    for h in (12,36,50):
        block(m,add(q(h),(0,0,13-h*.1)),(3.3,5.8,1.3),DARK,"brass")
        block(m,add(q(h),(0,0,13.72-h*.1)),(2.3,4.6,.5),LIGHT,"light")
    lathe(m,p,[(58.2,7.35,DARK),(60.7,12.4,BRONZE),(62.6,12.4,DARK)],"brass",16,False)
    lathe(m,p,[(63,7,"A9D3E2"),(75,7,"D1EBEB")],"glass",12,caps=False)
    lathe(m,p,[(63,3.7,"ED9F46"),(68,5.4,"FFEEBA"),(70,5.4,"FFFFE7"),(75,3.6,LIGHT)],"window",12)
    for a in around(8):
        for r,h,w in ((7.2,12.6,.51),(11.4,5.2,.38)):
            v = add(q(62.5),polar(r,a))
            rod(m,v,add(v,(0,h,0)),w,DARK,"brass",n=4,caps=False)
    ring(m,q(67.6),11.4,.52,GOLD,16,sides=4)
    ring(m,q(65.1),11.4,.31,DARK,16,sides=4)
    lathe(m,p,[(75,10,DARK),(76.5,10,COPPER),(83,3.5,"9A5941"),(84,1.6,GOLD),(88,0,BRONZE)],
          "brass",12,False)
    # Dynamic rotating beam is driven in MicroWorld.kt (lantern_sweep); omit static baked beam.


def city(m):
    for i,(x,z,h,r) in enumerate([(-140,-12,46,10),(-118,-22,69,12),(-98,-12,53,8),
                                  (-129,12,31,9),(-94,15,37,8),(-148,10,24,6)]):
        p = footing(m,x,z,r+1,8,1.3)
        c = "D0C4AB" if i%2 else "ACAE9E"
        lathe(m,p,[(0,r,c),(h*.59,.8*r,c),(h*.64,r,STONE),(h*.7,r,"C3B89E")],"soil",8,False)
        lathe(m,p,[(h*.7,1.09*r,"464F52"),(.78*h,.67*r,"586561"),(h,0,"829590")],"tile",8,False)
        for a in around(8,PI/8):
            base = add(p,polar(r*.827,a,h*.43))
            block(m,base,(r*.17,h*.16,r*.22),LIGHT,"light",a)
        rod(m,add(p,(0,h-1,0)),add(p,(0,h+4,0)),.86,GOLD,"brass",0,5)
    for j in range(9):
        a,b = PI*j/9, PI*(j+1)/9
        l,r = [(-111.5+17.5*cos(t),61+10*sin(t),13.5+1.5*cos(t)) for t in (a,b)]
        d = sub(l,r)
        block(m,lerp(l,r,.5),(length(d),4.7,6),shade("BEB09C",1-.08*(j%2)),"granite",
              .085,math.atan2(d[1],math.hypot(d[0],d[2])))


def flames(m,p,s,detail=8):
    for i,(x,z,r,h,dx) in enumerate(((0,0,16,62,8),(-11,4,10,44,-8),(10,5,9,39,5),
                                    (0,11,7.5,34,-4),(3,-10,9,48,8))):
        mat = "corona" if i == 3 else "light" if i == 0 else "flame"
        profile = [(0,0,"A13416",0),(.13,.86,"EA440B",-.12),(.31,1,"FFA715",.15),
                   (.53,.72,"FF7813",.39),(.71,.43,"FA4105",-.16),(.86,.26,"F96815",.15),
                   (1,0,"D03D0D",1)]
        if i == 0:
            profile = [(t,k,mix("FF4B06","FFEF7A",sin(PI*t)**2),d) for t,k,c,d in profile]
        if i == 3:
            profile = [(t,k,mix("FFB32C","FFF0AB",sin(PI*t)),d) for t,k,c,d in profile]
        lathe(m,add(p,mul((x,0,z),s)),[(t*h*s,k*r*s,c,d*dx*s) for t,k,c,d in profile],
              mat,detail)


def campfire(m):
    p = footing(m,5,111,14,12,level=47,c="594B3F")
    lathe(m,p,[(.15,8.9,"841607"),(1.2,8,"EE3206"),(2.2,0,"FFAC21")],"molten",12)
    for a in around(8):
        ell(m,add(p,polar(6.4,a,1.64)),(1.9,1.2,1.6),"FF600B","light",5,2,"FFE368")
    for i,a in enumerate(around(11)):
        ell(m,add(p,polar(11.3,a,2.1)),(3.4,2.4,3.6),shade(STONE,.91+.16*sin(i*3.4)),
            "granite",6,3,rough=.21,ang=a)
    for a in around(3):
        rod(m,add(p,polar(9,a,2)),add(p,polar(8,a+PI+.64,5)),2.1,"653926","wood",1.9,6)
    # Living 3D sculpted flames are driven dynamically in MicroWorld.kt via LivingFlameRig.


def volcano(m):
    p = footing(m,-35,-83,17,12,level=176,c="4D4642")
    casting(m,p,[(17,0,"4A3A37","granite"),(14,6,"392F2A","granite"),
                 (10,9,"8A3A26","granite"),(8,5,"CA3010","molten"),(8,0,DARK,"granite")],16)
    m.cap(circle(add(p,(0,7,0)),9,16),"FFB932","corona",Y)
    for i,path in enumerate([[(-45,-73),(-56,-62),(-53,-48),(-66,-31),(-61,-17),(-74,1)],
                             [(-30,-70),(-21,-57),(-28,-42),(-21,-33)]]):
        points = [(x,0,z) for x,z in path]
        q = add(p,polar(10,2.34 if not i else 1.23,9.35))
        line = [add(p,(0,7.4,0)),q,add(p,polar(17,2.34 if not i else 1.23,1))]
        # Offset along the slope normal so the hot thread clears steep rock.
        ground = []
        h = SURFACE.height
        for a,b in zip(points,points[1:]):
            for j in range(0 if a==points[0] else 1,8):
                x,_,z = lerp(a,b,j/7)
                normal = unit((h(x-2,z)-h(x+2,z),4,h(x,z-2)-h(x,z+2)))
                ground.append(seat(m,x,z))
                line.append(add(ground[-1],mul(normal,.85)))
        # Build a fissure skirt down to the actual ground, with a hot inner thread.
        for u,v,a,b in zip(ground,ground[1:],line[3:],line[4:]):
            m.quad(u,v,b,a,"B32907","molten",X)
        widths = [(1.37 if i else 2.04)*(1-.58*j/len(line)) for j in range(len(line))]
        pipe(m,line,widths,"ED3610","molten",5)
        hot = [add(q,(0,.88*r,0)) for q,r in zip(line[:3],widths)]
        hot.extend(add(q,mul(unit(sub(q,u)),r*.94)) for q,u,r in zip(line[3:],ground,widths[3:]))
        pipe(m,hot,[r*.43 for r in widths],"FFE065","corona",4)


# ---- Wildlife. Animals face -Z. Hoof pads, not the torso, define Y=0.
def deer(m):
    tawny, cream, brown = "AD7545","F3E5C6","70482E"
    ell(m,(0,30,3),(8.2,9.6,18.9),tawny,"coat",14,8,brown)
    ell(m,(0,31,-8),(7.3,10.1,8.5),cream,"coat",9,5,tawny)
    pipe(m,[(0,31,-8),(0,38,-11),(0,44,-14),(0,50,-16)],
         [7.5,6,4.55,4.1],[tawny,tawny,"93603A",brown],"coat",10,False)
    ell(m,(0,50,-17),(5.6,6.2,7.1),cream,"coat",10,6,tawny)
    pipe(m,[(0,50,-20),(0,48.6,-24),(0,48,-28)],[4.6,3.6,2.5],[tawny,cream,"C2A180"],"coat",8)
    ell(m,(0,48,-28.5),(2.6,1.8,1.45),"312925","gem",7,4)
    pipe(m,[(0,32,18),(0,36,22),(0,39,26)],[3.4,3.3,0],cream,"coat",7)
    for s in (-1,1):
        for rear in (False,True):
            z = 13 if rear else -9
            stride = s*(2.4 if rear else -2.9)
            ankle = (5.7*s,3,z+stride)
            joints = [(4.6*s,30,z),(5*s,23,z+(-3 if rear else .5)),
                      (5.3*s,15,z+(4 if rear else -1)+stride*.53),ankle]
            pipe(m,joints,[4 if rear else 3,3 if rear else 2,1.64,1.06],
                 [tawny,tawny,brown,cream],"coat",6,False)
            lathe(m,(ankle[0],0,ankle[2]),[(0,1.8,"332820"),(2,1.62,"443632"),(3.35,1.16,brown)],"coat",6)
        blade(m,(3*s,52,-16),(13.4*s,59,-12),2.65,Z,brown,cream,"coat")
        ell(m,(4.75*s,51,-20.4),(1.12,1.37,1.16),"211F19","gem",6,4)
        ell(m,(5.38*s,51.52,-21),(.35,.35,.35),IVORY,"coat",4,2)
        for i in range(5):
            ell(m,((7.86-.13*i)*s,32+i%2,3*i),(1,1,1.25),cream,"coat",4,2)
        antler = [(3.2*s,54,-16),(5*s,59,-14),(8*s,62,-11),
                  (12*s,65,-9),(15*s,69,-9),(16*s,72,-11)]
        pipe(m,antler,[1.52,1.3,1.1,.9,.56,0],[brown,brown,TIMBER,"B89161","D9C49C",IVORY],"coat",6)
        for i in (1,2,3):
            u = antler[i]
            pipe(m,[u,add(u,(s*.5,3,-1)),add(u,(s*1.7,7,-4))],[.81,.59,0],
                 [TIMBER,"CBAA77",IVORY],"coat",4,False)


def bird(m):
    snow, pearl, ink = "FFFAF1","ACBAC7","394047"
    ell(m,(0,0,-1),(3.95,3.7,10.4),snow,"coat",10,6,pearl)
    ell(m,(0,1.6,-9),(3.13,3.18,4.1),snow,"coat",9,5)
    pipe(m,[(0,1.2,-12),(0,1.3,-15),(0,.48,-16.5)],[1.43,.82,0],"D19C42","coat",6)
    for s in (-1,1):
        ell(m,(2.67*s,2.4,-10.65),(.69,.69,.79),"24252A","gem",5,3)
        def q(x,y,z):
            return s*x,y,z
        blade(m,q(.7,1,-2),q(19.5,6.8,-.5),5.94,Y,pearl,snow,"coat",.32,8)
        for j in range(8):
            t = j/7
            blade(m,q(12-8*t,5.25-4*t,-3+6*t),q(28-15*t,7.1-4*t*t,1.6+9*t),
                  2-.69*t,Y,pearl,ink if j<4 else snow,"coat",.57,5)
        for j in range(3):
            blade(m,q(1,0,4),q(5-2*j,.85,14+j*.9),1.84,Y,pearl,snow,"coat",count=4)


def fish(m):
    # Curved cross-sections and mottled dorsal markings of a Kohaku koi.
    rows,centres = [],[]
    for z,r,h in [(-20,0,0),(-18,3.2,3.5),(-15,5.1,5.8),(-11,6.4,7.2),
                  (-6,6.75,8.15),(-2,6.46,8),(3,5.1,6.92),(8,3.3,4.64),(12,1.5,2.3)]:
        p = (1.4*sin(z*.14),0,z)
        centres.append(p)
        rows.append([add(p,(r*cos(a),h*sin(a),0)) for a in around(16)] if r else [p])
    g = m.group()
    def pigment(p):
        x,y,z = p
        f = sin(.41*z+.24*x)+.51*sin(.69*x-.21*z)+.15*y
        return mix("F1E8D3","D64621",smooth(.42,.97,f))
    for i,(lo,hi) in enumerate(zip(rows,rows[1:])):
        for j in range(16):
            a,b = lo[j%len(lo)],lo[(j+1)%len(lo)]
            d,c = hi[j],hi[(j+1)%16]
            pts = [a,b,c,d] if a!=b else [a,c,d]
            out = sub(lerp(c,d,.5),centres[i+1])
            uv = [(j/16,i/7),((j+1)/16,i/7),((j+1)/16,(i+1)/7),(j/16,(i+1)/7)]
            (m.quad if a!=b else m.tri)(*pts,[pigment(q) for q in pts],"scales",out,g,uv[-len(pts):])
    m.cap(rows[-1],"DEB179","scales",Z)
    for s in (-1,1):
        eye = (5.11*s-1.28,1.7,-14.3)
        ell(m,eye,(1.31,1.48,1.47),"D2B779","scales",7,4)
        ell(m,add(eye,(s*.74,.15,-.42)),(.9,1.04,1.1),"181E20","gem",6,3)
        blade(m,(5*s-1,0,-9),(12*s,-3,3),3.1,Y,"D47344",IVORY,"scales",.38,6)
        blade(m,(1.4,0,10),(4,s*8,24),3.31,X,"E7A052",IVORY,"scales",.46,6)
        blade(m,(1.4,0,11),(4,s*2,20),2.32,X,"DC8559",IVORY,"scales",.44,5)
    blade(m,(-1.1,7,-10),(1,6.7,6),3.63,X,"CC582E",IVORY,"scales",.51,6)


# ---- Weather and sky
def cumulus(m,p,s,seed):
    rng = random.Random(seed)
    # Flatten the blue shadow deck and stack round, ivory-lit turrets over it.
    # Tint by height within each puff to keep the highlights on their crowns.
    lobes = [(0,-.085,0,.88,.22,.46),(-.6,.012,0,.39,.27,.33),
             (.54,.04,-.04,.45,.32,.38),(-.17,.21,-.11,.48,.47,.42),
             (.22,.25,.045,.39,.37,.39),(-.29,.055,.22,.37,.29,.32),
             (.23,.025,.31,.31,.22,.25),(.61,-.035,.18,.23,.17,.2),
             (-.48,.12,-.22,.29,.27,.26)]
    tones = ["809CCA","A7BFDB","D2E2F1","ECF0F8","FFF6E5","FFEECB","FFF8E6"]
    for j,(x,y,z,rx,ry,rz) in enumerate(lobes):
        n = 12 if j in (0,3,4) else 9
        phase = rng.random()*TAU
        rows,centres = [],[]
        for k in range(7):
            t = PI*k/6
            q = add(p,mul((x,y-ry*cos(t),z),s))
            centres.append(q)
            rows.append([add(q,mul((rx*cos(a),0,rz*sin(a)),s*sin(t))) for a in around(n,phase)]
                        if 0<k<6 else [q])
        skin(m,rows,centres,tones,"cloud")


def clouds(m):
    for i,(x,y,z,r) in enumerate([(-119,-6,0,53),(0,11,-13,74),(123,-4,1,50)]):
        cumulus(m,(x,y,z),r,31+i)
    for i in range(12):
        p = ((i-5.5)*28,-14-(i*17)%16,(i%4)*4)
        rod(m,p,add(p,(1,-7-i%3,0)),.62,"C5E0E6","gem",.19,4)


def rainbow(m):
    palette = ["FF1A47","FF5500","FF9900","FFE600","00E676","00C2FF","4E6BFF","8A42FF","A038FF"]
    g = m.group()
    for j in range(44):
        def arc(k,l):
            a = PI*k/44
            r = 266-5.2*l
            return (r*cos(a),r*sin(a),2.8*sin(PI*l/8))
        def color(k,l):
            return alpha(palette[l], 1.0)
        for i in range(8):
            cells = [(j,i),(j+1,i),(j+1,i+1),(j,i+1)]
            m.quad(*(arc(*q) for q in cells),[color(*q) for q in cells],"rainbow",Z,g,
                   [(a/7,b/8) for a,b in cells])


def sun(m):
    ell(m,O,(30,30,30),"FF7511","corona",22,12,"FFF7C2")
    ring(m,O,34,1.06,GOLD,36,PI/2,sides=4)
    ring(m,O,31.2,.78,"FFBB32",36,PI/2,sides=4,mat="light")
    for i,a in enumerate(around(24)):
        axis = (cos(a),sin(a),0)
        rod(m,mul(axis,34),mul(axis,43 if i%3==0 else 38),2.12 if i%3==0 else 1.32,
            "FF9416" if i%3==0 else GOLD,"corona" if i%3==0 else "brass",0,5)


def moon(m):
    rows,centres,colors = [],[],[]
    for j in range(31):
        a = -PI/2+PI*j/30
        p = (16-43*cos(a),39*sin(a),0)
        centres.append(p)
        rows.append([add(p,(12*cos(a)*cos(b),0,8.6*cos(a)*sin(b))) for b in around(12)]
                    if 0<j<30 else [p])
        colors.append(mix("799BE6","FFF7DA",j/30))
    skin(m,rows,centres,colors,"opal")
    rim = [add(p,(11.6*sin(PI*j/30),0,0)) for j,p in enumerate(centres)]
    pipe(m,rim,[1.22*sin(PI*j/30) if 0<j<30 else 0 for j in range(31)],GOLD,"brass",4)
    for x,y,r in [(7,15,2.8),(19,-5,1.9),(8,-21,1.2)]:
        ell(m,(x,y,0),(r,r,r),IVORY,"light",6,3)
    m.centre(43)


def orbits(m):
    for i,(tilt,bank) in enumerate(((.32,.24),(-.47,-.28),(.27,-.39))):
        path = ring(m,O,349 if i<2 else 342,1.41 if i<2 else .96,[GOLD,COPPER,BRONZE][i],56,tilt,bank,4)
        for j in range(7):
            p = path[8*j+2*i]
            ell(m,p,(3.45,3.45,3.45),IVORY if j%3==0 else GOLD,"light" if j%3==0 else "brass",5,3)


def stars(m):
    rng = random.Random(1600)
    # Approximate black-body chromaticities, from late K to early B.
    colors = ["FFBD83","FFD1A8","FFE3C8","FFF1E4","FFF9F6","E5EEFF","CDDEFF","B9D2FF"]
    along = unit((.26,.14,-1))
    pole = unit(cross(along,(.39,1,.15)))
    high = cross(pole,along)
    for i in range(1600):
        a = rng.random()*TAU
        if i < 930:
            a += .46*cos(a)
            mid = add(mul(along,cos(a)),mul(high,sin(a)))
            lane = .029*sin(4*a)+.021*sin(11*a)+rng.choice([-.044,.044,.044])
            direction = unit(add(mid,mul(pole,rng.gauss(lane,.033 if i<700 else .14))))
        else:
            y = rng.uniform(-1,1)
            direction = polar(math.sqrt(1-y*y),a,y)
        u,v = frame(direction)
        r = (5+15*rng.random()**3) if i<700 else (8+27*rng.random()**5)
        c = shade(rng.choice(colors),rng.uniform(.58,.94) if i<700 else rng.uniform(.77,1))
        corners = [mul(unit(add(direction,add(mul(u,k*r/2160),mul(v,l*r/2160)))),2160)
                   for k,l in ((-1,-1),(1,-1),(1,1),(-1,1))]
        m.quad(*corners,c,"stellar",mul(direction,-1),uv=[(0,0),(1,0),(1,1),(0,1)])
    m.meta.update(starCount=1600,galacticBandCount=930,shellRadius=2.16)


# ---- Hand specimens. All receive the same final AABB centring and uniform
# scale, so the support sphere stays at 42 mm for every recipe alias.
def droplet(m):
    lathe(m,O,[(-33,0,"062A95"),(-31,10,"0056BE"),(-25,19,"008CE0"),(-16,24,"04B9EF"),
               (-6,25,"34DDFB"),(4,22,"0FD2EE"),(13,16,"09B7F4",1),
               (24,9,"64F6FF",3),(35,3,"B7E9F2",6),(44,0,"D8F7FC",8)],"gem",28)
    lathe(m,O,[(-26,0,"0741BD"),(-20,9,"008CEF"),(-10,13,"21E6FD"),
               (1,10,"87FFFD"),(19,0,"F1FFFF",2)],"light",12)
    for p,r in [((-22,15,-2),4.6),((24,6,7),3.3),((-15,26,-1),2.2)]:
        ell(m,p,(r,.99*r,r),"51F5FF","opal",8,5)


def earth(m):
    ell(m,(0,-5,0),(32,23,28),"82472E","granite",18,10,"EBA25E",.18)
    ell(m,(0,12,0),(22,7.6,20),"227444","leaf",12,5,"99DA42",.12)
    for i,a in enumerate(around(8)):
        q = polar(20,a,6+4*sin(a*2))
        ell(m,q,(13,8,11),["428528","218449","95BD30"][i%3],"leaf",7,4,rough=.19,ang=a)
    for i,a in enumerate(around(4)):
        blade(m,(0,12,0),polar(14,a,27+i*3),6,Y,"12723A","C1F452",count=8)


def wind(m):
    for j in range(5):
        path,rad = [],[]
        for i in range(22):
            t = i/21
            a = 2.64*PI*t+j*TAU/5
            path.append(add(polar(8+22*t**1.65,a,60*t-30),(5*sin(5*t),0,0)))
            rad.append((2.47 if j%2==0 else 1.15)*sin(PI*t)**.6 if i and i<21 else 0)
        pipe(m,path,rad,[mix("009BBD","D9FFF7",i/21) for i in range(22)],
             "opal" if j%2==0 else "light",5)
    for j,a in enumerate(around(3)):
        p = polar(22,a,8*j-3)
        blade(m,p,add(p,polar(14,a+PI/2,9)),3.6,Y,"168952","ABEC55")


def lightning(m):
    cumulus(m,(0,20,0),30,32)
    branches = [[(3,18,0),(-8,1,2),(0,3,2),(-13,-19,4),(-5,-16,4),(-19,-41,5)],
                [(-1,4,1),(9,-3,0),(8,-9,0),(21,-20,4)],[(-11,-17,4),(-22,-19,7),(-27,-31,8)]]
    for i,path in enumerate(branches):
        for j,(a,b) in enumerate(zip(path,path[1:])):
            r = (3.15 if not i else 1.46)*(1-j/len(path))
            rod(m,a,b,r,"FFF375" if not i else "35BEFF","corona" if not i else "light",0 if j==len(path)-2 else r*.91,6)
    for i in range(4):
        p = (-16+i*10,11,-7)
        rod(m,p,add(p,(1,-10,1)),.75,"A1CAD4","gem",.18,4)


def seed_island(m):
    lathe(m,O,[(-26,0,"423E37"),(-21,14,"625044"),(-13,25,"86786A"),(-9,29,"B59B77"),
               (-6,27,"D4B584"),(-4,24,"69B72C"),(-3,0,"23844A")],"soil",16)
    lathe(m,(-7,-3,-5),[(0,15,"449541"),(8,12,"737765"),(18,7,"938C82",2),
                         (24,3.5,"E3ECFF",1),(29,0,"FFFFFB",3)],"granite",14,False)
    tree(m,(9,-3,5),26,75,True,False)
    tree(m,(-14,-3,9),17,11,False,False)
    pipe(m,[(-5,6,5),(-2,-2,11),(-5,-2,21),(-4,-4,28),(-5,-13,29)],
         [1.6,2.1,2.2,2,1.1],"0FCEFE","sea",8)
    for a in around(5):
        ell(m,add((-5,-13,29),polar(1.9,a)),(1.6,1.4,1.5),"AFFAFF","cloud",5,3)


def plant(m):
    path = [(0,-32,0),(-3,-17,1),(2,3,0),(0,21,1),(5,33,0)]
    pipe(m,path,[2.6,2.14,1.84,1.1,.4],"328436","leaf",8)
    for i in range(8):
        a = i*2.4
        root = lerp(path[i//2],path[i//2+1],.5*(i%2))
        tip = add(root,polar(30-i*2,a,11+i*.45))
        w = 9-i*.47
        blade(m,root,tip,w,Y,"087235","9CEF56","leaf",.75,9)
        vein = [add(lerp(root,tip,j/5),mul(unit(sub(Y,mul(unit(sub(tip,root)),dot(unit(sub(tip,root)),Y)))),
                                              w*1.02*sin(PI*j/5))) for j in range(6)]
        pipe(m,vein,[.53,.45,.36,.25,.16,0],"D9FC80","leaf",4,False)
    ell(m,path[-1],(4,7,4),"E14645","opal",10,6,"FFD767")


def life(m):
    # Double helix with differentiated base pairs around an emerald seed.
    rails = []
    for sign in (-1,1):
        path = [polar(13*sign,2.9*PI*i/26,64*i/26-32) for i in range(27)]
        pipe(m,path,[2.18]*27,"0AE9D2" if sign==1 else GOLD,"gem" if sign==1 else "brass",6)
        rails.append(path)
    for j in range(1,26,2):
        a,b = rails[0][j],rails[1][j]
        rod(m,a,b,.86,"FFE695" if j%4==1 else "4AFDF4","light",n=5,caps=False)
    ell(m,O,(8,11,8),"00B064","gem",12,7,"9CFF8B")
    ell(m,O,(4.5,7.5,4.5),"19EC60","light",8,5,"FFFFAC")


def hourglass(m):
    lathe(m,O,[(-30,14,"C6EBEF"),(-27,16,"B6D8DD"),(-22,16,"CDDAD3"),
               (-13,11,"D2EAE6"),(-5,3.5,"DEF5EF"),(-1,1.65,"ABD3D5"),(1,1.65,"ABD3D5"),
               (5,3.5,"DEF5EF"),(13,11,"D2EAE6"),(22,16,"CDDAD3"),(27,16,"B6D8DD"),
               (30,14,"C6EBEF")],"glass",20)
    for s in (-1,1):
        y = 32*s
        lathe(m,(0,y,0),[(-2,20,BRONZE),(-1,22,GOLD),(1,22,BRONZE),(2,20,GOLD)],
              "brass",16,False)
        # Inlaid hour marks are readable when viewed from above.
        for i,a in enumerate(around(12)):
            block(m,polar(15,a,34.1*s),(5 if i%3==0 else 2.7,.28,1.2),DARK,"brass",a)
    for a in around(3,.25):
        q = polar(19.4,a)
        lathe(m,q,[(-30,2.3,BRONZE),(-24,1.32,GOLD),(-3,1.3,GOLD),(0,2.3,"B6FFFF"),
                   (3,1.3,GOLD),(24,1.32,GOLD),(30,2.3,BRONZE)],"brass",7,False)
    lathe(m,O,[(-30,12,"BA5C17"),(-25,14.7,"F5A625"),(-23,14.2,"FFCD44"),(-15,0,"FFE685")],"soil",14)
    lathe(m,O,[(1,.7,"B4884A"),(13,9.4,"FFB119"),(19,13.1,"FFDB52")],"soil",14)
    rod(m,(0,-16,0),(0,3,0),.68,"FFDB54","light",n=5)


def amethyst(m):
    ell(m,(0,-23,0),(27,9,24),"635B56","granite",12,6,"968588",.26)
    quartz(m,(0,-22,0),11,60,1.8,"9831F9")
    for i,a in enumerate(around(7)):
        quartz(m,polar(16,a,-22),8-i*.37,38+10*cos(4*a),a,"7521EA" if i%2 else "D166FF")


def hamlet(m):
    lathe(m,O,[(-20,0,"574735"),(-15,22,"766655"),(-11,31,"968873"),(-7,30,"69A730")],"soil",14)
    cottage(m,(-7,-7,5),1.46,"EB5924",.14)
    cottage(m,(12,-7,-10),.89,"32556F",-.49)
    tree(m,(18,-7,6),26,41,False,False)


def polaris(m):
    ring(m,O,25,1.46,GOLD,32,PI/2,sides=4)
    for j,a in enumerate(around(16)):
        r = 38 if not j%4 else 24 if not j%2 else 15
        u,v = (cos(a),sin(a),0),(-sin(a),cos(a),0)
        q = mul(u,r)
        pts = [add(mul(u,5),mul(b,3.35)) for b in (v,Z,mul(v,-1),mul(Z,-1))]
        for left,right in edges(pts):
            m.tri(left,right,q,GOLD if j%2==0 else BRONZE,"brass",sub(left,mul(u,5)))
    ell(m,O,(9,9,9),"FF9033","corona",14,8,IVORY)
    for a in around(4,PI/4):
        ell(m,(25*cos(a),25*sin(a),0),(3,3,3),"4BD9FF","opal",7,4,"F4FFFF")


def cosmos(m):
    ell(m,O,(14,14,14),"240986","gem",16,9,"8B45EF")
    ell(m,O,(9,9,9),"4510F4","light",10,6,"62F3FF")
    for i,(tilt,bank) in enumerate(((.13,.39),(.96,-.44),(-.58,-1.12))):
        track = ring(m,O,23+5*i,1.26,GOLD if i!=1 else COPPER,24,tilt,bank,4)
        for j in range(2):
            r = 3+i-.6*j
            ell(m,track[(3+11*j+2*i)%24],(r,r,r),IVORY if not j else GOLD,
                "light" if not j else "brass",6,4)


def filigree(m,hue,tilt,bank,petals):
    """A gilded great circle and a scalloped wire meet at gem-set knots."""
    n = petals*6
    track = ring(m,O,32,1.32,GOLD,n,tilt,bank,4)
    pole = unit(cross(track[1],track[0]))
    path,rows,colors = [],[],[]
    for j,q in enumerate(track):
        t = TAU*j/n
        bow = .39*sin(petals*t/2)
        radial = add(mul(unit(q),cos(bow)),mul(pole,sin(bow)))
        centre = mul(radial,32)
        path.append(centre)
        meridian = sub(mul(pole,cos(bow)),mul(unit(q),sin(bow)))
        rows.append(circle(centre,.92,4,0,radial,meridian))
        colors.append(mix("FFE69F",hue,.45+.4*cos(petals*t)))
    skin(m,rows,path,colors,"brass",closed=True)
    for q in track[::6]:
        axis = unit(q)
        u,v = frame(axis)
        girdle = circle(mul(axis,33.1),2.95,4,PI/4,u,v)
        for a,b in edges(girdle):
            m.tri(a,b,mul(axis,29.6),GOLD,"brass",mul(axis,-1))
            m.tri(a,b,mul(axis,35.5),[hue,hue,IVORY],"light",axis)


def liquid(m):
    filigree(m,"37FFFE",.18,-.21,6)
    ell(m,O,(31,31,31),"0076E8","glass",18,10,"67FFEE")
    lathe(m,O,[(-29,0,"06227A"),(-26,12,"003DB6"),(-16,24,"007ED8"),(-4,29,"00BECF"),
               (1,29,"2CE5ED"),(2,0,"B3FFF5")],"sea",16)
    lathe(m,O,[(1,0,"006BD1"),(5,7,"009FFF"),(11,8,"0BEFFF"),(16,5,"83FFFF"),
               (24,0,"F1FFFF",3)],"light",10)
    for p,r in [((-12,7,10),4.3),((15,9,2),5.1),((14,19,0),2.75),((-13,15,-8),3)]:
        ell(m,p,(r,r,r),"6AEFFF","gem",7,4)


def stone(m):
    filigree(m,"FFAC24",.32,.17,4)
    # Broken basalt geode with an exposed honey-coloured crystal heart.
    lathe(m,O,[(-30,0,"332846"),(-25,16,"50435A"),(-16,25,"794747"),
               (-9,29,"C47739"),(-6,29,"472F47"),(4,29,"44334F"),
               (12,25,"905233"),(14,20,"FFC15A")],"granite",14,False,False)
    ell(m,(0,12,0),(15,16,15),"FF6206","light",10,6,"FFE78A")
    for i,a in enumerate(around(9)):
        quartz(m,polar(18,a,9),6.7,10+6*(.5+.5*sin(4*a)),a,"FF902C" if i%2 else "FFCD59")


def ember(m):
    filigree(m,"FF5426",1.14,.32,6)
    ell(m,O,(31,31,31),"C61730","glass",16,9,"FF8128")
    flames(m,(0,-23,0),.77,7)
    for i,a in enumerate(around(7)):
        ell(m,polar(16,a,-14),(7,5,6),"511529","granite",5,3,"FF5024",.2)


def mist(m):
    filigree(m,"C085FF",-.41,.48,4)
    ell(m,O,(31,31,31),"6930C8","glass",18,10,"D180FF")
    ell(m,O,(15,18,15),"5522D8","light",12,7,"F7B4FF")
    for j in range(2):
        line = [polar(23,.37*i+PI*j,-18+i*2) for i in range(19)]
        pipe(m,line,[4.3*sin(i*PI/18) if 0<i<18 else 0 for i in range(19)],
             [mix("8857FF","FFF3FF",i/18) for i in range(19)],"mist",6)


def bio(m):
    filigree(m,"91FF41",.21,.59,6)
    ell(m,O,(31,31,31),"008351","glass",16,8,"6AFD95")
    lathe(m,O,[(-29,0,"124734"),(-23,17,"12734C"),(-13,25,"67B327"),(-11,0,"A4ED3C")],"soil",14)
    tree(m,(0,-11,0),35,57,True,False)
    ell(m,(0,-3,0),(8,9,8),"48E428","light",10,5,"DEFF65")
    for a in around(6):
        blade(m,polar(9,a,-12),polar(22,a,1),5,Y,"078441","ACF638")


def metal(m):
    filigree(m,"73CDFF",PI/2,0,4)
    ell(m,O,(18,18,18),"0738CF","light",14,8,"8AECFF")
    for a in (0,PI/2):
        ring(m,O,25,2.2,"98CFFF" if a else GOLD,24,0,a,sides=5)
    for i,a in enumerate(around(16)):
        block(m,polar(27,a),(6,6,5),GOLD if i%2 else BRONZE,"brass",a)
    lathe(m,O,[(-26,4,BRONZE),(-22,6,GOLD),(-17,9,"BDD8F5"),(17,9,"BDD8F5"),
               (22,6,BRONZE),(26,4,GOLD)],"brass",10,False)


SCENES = {
    "workbench_ring":workbench, "world_ocean_disc":ocean, "world_island":island,
    "world_clouds_rain":clouds, "world_forest":forest, "world_creature_deer":deer,
    "world_bird":bird, "world_fish":fish, "world_village":village, "world_campfire":campfire,
    "world_lighthouse":lighthouse, "world_city":city, "world_volcano_lava":volcano,
    "world_rainbow":rainbow, "world_crystals":crystals, "world_flowers":flowers,
    "world_sun":sun, "world_moon":moon, "world_star_rings":orbits, "stars":stars,
}
PIECES = {
    "elem_water":droplet, "elem_fire":lambda m:flames(m,O,1,11), "elem_earth":earth,
    "elem_wind":wind, "elem_cloud":lambda m:cumulus(m,O,40,415), "elem_lightning":lightning,
    "elem_island":seed_island, "elem_plant":plant, "elem_life":life, "elem_hourglass":hourglass,
    "elem_sun":sun, "elem_moon":moon, "elem_crystal":amethyst, "elem_village":hamlet,
    "elem_star":polaris, "elem_cosmos":cosmos, "orb_liquid":liquid, "orb_stone":stone,
    "orb_flame":ember, "orb_mist":mist, "orb_bio":bio, "orb_metal":metal,
}
GROUNDED = {f"world_{k}" for k in ("island","forest","flowers","crystals","village",
                                     "lighthouse","city","volcano_lava","campfire")}


def catalog():
    groups = {}
    for row in json.loads(RECIPES.read_text(encoding="utf-8"))["elements"]:
        groups.setdefault(row["modelKey"],[]).append(
            {key:row[key] for key in ("id","primaryColor","accentColor","emissive")})
    check(groups.keys()==PIECES.keys() and len(groups)==22,"recipe modelKey mismatch")
    return groups


def build(key, groups):
    m = Mesh()
    if key in PIECES:
        PIECES[key](m)
        m.centre(42)
        owners = dict(orb_liquid="rain",orb_stone="rock",orb_flame="lava",orb_mist="steam",
                      orb_bio="forest",orb_metal="city")
        m.meta.update(elements=groups[key],radius=.042,palette=owners.get(key,groups[key][0]["id"]))
    else:
        SCENES[key](m)
    return m


# ---- glTF 2.0. Only core attributes and optional KHR_materials_unlit.
ATTRIBUTES = {"POSITION":"VEC3","NORMAL":"VEC3","COLOR_0":"VEC4","TEXCOORD_0":"VEC2"}
WIDTH = {"SCALAR":1,"VEC2":2,"VEC3":3,"VEC4":4}
SAMPLER = dict(magFilter=9729,minFilter=9987,wrapS=10497,wrapT=10497)


def material(name, texture_index):
    metal,rough,_,_,opacity = PBR[name]
    pbr = dict(baseColorFactor=[1,1,1,opacity],metallicFactor=metal,roughnessFactor=rough)
    if texture_index is not None:
        pbr["baseColorTexture"] = dict(index=texture_index,texCoord=0)
    result = dict(name=name,pbrMetallicRoughness=pbr)
    if name in EMISSION:
        result["emissiveFactor"] = list(EMISSION[name])
    if name in LIGHTS:
        result["extensions"] = {UNLIT:{}}
    if opacity < 1 or name in ("beam","stellar"):
        result["alphaMode"] = "BLEND"
    if name in ("stellar","beam","mist","rainbow","coat","scales","leaf","glass","sea","soil"):
        result["doubleSided"] = True
    return result


def encode(key, m, parts):
    blob = bytearray()
    views, accessors, materials, images, textures, primitives = [],[],[],[],[],[]
    tiles = {}

    def view(data, target=None):
        blob.extend(bytes(-len(blob)%4))
        obj = dict(buffer=0,byteOffset=len(blob),byteLength=len(data))
        if target:
            obj["target"] = target
        views.append(obj)
        blob.extend(data)
        return len(views)-1

    def accessor(values, kind):
        index = kind=="SCALAR"
        fmt = "<"+str(WIDTH[kind])+("H" if index else "f")
        data = b"".join(struct.pack(fmt,*v) for v in values)
        lo,hi = bounds(struct.iter_unpack(fmt,data))
        accessors.append(dict(bufferView=view(data,34963 if index else 34962),
                              componentType=5123 if index else 5126, count=len(values),
                              type=kind,min=lo,max=hi))
        return len(accessors)-1

    for name,vertices,ids,_ in parts:
        tile = PBR[name][2]
        if tile and tile not in tiles:
            tiles[tile] = len(images)
            textures.append(dict(sampler=0,source=len(images)))
            images.append(dict(name=tile,mimeType="image/png",bufferView=view(texture(tile))))
        materials.append(material(name,tiles.get(tile)))
        attrs = {attr:accessor(values,kind)
                 for (attr,kind),values in zip(ATTRIBUTES.items(),zip(*vertices))
                 if tile or attr!="TEXCOORD_0"}
        primitives.append(dict(attributes=attrs,indices=accessor([(i,) for i in ids],"SCALAR"),
                               mode=4,material=len(materials)-1))
    blob.extend(bytes(-len(blob)%4))
    doc = dict(asset=dict(version="2.0",generator="Genesis Lab / Realistic Miniatures M6"),
               scene=0,scenes=[dict(nodes=[0])],nodes=[dict(name=key,mesh=0)],
               meshes=[dict(name=key,primitives=primitives)],materials=materials,
               buffers=[dict(byteLength=len(blob))],bufferViews=views,accessors=accessors)
    doc["meshes"][0]["extras"] = dict(modelKey=key,units="m",**m.meta)
    if images:
        doc.update(images=images,samplers=[SAMPLER],textures=textures)
    if LIGHTS.intersection(m.faces):
        doc["extensionsUsed"] = [UNLIT]
    data = json.dumps(doc,separators=(",",":"),allow_nan=False).encode("utf8")
    data += b" "*(-len(data)%4)
    return (struct.pack("<4sIIII",b"glTF",2,28+len(data)+len(blob),len(data),0x4E4F534A)
            +data+struct.pack("<I4s",len(blob),b"BIN\0")+blob)


def verify_png(data,name):
    check(data[:8]==b"\x89PNG\r\n\x1a\n","bad PNG signature")
    offset = 8
    payload = bytearray()
    tags = []
    while offset<len(data):
        size,tag = struct.unpack_from(">I4s",data,offset)
        end = offset+8+size
        check(end+4<=len(data),"truncated PNG")
        chunk = data[offset+8:end]
        crc, = struct.unpack_from(">I",data,end)
        check(crc==zlib.crc32(tag+chunk),"PNG CRC mismatch")
        if tag==b"IHDR":
            w,h,bits,mode,comp,filt,interlace = struct.unpack(">IIBBBBB",chunk)
            side = 256 if name in FINE_TILES else 128
            check((w,h,bits)==(side,side,8) and mode in (2,6) and not(comp or filt or interlace),"bad IHDR")
        elif tag==b"IDAT":
            payload.extend(chunk)
        elif tag==b"IEND":
            check(size==0,"bad IEND")
        tags.append(tag)
        offset = end+4
    check(tags==[b"IHDR",b"IDAT",b"IEND"],"PNG chunk order")
    decoder = zlib.decompressobj()
    pixels = decoder.decompress(payload)+decoder.flush()
    stride = 1+w*(4 if mode==6 else 3)
    check(decoder.eof and not decoder.unused_data and len(pixels)==h*stride and
          not any(pixels[::stride]) and len(set(pixels))>3,"PNG pixels or scanlines")


def read_glb(raw):
    magic,version,size,n,tag = struct.unpack_from("<4sIIII",raw)
    check((magic,version,size,tag)==(b"glTF",2,len(raw),0x4E4F534A) and n%4==0,"GLB header")
    doc = json.loads(raw[20:20+n])
    size,tag = struct.unpack_from("<I4s",raw,20+n)
    data = raw[28+n:]
    check(tag==b"BIN\0" and size==len(data) and size%4==0,"BIN layout")
    check(doc["asset"]["version"]=="2.0" and doc["buffers"]==[dict(byteLength=size)],"buffer")
    check(doc["scene"]==0 and doc["scenes"]==[dict(nodes=[0])] and len(doc["meshes"])==1,"scene")
    blocks = []
    end = 0
    for view in doc["bufferViews"]:
        i,n = view["byteOffset"],view["byteLength"]
        check(view["buffer"]==0 and i%4==0 and i==end+(-end)%4 and 0<n<=size-i
              and not any(data[end:i]),"misaligned/overlapping bufferView")
        blocks.append(data[i:i+n])
        end = i+n
    check(size-end<4 and not any(data[end:]),"trailing bytes")
    check(doc["samplers"]==[SAMPLER] and len(doc["textures"])==len(doc["images"]),"texture sampler")
    used = set()
    for j,image in enumerate(doc["images"]):
        i = image["bufferView"]
        check(0<=i<len(blocks) and i not in used and image["mimeType"]=="image/png"
              and "uri" not in image and "target" not in doc["bufferViews"][i]
              and doc["textures"][j]==dict(source=j,sampler=0),"image binding")
        verify_png(blocks[i],image["name"])
        check(blocks[i]==texture(image["name"]),"unexpected tile payload")
        used.add(i)
    arrays = []
    for acc in doc["accessors"]:
        i,kind = acc["bufferView"],acc["type"]
        idx = kind=="SCALAR"
        fmt = "<"+str(WIDTH[kind])+("H" if idx else "f")
        check(0<=i<len(blocks) and i not in used and not acc.get("byteOffset",0)
              and acc["componentType"]==(5123 if idx else 5126)
              and doc["bufferViews"][i]["target"]==(34963 if idx else 34962)
              and len(blocks[i])==struct.calcsize(fmt)*acc["count"]>0,"accessor layout")
        rows = list(struct.iter_unpack(fmt,blocks[i]))
        check(all(math.isfinite(v) for row in rows for v in row),"nonfinite accessor")
        check(bounds(rows)==(acc["min"],acc["max"]),"accessor min/max")
        arrays.append(rows)
        used.add(i)
    check(len(used)==len(blocks),"unused bufferView")
    return doc,arrays


def verify_glb(raw,key,m,parts,surface):
    doc,arrays = read_glb(raw)
    check(doc["nodes"]==[dict(name=key,mesh=0)] and doc["meshes"][0]["name"]==key,"pivot")
    check(doc["meshes"][0]["extras"]==dict(modelKey=key,units="m",**json.loads(json.dumps(m.meta))),
          "missing contract data")
    prims = doc["meshes"][0]["primitives"]
    check(len(prims)==len(parts)==len(doc["materials"]),"material split")
    check(doc.get("extensionsUsed",[])==([UNLIT] if LIGHTS.intersection(m.faces) else []),"extensions")
    points,used,tiles = set(),set(),set()
    surface_faces,counts,normal_map = [],{},{}
    smooth_count,vertex_count,texture_tris = 0,0,0
    for k,(prim,(name,vertices,indices,groups)) in enumerate(zip(prims,parts)):
        attrs,ia = prim["attributes"],prim["indices"]
        mat = doc["materials"][k]
        tile = PBR[name][2]
        ti = None
        if tile:
            ti = mat["pbrMetallicRoughness"]["baseColorTexture"]["index"]
            check(0<=ti<len(doc["images"]) and doc["images"][ti]["name"]==tile,"wrong PBR tile")
            tiles.add(ti)
            texture_tris += len(groups)
        check(mat==material(name,ti) and prim["mode"]==4 and prim["material"]==k,"PBR factors")
        pbr = mat["pbrMetallicRoughness"]
        check("normalTexture" not in mat and all(0<=v<=1 for v in
              [*pbr["baseColorFactor"],pbr["metallicFactor"],pbr["roughnessFactor"],
               *mat.get("emissiveFactor",[])]),"unsupported normal map or invalid PBR factor")
        check(set(attrs)==(set(ATTRIBUTES) if tile else set(ATTRIBUTES)-{"TEXCOORD_0"}),"UV binding")
        for label,i in [*attrs.items(),("indices",ia)]:
            check(0<=i<len(arrays) and i not in used and doc["accessors"][i]["type"]==
                  ATTRIBUTES.get(label,"SCALAR"),"attribute reference")
            used.add(i)
        fields = {s:arrays[i] for s,i in attrs.items()}
        pos,normals = fields["POSITION"],fields["NORMAL"]
        ids = [v[0] for v in arrays[ia]]
        check(ids==indices and len(ids)==3*len(groups) and set(ids)==set(range(len(pos))),"index bounds")
        check(all(len(a)==len(vertices) for a in fields.values()),"attribute count")
        check(all(abs(length(n)-1)<2e-6 for n in normals),"unit normals")
        check(all(0<=v<=1 for c in fields["COLOR_0"] for v in c),"linear colors")
        for attr,values in fields.items():
            field = list(ATTRIBUTES).index(attr)
            fmt = "<"+str(WIDTH[ATTRIBUTES[attr]])+"f"
            check(all(value==struct.unpack(fmt,struct.pack(fmt,*v[field])) for value,v in zip(values,vertices)),
                  f"source mismatch {attr}")
        points.update(pos)
        counts[name] = len(groups)
        vertex_count += len(pos)
        terrain_count = m.meta.get("terrainFaces",{}).get(name,0)
        for j,g in enumerate(groups):
            abc = ids[j*3:j*3+3]
            a,b,c = [pos[i] for i in abc]
            n = cross(sub(b,a),sub(c,a))
            check(length(n)>1e-15 and len(set(abc))==3,f"{key}/{name}: degenerate face {j}")
            n = unit(n)
            if j < terrain_count:
                surface_faces.append(tuple(mul(p,1000) for p in (a,b,c)))
            for i in abc:
                check(dot(n,normals[i])>(0 if g else .9999),f"{key}/{name}: winding or crease {j}")
                if g:
                    check(normal_map.setdefault((g,pos[i]),normals[i])==normals[i],"normal seam")
            smooth_count += int(bool(g))
    check(len(used)==len(arrays) and len(tiles)==len(doc["images"]),"unused attribute/texture")
    if key=="world_island":
        check(len(surface_faces)==len(TERRAIN),"terrain triangles missing")
        surface = Surface(surface_faces)
        check(max(abs(surface.height(x,z)-h) for x,z,h in RAIN)<.01,"rain landing mismatch")
    lo,hi = bounds(points)
    limit = 2.17 if key=="stars" else .36
    check(all(-limit<=a<b<=limit for a,b in zip(lo,hi)),"invalid metres")
    if key in PIECES:
        check(abs(max(map(length,points))-.042)<1e-7 and length(add(lo,hi))<1e-7,"hand scale/centre")
    if key in ("workbench_ring","world_ocean_disc"):
        radii = [math.hypot(x,z) for x,_,z in points]
        inner,outer = (.266,.335) if key=="workbench_ring" else (0,.265)
        check(abs(min(radii)-inner)<1e-7 and abs(max(radii)-outer)<1e-7,"radial clearance")
    if key=="workbench_ring":
        for a in around(8,PI/8)[:4]:
            rim = set(map(metres,circle(polar(301,a,39),26,24)))
            check(rim<=points,"emitter socket offset")
    if key=="world_ocean_disc":
        flat = [y for x,y,z in points if math.hypot(x,z)<.201]
        check(flat and max(abs(y-.029) for y in flat)<1e-7,"waterline")
    if key=="stars":
        check(counts=={"stellar":3200} and all(abs(length(p)-2.16)<2e-7 for p in points),"star sphere")
    contacts = set(map(metres,m.contacts))
    check(bool(contacts)==(key in GROUNDED) and contacts<=points,"missing footing vertices")
    if key=="world_creature_deer":
        pads = [(x,z) for x,y,z in points if abs(y)<1e-9]
        check(len(pads)==24 and abs(lo[1])<1e-8,"hoof pads")
        for scale,degrees,dx,h,dz in [(1,120,-.102,.059,.065),(.7,140,.008,.0425,.092)]:
            a = math.radians(degrees)
            contacts.update((dx+scale*(x*cos(a)+z*sin(a)),h,dz+scale*(z*cos(a)-x*sin(a))) for x,z in pads)
    error = max((abs(y-.001*surface.height(x*1000,z*1000)) for x,y,z in contacts),default=0.)
    check(error<1e-5,f"{key} gap {error} m")
    total = sum(counts.values())
    glow = sum(counts.get(mat,0) for mat in LIGHTS)
    row = dict(file=key+".glb",triCount=total,pbrTris=total-glow,unlitTris=glow,
               smoothTris=smooth_count,creasedTris=total-smooth_count,texturedTris=texture_tris,
               vertices=vertex_count,textureCount=len(tiles),materialTris=counts,
               aabbMin=lo,aabbMax=hi,fileBytes=len(raw),contactCount=len(contacts),maxContactError=error)
    if key=="world_island":
        row["rainLandings"] = len(RAIN)
        row["maxRainError"] = max(abs(surface.height(x,z)-h) for x,z,h in RAIN)*.001
    return row,surface


def generate(out):
    groups = catalog()
    models,files = {},{}
    surface = None
    for key in [*SCENES,*PIECES]:
        m = build(key,groups)
        parts = list(m.indexed())
        raw = encode(key,m,parts)
        row,surface = verify_glb(raw,key,m,parts,surface)
        models[key] = row
        files[row["file"]] = raw
        print(f'{key:23s}  {row["triCount"]:5,d} tris  {len(raw)/1024:7.1f} KiB'
              f'  {row["textureCount"]} PNG  {row["contactCount"]:3d} contacts')
    check(len(models)==42 and groups.keys()<=models.keys(),"asset coverage")
    check(all(path.name in files for path in out.glob("*.glb")),"unexpected GLB in output directory")
    summary = {field:sum(r[field] for r in models.values()) for field in
               ("triCount","pbrTris","unlitTris","smoothTris","creasedTris","texturedTris",
                "vertices","textureCount","contactCount","fileBytes")}
    summary.update(uniqueTextureCount=len({PBR[name][2] for row in models.values()
                                            for name in row["materialTris"] if PBR[name][2]}),
                   modelCount=len(models),modelKeyCount=len(groups),elementCount=sum(map(len,groups.values())),
                   maxContactError=max(r["maxContactError"] for r in models.values()))
    manifest = dict(schemaVersion=1,units="m",summary=summary,models=models,
                    modelKeys={k:[e["id"] for e in v] for k,v in groups.items()})
    files["manifest.json"] = (json.dumps(manifest,indent=2,allow_nan=False)+"\n").encode("utf-8")
    size = sum(map(len,files.values()))
    check(52000<=summary["triCount"]<=78000 and size<8.8*1024**2,"triangle or file budget exceeded")
    # Validate the complete set before replacing anything. Never clear the directory.
    out.mkdir(parents=True,exist_ok=True)
    for filename,raw in files.items():
        path = out/filename
        check(not path.is_symlink(),f"refusing symlink: {path}")
        path.write_bytes(raw)
        disk = path.read_bytes()
        check(disk==raw,f"disk mismatch {filename}")
        if filename.endswith(".glb"):
            read_glb(disk)
        else:
            check(json.loads(disk)==manifest,"manifest mismatch")
    print(json.dumps(summary,indent=2))
    print(f"Verified {len(models)} GLBs + manifest: {size:,} bytes ({size/1024**2:.3f} MiB) in {out}")


if __name__=="__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,default=HERE/"realistic_models",help="output directory")
    generate(parser.parse_args().out)

