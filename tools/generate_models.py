#!/usr/bin/env python3
"""Genesis Lab | rebuild the 42 static models with Python 3, from any directory.

Design dimensions below are in millimetres. Public island_height and all GLB
attributes use metres, right handed, Y up, looking down -Z. No runtime transforms.
The island and its add-ons share a pivot. Put that pivot on the ocean waterline.
"""
import json
import math
import random
import struct
from pathlib import Path
from tempfile import TemporaryDirectory

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
OUTPUT = ASSETS / "models"
TAU = math.tau
sin, cos = math.sin, math.cos
O, X, Y, Z = (0, 0, 0), (1, 0, 0), (0, 1, 0), (0, 0, 1)
GOLD, LIGHT, BRASS, INK = "E7AC51", "FFE8A1", "996539", "163445"
ICE, JADE, LAMP = "B0FFFD", "26DCC2", "FFCB58"


def check(test, message):
    if not test:
        raise ValueError(message)


def add(a, b):
    return a[0]+b[0], a[1]+b[1], a[2]+b[2]


def sub(a, b):
    return a[0]-b[0], a[1]-b[1], a[2]-b[2]


def mul(a, s):
    return a[0]*s, a[1]*s, a[2]*s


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


def bounds(points):
    axes = list(zip(*points))
    return list(map(min, axes)), list(map(max, axes))


def rgb(c):
    if isinstance(c, str):
        return tuple(v / 255 for v in bytes.fromhex(c.lstrip("#")))
    return c


def mix(a, b, t):
    return lerp(rgb(a), rgb(b), t)


def shade(c, f):
    return tuple(min(1, v*f) for v in rgb(c))


def linear(c):
    return tuple(v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4 for v in rgb(c)[:3]) + (rgb(c)[3:] or (1.,))


def f32(p):
    return struct.unpack("<3f", struct.pack("<3f", *p))


def around(n, start=0):
    return [start+TAU*i/n for i in range(n)]


def edges(loop):
    return zip(loop, loop[1:]+loop[:1])


def circle(p, r, n, start=0, u=X, v=Z):
    return [add(p, add(mul(u, r*cos(a)), mul(v, r*sin(a)))) for a in around(n, start)]


class Mesh:
    """Triangle soup. 'out' is an independent outward witness used again on readback."""
    def __init__(self):
        self.faces = [[], []]
        self.contacts = []

    def tri(self, a, b, c, color, out, glow=False):
        colors = color if isinstance(color, list) else [color]*3
        if dot(cross(sub(b, a), sub(c, a)), out) < 0:
            b, c = c, b
            colors = [colors[0], colors[2], colors[1]]
        self.faces[int(glow)].append(((a, b, c), colors, out))

    def quad(self, a, b, c, d, color, out, glow=False):
        ca, cb, cc, cd = color if isinstance(color, list) else [color]*4
        self.tri(a, b, c, [ca, cb, cc], out, glow)
        self.tri(a, c, d, [ca, cc, cd], out, glow)

    def cap(self, loop, color, out, glow=False):
        for i in range(1, len(loop)-1):
            self.tri(loop[0], loop[i], loop[i+1], color, out, glow)

    def points(self):
        return [p for group in self.faces for tri, _, _ in group for p in tri]

    def fit(self, radius=None, size=None, bottom=False):
        pts = self.points()
        lo, hi = bounds(pts)
        origin = list(lerp(lo, hi, .5))
        if bottom:
            origin[1] = lo[1]
        if radius:
            scale = [radius/max(length(sub(p, origin)) for p in pts)]*3
        else:
            scale = [s/(b-a) if s else 1 for a, b, s in zip(lo, hi, size)]
        for group in self.faces:
            for i, (tri, colors, out) in enumerate(group):
                group[i] = ([tuple((v-o)*s for v, o, s in zip(p, origin, scale))
                             for p in tri], colors, tuple(v*s for v, s in zip(out, scale)))


def band(m, low, high, c, top=None, glow=False, axis=Y, variation=.08, alpha=None):
    """Connect parallel rings, including offset centres, tapers and polygonal tips."""
    n = max(len(low), len(high))
    for i in range(n):
        j = (i+1) % n
        a, b = (low[i], low[j]) if len(low) > 1 else low*2
        d, e = (high[i], high[j]) if len(high) > 1 else high*2
        normal = cross(axis, sub(b, a) if a != b else sub(e, d))
        # A stable alternating cut, independent of model generation order.
        f = 1+variation*sin(i*4.19+.8)
        l, h = shade(c, f), shade(top or c, f)
        if alpha is not None:
            l, h = (*l, alpha[0]), (*h, alpha[1])
        if a == b:
            m.tri(a, e, d, [l, h, h], normal, glow)
        elif d == e:
            m.tri(a, b, d, [l, l, h], normal, glow)
        else:
            m.quad(a, b, e, d, [l, l, h, h], normal, glow)


def lathe(m, p, profile, n=8, glow=False, phase=0, caps=True):
    """Sections are (height, radius, colour to next section [, dx, dz, twist])."""
    rings = []
    for row in profile:
        y, r, c = row[:3]
        dx, dz, turn = (list(row[3:])+[0]*3)[:3]
        q = add(p, (dx, y, dz))
        rings.append(circle(q, r, n, phase+turn) if r else [q])
    for i in range(len(rings)-1):
        band(m, rings[i], rings[i+1], profile[i][2], glow=glow)
    if caps:
        m.cap(rings[0], profile[0][2], mul(Y, -1), glow)
        m.cap(rings[-1], profile[-1][2], Y, glow)


def rod(m, a, b, r, c, end=None, n=5, glow=False, tip=None):
    axis = unit(sub(b, a))
    u = unit(cross(axis, X if abs(axis[0]) < .85 else Z))
    v = cross(u, axis)
    low = circle(a, r, n, 0, u, v)
    high = [b] if end == 0 else circle(b, end or r, n, 0, u, v)
    band(m, low, high, c, tip, glow, axis)
    m.cap(low, c, mul(axis, -1), glow)
    m.cap(high, tip or c, axis, glow)


def box(m, p, size, c, glow=False, yaw=0):
    w, h, d = mul(size, .5)
    corners = [(x*cos(yaw)-z*sin(yaw), 0, z*cos(yaw)+x*sin(yaw))
               for x, z in [(-w, -d), (w, -d), (w, d), (-w, d)]]
    a, b = [[add(add(p, v), (0, y, 0)) for v in corners] for y in [-h, h]]
    band(m, a, b, c, glow=glow, variation=0)
    m.cap(a, shade(c, .74), mul(Y, -1), glow)
    m.cap(b, shade(c, 1.06), Y, glow)


def gem(m, p, radii, c, high=None, n=7, rows=2, glow=False, phase=0):
    """Staggered latitude cuts give triangular facets and a coloured underbelly."""
    x, y, z = radii
    last = [add(p, (0, -y, 0))]
    base = shade(c, .68)
    for i in range(1, rows+2):
        t = i/(rows+1)
        h, r = -cos(math.pi*t), sin(math.pi*t)
        loop = [add(p, (x*r*cos(a), h*y, z*r*sin(a)))
                for a in around(n, phase-i*2.2/n)] if i <= rows else [add(p, (0, y, 0))]
        tint = mix(c, high or shade(c, 1.22), t**1.8)
        band(m, last, loop, base, tint, glow, variation=.065)
        last, base = loop, tint


def sweep(m, loops, centres, c, glow=False, closed=False, caps=True):
    """Sweep a convex cross section along a curved path, using local radial witnesses."""
    for i in range(len(loops) if closed else len(loops)-1):
        k = (i+1) % len(loops)
        for j, (a, b) in enumerate(edges(loops[i])):
            d, e = loops[k][j], loops[k][(j+1) % len(loops[k])]
            out = sub(lerp(a, b, .5), centres[i])
            tint = c(i, j) if callable(c) else c
            m.quad(a, b, e, d, tint, out, glow)
    if caps and not closed:
        for i, j in [(0, 1), (-1, -2)]:
            m.cap(loops[i], c(i, 0) if callable(c) else c, sub(centres[i], centres[j]), glow)


def ring(m, p, radius, width, c, n=24, tilt=0, bank=0, glow=False, sides=3):
    u = (cos(bank), sin(bank), 0)
    v = (-sin(bank)*sin(tilt), cos(bank)*sin(tilt), cos(tilt))
    w = cross(v, u)
    centres = circle(p, radius, n, 0, u, v)
    loops = [circle(q, width, sides, 0, unit(sub(q, p)), w) for q in centres]
    sweep(m, loops, centres, lambda i, j: shade(c, (1.1, .9, .74, 1)[j]), glow, True)
    return centres


def jewel(m, p, width, height, c, glow=True):
    lathe(m, p, [(-height, 0, shade(c, .7)), (0, width, c), (height, 0, c)], 4, glow)


def crystal(m, p, r, h, lean, c, t, lit=False, n=6, phase=0):
    rings = [circle(add(p, (lean[0]*s, h*s, lean[1]*s)), r*k, n, phase)
             for s, k in [(0, .7), (.14, 1), (.76, .91)]]
    bottom, waist, bevel = rings
    m.cap(bottom, shade(c, .5), mul(Y, -1))
    band(m, bottom, waist, shade(c, .53), c)
    band(m, waist, bevel, c, mix(c, t, .55), variation=.19)
    band(m, bevel, [add(p, (lean[0], h, lean[1]))], mix(c, t, .55), t, lit, variation=.16)


# ---- Terrain. The height field is the piecewise affine surface of the actual TIN. ----

# +Z is the player's side. The stream descends from the saddle to the near shore.
PEAK = (-35, -83)
TWIN = (63, -69)
CREEK = [(17, -86, 4), (18, -67, 5), (8, -47, 5), (11, -25, 6), (-7, -5, 6),
         (-6, 24, 5), (-27, 53, 7), (-21, 84, 6), (-39, 110, 6),
         (-34, 143, 8), (-52, 167, 7), (-48, 193, 9), (-54, 215, 11)]
CREEK_LEVELS = [109, 94, 67, 52, 39, 33, 30, 27, 25, 22, 18, 11, 1]
LAVA = [(-42, -75, 5), (-58, -62, 4), (-53, -45, 3.5), (-68, -31, 4),
        (-61, -17, 3), (-72, 4, 1)]
CRYSTAL_SITES = [(-162, 77, 1), (-126, 130, .69), (125, 130, .8), (173, -20, .6)]
COAST = [(215*cos(a), 215*sin(a)) for a in around(48)]


def orient(a, b, p):
    return (b[0]-a[0])*(p[1]-a[1])-(b[1]-a[1])*(p[0]-a[0])


def triangulate(sites):
    """Bowyer-Watson in the XZ plane. Cache circumdiscs; recompute only cavity faces."""
    def face(a, b, c):
        d = 2*orient(a, b, c)
        u, v = math.dist(a, b)**2, math.dist(a, c)**2
        x = (u*(c[1]-a[1])-v*(b[1]-a[1]))/d
        z = (v*(b[0]-a[0])-u*(c[0]-a[0]))/d
        return (a, b, c), (a[0]+x, a[1]+z), x*x+z*z

    sentinel = [(-4096, -2048), (4096, -2048), (0, 4096)]
    faces = [face(*sentinel)]
    for p in sites:
        boundary, keep = {}, []
        for tri, (x, z), r2 in faces:
            if (p[0]-x)**2+(p[1]-z)**2 >= r2:
                keep.append((tri, (x, z), r2))
                continue
            for a, b in edges(tri):
                if (b, a) in boundary:
                    del boundary[b, a]
                else:
                    boundary[a, b] = True
        faces = keep+[face(a, b, p) for a, b in boundary]
    return [t for t, _, _ in faces if not any(p in sentinel for p in t)]


def terrain():
    rng = random.Random(613)
    heights = {}

    def site(x, z, height=None):
        # Snap before triangulating, to preserve the exact planes of float32 GLB.
        x, _, z = mul(f32((x*.001, 0, z*.001)), 1000)
        if height is None:
            r = math.hypot(x, z)
            meadow = 34+6*sin(x*.046+z*.016)+5*cos(z*.056)+rng.uniform(-2, 2)
            ridge = max(179-1.50*math.hypot(x+35-.18*(z+83), (z+83)*.95),
                        143-1.39*math.hypot(x-63+.22*(z+69), z+69),
                        113-1.04*math.hypot(x+6, (z+104)*1.6))
            # Wide grassy benches above steeper, darker banks. Keep the gate towers
            # on a common datum and step the cottages down towards the beach.
            grove = min(59, 98-.98*math.hypot(x+101, z-72))
            cape = min(56, 105-1.85*math.hypot(x-150, z-71))
            city = min(49, 108-1.14*math.hypot(x+114, z+6))
            village = min(60-.22*z, 106-math.hypot(x-63, z-80))
            height = max(meadow, ridge+rng.uniform(-5, 5), grove, cape, city, village)
            if r > 166:
                height = 15+(height-15)*min(1, max(0, (193-r)/27))
        heights[x, z] = f32((0, height*.001, 0))[1]*1000

    for (x, z), a in zip(COAST, around(48)):
        site(x, z, 2+rng.random()*2)
        for r, offset, y in [(rng.uniform(201, 208), .035, rng.uniform(7, 10)),
                             (rng.uniform(188, 195), -.02, rng.uniform(13, 18)),
                             (rng.uniform(173, 182), .04, None),
                             (rng.uniform(155, 165), -.03, None)]:
            site(r*cos(a+offset), r*sin(a+offset), y)
    for (x, z), h in [(PEAK, 175), (TWIN, 137)]:
        site(x, z, h)
        for r, n in [(19, 9), (41, 12)]:
            for a in around(n, .2):
                site(x+r*rng.uniform(.8, 1.2)*cos(a), z+r*rng.uniform(.8, 1.2)*sin(a))
    for (x, z, w), h in zip(CREEK[:-1], CREEK_LEVELS):
        # Replace near-coincident shelf vertices so they cannot pinch the bed.
        for p in list(heights):
            if math.dist(p, (x, z)) < 2:
                del heights[p]
        site(x, z, h)
        for sign in (-1, 1):
            site(x+sign*(w+3), z, h+rng.uniform(2, 5))
    for x, z in [(150, 71), (-114, -6), (63, 80), (-101, 72), (5, 111)]:
        site(x, z)
        for a in around(8, .16):
            site(x+19*cos(a), z+19*sin(a))
    for _ in range(1400):
        x, z = rng.uniform(-165, 165), rng.uniform(-165, 165)
        if math.hypot(x, z) < 166 and all(math.dist((x, z), p) > 14 for p in heights):
            site(x, z)
    # Keep the bed connected through bends, even where it crosses a coastal step.
    for i, (a, b) in enumerate(zip(CREEK, CREEK[1:])):
        for t in (.25, .5, .75):
            x, z, _ = lerp(a, b, t)
            if math.hypot(x, z) < 211:
                site(x, z, (1-t)*CREEK_LEVELS[i]+t*CREEK_LEVELS[i+1])
    cells = []
    for a, b, c in triangulate(heights):
        d = orient(a, b, c)
        check(d > 1e-6, "bad terrain cell")
        tri = [(x, heights[x, z], z) for x, z in (a, b, c)]
        lo, hi = bounds([a, b, c])
        cells.append(((a, b, c), tri, d, lo, hi))
    return cells


CELLS = terrain()


def island_height(x, z):
    """Height in metres at (x,z) in metres. Fail closed outside the shoreline."""
    p = (1000*x, 1000*z)
    for (a, b, c), tri, d, lo, hi in CELLS:
        if not (lo[0]-1e-5 <= p[0] <= hi[0]+1e-5 and lo[1]-1e-5 <= p[1] <= hi[1]+1e-5):
            continue
        w = (orient(b, c, p)/d, orient(c, a, p)/d, orient(a, b, p)/d)
        if min(w) >= -1e-6:
            return sum(t*v[1] for t, v in zip(w, tri))*.001
    raise ValueError(f"outside island at {p}")


def ground(x, z):
    return island_height(.001*x, .001*z)*1000


def clip(poly, a, b):
    result = []
    for p, q in edges(poly):
        u, v = orient(a, b, p), orient(a, b, q)
        if u >= 0:
            result.append(p)
        if (u < 0) != (v < 0):
            result.append(tuple(i+(j-i)*u/(u-v) for i, j in zip(p, q)))
    return result


def patches(poly):
    """Intersect a convex footprint with each terrain plane, preserving cuts."""
    lo, hi = bounds(poly)
    for cell, _, _, a, b in CELLS:
        if a[0] > hi[0] or a[1] > hi[1] or b[0] < lo[0] or b[1] < lo[1]:
            continue
        piece = poly
        for p, q in edges(cell):
            piece = clip(piece, p, q)
        for i in range(1, len(piece)-1):
            tri = [piece[0], piece[i], piece[i+1]]
            # A cut through a snapped TIN vertex can leave a sliver thinner than
            # float32 resolution. Cull by minimum altitude (mm), before extrusion.
            if abs(orient(*tri)) > .00005*max(math.dist(p, q) for p, q in edges(tri)):
                yield [(x, ground(x, z), z) for x, z in tri]


def foundation(m, x, z, radius, c, rise=1.5, n=8, phase=0):
    loop = circle((x, 0, z), radius, n, phase)
    return x, plinth(m, loop, c, rise), z


def plinth(m, loop, c, rise):
    """Drape a solid down to the ground; split each side at every terrain edge."""
    bottom = list(patches([(a, b) for a, _, b in loop]))
    y = max(p[1] for tri in bottom for p in tri)+rise
    top = [(a, y, b) for a, _, b in loop]
    for tri in bottom:
        m.contacts.extend(tri)
        m.tri(*tri, shade(c, .6), mul(Y, -1))
        for a, b in edges(tri):
            for u, v in edges(top):
                tangent = sub(v, u)
                out = cross(Y, tangent)
                if max(abs(dot(sub(p, u), out)) for p in (a, b)) < 1e-6:
                    m.quad(a, b, (b[0], y, b[2]), (a[0], y, a[2]),
                           [shade(c, .66), shade(c, .66), c, c], out)
                    break
    m.cap(top, shade(c, 1.08), Y)
    return y


def stream(m, path, palette, lift=.34, spill=False):
    """Consecutive mitred banks, cut at every fold of the mountain."""
    sections = []
    for i, (x, z, w) in enumerate(path):
        a, b = path[max(0, i-1)], path[min(i+1, len(path)-1)]
        v = unit((a[1]-b[1], 0, b[0]-a[0]))
        sections.append([(x+w*t*v[0], z+w*t*v[2]) for t in (-1, -.6, .65, 1)])
    for i, (left, right) in enumerate(zip(sections, sections[1:])):
        for j, c in enumerate(palette):
            for tri in patches([left[j], left[j+1], right[j+1], right[j]]):
                pts = [add(p, (0, lift, 0)) for p in tri]
                tint = shade(c, 1+.07*sin(i*3+j))
                m.tri(*pts, tint, Y, True)
                if spill and i == len(path)-2:
                    # Start the cascade on the exact clipped coastline, including
                    # the kink where two shore facets meet inside the blue channel.
                    for a, b in edges(pts):
                        if any(max(abs(orient(u, v, (x, z))) for x, _, z in (a, b)) < .001
                               for u, v in edges(COAST)):
                            cascade(m, a, b, tint)


def cascade(m, a, b, tint):
    for distance, y, c in [(2, 4.8, ICE), (6, 2, "1DBEFF")]:
        d, e = [(x-.25*distance, y, z+distance) for x, _, z in (a, b)]
        m.quad(a, b, e, d, [tint, tint, c, c], Y, True)
        a, b, tint = d, e, c


def plunge_pool(m):
    # Low turquoise lens at the foot of the falls. The skirt dips into the
    # moving sea and the crest stays above its +1.4 mm swell.
    outward = unit((-1, 0, 4))
    across = cross(Y, outward)

    def at(a, scale, y):
        return add((0, y, 0), add(mul(outward, 222+6.7*scale*sin(a)),
                                  mul(across, 15*scale*cos(a))))

    angles = around(18)
    rim = [at(a, 1+.09*sin(5*a), 1.55+.58*sin(4*a)) for a in angles]
    inside = [at(a, .68, 4.1+.55*cos(7*a)) for a in angles]
    band(m, [at(a, 1.28, -2) for a in angles], rim, "138FC5", "23CBE4", True)
    for i, (a, b) in enumerate(edges(rim)):
        d, e = inside[i], inside[(i+1) % len(rim)]
        c = "F5FFFF" if i % 4 else "58E4FE"
        m.quad(a, b, e, d, ["23CBE4", "26CCFF", c, c], Y, True)
        m.tri(d, e, at(0, 0, 3.45), [c, ICE, "087CEA"], Y, True)
    for i, a in enumerate(around(11, .15)):
        h = 1.5+1.15*cos(i*4)
        jewel(m, at(a, .79, 4.3+h), 1.05+.24*h, 1.35*h, ICE if i % 3 else "54E9FF")
        if i % 3 == 0:
            jewel(m, at(a+.1, 1.05, 7.3+h), .82, 1.2, "F4FFFF")


def footbridge(m):
    # Two individually levelled stone abutments straddle the bend at z=124.
    seats = []
    for x in (-58, -16):
        loop = [(x+dx, 0, 124+dz) for dx, dz in [(-3, -8), (3, -8), (3, 8), (-3, 8)]]
        seats.append(plinth(m, loop, "8792A0", .65))

    def deck(t):
        y = seats[0]*(1-t)+seats[1]*t+3+32*t*(1-t)
        return -58+42*t, y, 124

    # Sloping honey-coloured treads, dark arched stringers and lacquered rails.
    for i in range(10):
        a, b = deck((i+.025)/10), deck((i+.975)/10)
        loops = [[add(p, (0, dy, dz)) for dy, dz in [(0, -8), (2, -8), (2, 8), (0, 8)]]
                 for p in (a, b)]
        wood = ("C77B46", "F2B76D", "D99552")[i % 3]
        sweep(m, loops, [add(p, Y) for p in (a, b)],
              lambda _, j: wood if j == 1 else shade(wood, .76))
    for side in (-1, 1):
        for h, width, depth, color in [(-1.5, 3, 2.3, "723638"), (9, 1.65, 1.75, "B04729")]:
            pts = [add(deck(i/10), (0, h, 6.45*side)) for i in range(11)]
            loops = [[add(p, (0, dy*width, dz*depth))
                      for dy, dz in [(-.5, -.5), (.5, -.5), (.5, .5), (-.5, .5)]] for p in pts]
            sweep(m, loops, pts, lambda _, j: shade(color, 1.23 if j == 1 else 1))
        for i in range(5):
            q = add(deck(i/4), (0, 0, side*6.45))
            box(m, add(q, (0, 5, 0)), (2, 10.4, 2), "873C2D")
            jewel(m, add(q, (0, 10.65, 0)), 1.55, 1.7, LIGHT if i % 2 == 0 else GOLD)


def island(m):
    rng = random.Random(90)
    for _, tri, _, _, _ in CELLS:
        x, y, z = mul(add(add(*tri[:2]), tri[2]), 1/3)
        n = unit(cross(sub(tri[2], tri[0]), sub(tri[1], tri[0])))
        snowline = 114 if x > 33 else 139
        if y > snowline:
            frost = rng.choice(["C1ECFF", "F2FBFF", "92C9F2"])
            c = [mix(frost, "FCFFFF", min(1, max(0, .34+.036*(h-snowline)+.18*n[0])))
                 for _, h, _ in tri]
        elif z < 0 and (y > 78 or (n[1] < .61 and y > 56)):
            c = rng.choice(["58667B", "657D89", "8694A2", "475F71", "94A7A7"])
        elif math.hypot(x, z) > 201:
            c = rng.choice(["F6D481", "F8C370", "EDB865", "FFE59E"])
        elif any(math.hypot(x-u, z-v) < 25*s for u, v, s in CRYSTAL_SITES):
            c = rng.choice(["425777", "566989", "798BA2", "637A88"])
        elif n[1] < .77 or y < 20:
            c = rng.choice(["0B6258", "168561", "189D72", "35AF6B"])
        else:
            meadow = rng.choice(["108963", "1DA86A", "45BF67", "6BC957"])
            c = [mix(meadow, "C4E962", .25+.21*sin(u*.054-v*.02)+.09*n[1])
                 for u, _, v in tri]
        m.tri(*tri, c, Y)
    coast = sorted({p for _, tri, *_ in CELLS for p in tri if math.hypot(p[0], p[2]) > 214},
                   key=lambda p: math.atan2(p[2], p[0]))
    base = [(x*.98, 0, z*.98) for x, _, z in coast]
    band(m, base, coast, "B57F56", "F4D685")
    m.cap(base, "936F58", mul(Y, -1))
    stream(m, CREEK, ["6EF6FF", "067DF9", "31CBFF"], spill=True)
    plunge_pool(m)
    footbridge(m)
    # Split foam glints on the falling water.
    for i in (1, 2, 5, 8, 10):
        x, z, w = CREEK[i]
        for j in (-2, 1.6):
            gem(m, (x+j, ground(x+j, z)+1, z), (1.3, 1.6, 1.4), ICE, n=4, rows=1, glow=True)


# ---- Alchemical casting, sea and vegetation ----

def casting(m, p, profile, n, phase=0):
    """Revolve an ordered (radius, height, finish) cross-section, including its bore."""
    loops = [circle(add(p, (0, y, 0)), r, n, phase) for r, y, _ in profile]
    for (a, b), ((r, y, c), (s, h, _)) in zip(edges(loops), edges(profile)):
        for i, (v, w) in enumerate(edges(a)):
            out = add(mul(unit(cross(Y, sub(w, v))), h-y), (0, r-s, 0))
            m.quad(v, w, b[(i+1) % n], b[i], shade(c, 1+.04*sin(i*1.9)), out)


def workbench(m):
    # Match the ocean's 56 facets and phase, leaving 1 mm of radial clearance.
    casting(m, O, [(325, 0, INK), (335, 5, "234657"), (335, 10, GOLD), (333, 12, INK),
                   (326, 15, "295264"), (326, 26, BRASS), (332, 29, GOLD), (332, 31, "487884"),
                   (328, 34, INK), (274, 34, GOLD), (272, 35, "3C7074"), (266, 31, INK),
                   (266, 7, BRASS), (272, 0, INK)], 56)
    for a in around(8):
        p = (301*cos(a), 34, 301*sin(a))
        # Lozenge in a stepped cloisonné socket.
        u, v = (cos(a), 0, sin(a)), (-sin(a), 0, cos(a))
        for y, s, c, lit in [(0, 1, GOLD, False), (.8, .78, JADE, True)]:
            loop = [add(add(p, (0, y, 0)), mul(axis, s*r))
                    for axis, r in [(u, 14), (v, 24), (u, -14), (v, -24)]]
            for j, (b, d) in enumerate(edges(loop)):
                m.tri(b, d, add(p, (0, 4 if lit else 2, 0)), [c, c, ICE if lit else LIGHT], Y, lit)
        for sign in (-1, 1):
            q = add(p, mul(v, sign*30))
            box(m, q, (16, 1.2, 2.5), GOLD, False, a)
    for a in around(8, math.pi/8)[:4]:
        p = (301*cos(a), 34, 301*sin(a))
        casting(m, p, [(23, 0, "385666"), (26, 2, GOLD), (26, 5, LIGHT),
                       (22, 5, BRASS), (19, 1, INK), (19, 0, INK)], 12)
        lathe(m, p, [(0, 19, INK), (1, 19, "285465")], 12)
        for t in around(4, a):
            box(m, add(p, (13*cos(t), 1, 13*sin(t))), (8, .6, 2), GOLD, False, t)


def caustic(m, a, b, tip, rng, foam, sparkle=False):
    """A tapered ridge in the plane of a single wave facet, parallel to its rim."""
    t = rng.uniform(.21, .46)
    left, right = lerp(a, tip, t), lerp(b, tip, t)
    mid = lerp(left, right, rng.uniform(.37, .63))
    tangent = unit(sub(right, left))
    normal = unit(cross(tangent, sub(mid, tip)))
    if normal[1] < 0:
        normal = mul(normal, -1)
    across = cross(normal, tangent)
    l = rng.uniform(2.1, 5.6) if foam else rng.uniform(4.4, 8)
    w = rng.uniform(.82, 1.46)
    p = add(mid, mul(normal, .32))
    if sparkle:
        rim = [add(p, add(mul(tangent, l*cos(t)*s), mul(across, 2.4*w*sin(t)*s)))
               for t, s in zip(around(8), [1, .26]*4)]
    else:
        rim = [add(p, mul(axis, size)) for axis, size in
               [(tangent, -l), (across, w), (tangent, .85*l), (across, -.72*w)]]
    edge, centre = ("82FFF2", "FCFFFF") if foam else ("2CE4E1", ICE)
    for u, v in edges(rim):
        m.tri(u, v, add(p, mul(normal, .55)), [edge, edge, centre], Y, True)


def ocean(m):
    # A flat 29 mm waterline inside the island footprint. Facets roll up at the lip.
    rng = random.Random(221)
    spray = random.Random(385)
    lathe(m, O, [(0, 232, INK), (4, 244, "153951"), (11, 258, "175178"),
                 (15, 261, "127698"), (24, 265, "33CCCB"), (29, 263, "62E9E1")],
          56, caps=False)
    m.cap(circle(O, 232, 48), INK, mul(Y, -1))
    last, c = [(0, 29, 0)], "0D3185"
    for r, tint in [(80, "1052B3"), (166, "0C75C8"), (206, "0F99C5"),
                    (228, "1FBDD1"), (249, "42E0D2"), (259, "AAF6EC"), (263, "F2FFFF")]:
        loop = []
        for i, a in enumerate(around(48)):
            y = 29 if r <= 206 or r == 263 else rng.uniform(28, 30.6)
            if r == 259:
                y = 32 if i % 4 == 0 else rng.uniform(30, 31.8)
            size = r+rng.uniform(-5, 5) if r <= 249 else r
            loop.append((size*cos(a), y, size*sin(a)))
        for i, (d, e) in enumerate(edges(loop)):
            a, b = (last[i], last[(i+1) % len(last)]) if len(last) > 1 else last*2
            bright = shade(tint, rng.uniform(.91, 1.05))
            if a == b:
                m.tri(a, d, e, [c, bright, bright], Y)
            else:
                m.quad(a, b, e, d, [c, c, bright, bright], Y)
                if r in (228, 249, 259) and spray.random() < (.32 if r == 228 else .63):
                    caustic(m, d, e, a, spray, r == 259)
                    if r == 249 and spray.random() < .5:
                        caustic(m, a, b, e, spray, True, sparkle=i % 3 != 1)
        last, c = loop, tint
    for i, a in enumerate(around(25)):
        r = rng.uniform(222, 244)
        p = (r*cos(a), 30.8, r*sin(a))
        t = (-sin(a), 0, cos(a))
        for sign in (-1, 1):
            rod(m, p, add(p, mul(t, sign*rng.uniform(4, 13))), .88, "C7FFF1", 0, 4)


def cloud(m, p, size, low, high, seed, detail=3):
    # Broad, cool bases with a sunlit billow and two smaller shoulder tufts.
    rng = random.Random(seed)
    for x, y, z, r in [(-.56, -.05, .04, .38), (-.23, .09, .09, .48), (.15, .19, 0, .54),
                       (.57, .01, .02, .38), (.29, -.10, -.26, .36), (-.26, -.10, -.24, .33)]:
        q = add(p, mul((x, y*rng.uniform(.9, 1.4), z), size))
        gem(m, q, mul((r*1.12, r*.82, r), size), low, high, 8, detail, phase=rng.random())


def clouds(m):
    for x, y, z, r in [(-116, 4, 6, 67), (6, 29, 42, 52), (105, -7, -8, 77)]:
        cloud(m, (x, y, z), r, "A8B7DA", "FFF6FF", x, 3)
    m.fit(size=(360, None, None))


def pine(m, p, h, palette, n=6):
    rod(m, p, add(p, (0, .55*h, 0)), h*.058, "854837", .035*h, 5, tip="BB7A4D")
    for i, (y, r, top) in enumerate([(.19, .262, .65), (.40, .218, .83), (.61, .168, 1)]):
        c = palette[i]
        lathe(m, p, [(y*h, r*h*.80, shade(c, .65)), ((y+.046)*h, r*h, c),
                     (top*h, 0, c, .023*h, 0)], n, phase=.64*i)


TREES = [(-147, 39), (-121, 56), (-85, 71), (-63, 99), (-53, 60),
         (-87, 115), (-149, -56), (-111, -72), (29, 6), (61, 13), (96, 7),
         (136, 6), (132, -41), (148, -81), (102, -126), (-47, 19)]


def forest(m):
    rng = random.Random(821)
    palettes = [("11524F", "10765A", "2AB578"), ("135054", "228785", "63DFC2"),
                ("1D6951", "469C59", "97D562")]
    for i, (x, z) in enumerate(TREES):
        h = rng.uniform(32, 60)
        p = foundation(m, x, z, h*.059, "754433", .7, 5)
        if i % 3:
            pine(m, p, h, palettes[i % 3-1])
        else:
            rod(m, p, add(p, (0, .72*h, 0)), .062*h, "804933", h*.035)
            for j, s in enumerate((-.16, .16, 0)):
                q = add(p, mul((s, .58+.11*j, -.08 if j == 1 else .03), h))
                rod(m, add(p, (0, .29*h, 0)), q, .036*h, "995236", .016*h, 4)
                gem(m, q, mul((.24, .24, .23), h), palettes[2][j], "B5EE77", 6, 2)


def flowers(m):
    rng = random.Random(441)
    s = 1.8
    for x, z in [(-113, 90), (-82, 153), (25, 154), (81, 139), (-78, 38), (119, 38)]:
        for a in around(4, rng.random()):
            u, v = x+8*s*cos(a), z+7*s*sin(a)
            p = foundation(m, u, v, .66*s, "226B48", .32*s, 3)
            q = add(p, (0, rng.uniform(7, 14)*s, 0))
            rod(m, p, q, .58*s, "318552", .41*s, 3)
            c = rng.choice(["FF71B5", "FFDB45", "FF7155", "BB80FF"])
            def petal(angle, radius, height):
                return add(q, mul((radius*cos(angle), height, radius*sin(angle)), s))
            for t in around(5, a):
                rim = [q, petal(t-.60, 2.6, .65), petal(t-.32, 4, 2),
                       petal(t+.32, 4, 2), petal(t+.60, 2.6, .65)]
                mid = petal(t, 2.4, 1.65)
                for b, d in edges(rim):
                    m.tri(b, d, mid, [c, c, mix(c, "FFFFFF", .35)], Y)
                m.cap(rim, shade(c, .7), mul(Y, -1))
            jewel(m, add(q, (0, 1.45*s, 0)), 1.52*s, 1.34*s, "FFF3A0", False)


def crystals(m):
    for x, z, scale in CRYSTAL_SITES:
        scale *= 1.5
        for i, a in enumerate(around(4, x)):
            r, h = (6.1-i*.68)*scale, (43-i*6)*scale
            p = foundation(m, x+8*scale*cos(a), z+8*scale*sin(a), r*.75, "554192", .5, 6)
            c, t = ("7F3AC3", "FFBFFF") if i % 2 == 0 else ("1369C0", ICE)
            crystal(m, p, r, h, (r*cos(a), r*sin(a)), c, t, True)


# ---- Settlement and molten rock ----

def cottage(m, p, s, roof, yaw=0, lamp="FFCC64"):
    u, v = (cos(yaw), 0, sin(yaw)), (-sin(yaw), 0, cos(yaw))

    def at(x, y, z):
        return add(p, mul(add(add(mul(u, x), mul(v, z)), (0, y, 0)), s))

    def block(x, y, z, w, h, d, c, lit=False):
        box(m, at(x, y, z), mul((w, h, d), s), c, lit, yaw)

    wood = "713F35"
    block(0, 6, 0, 18, 12, 15, "FFE2B5")
    block(0, .8, 0, 19, 1.6, 16, wood)
    for sign in (-1, 1):
        z = 7.5*sign
        m.tri(at(-9, 12, z), at(9, 12, z), at(0, 20, z), "FFE5C3", mul(v, sign))
        block(8.75*sign, 6, -7.42, 1.2, 12, 1.1, wood)
        # Warm windows set in dark mullions. Quads face out from their frames.
        block(sign*9, 7, 0, 1, 6, 7, wood)
        for j in (-1, 1):
            a, b = j*1.53-1.25, j*1.53+1.25
            m.quad(*(at(sign*9.56, y, t) for t, y in [(a, 4.6), (b, 4.6), (b, 9.4), (a, 9.4)]),
                   lamp, mul(u, sign), True)
        block(sign*5.46, 7, -7.53, 4.7, 5.6, .7, wood)
        for j in (-1, 1):
            x = sign*5.46+j*.96
            m.quad(*(at(t, y, -7.94) for t, y in [(x-.78, 4.7), (x+.78, 4.7),
                                                  (x+.78, 9.3), (x-.78, 9.3)]), lamp, mul(v, -1), True)
        # Overhanging roof with two cuts along the slope and a contrasting fascia.
        for i in range(2):
            x1, x2 = sign*i*5.6, sign*(i+1)*5.6
            y1, y2 = 21-i*5, 16-i*5
            m.quad(at(x1, y1, -9.5), at(x1, y1, 9.5), at(x2, y2, 9.5), at(x2, y2, -9.5),
                   shade(roof, 1.12-.17*i), Y)
        for t in (-1, 1):
            m.quad(at(0, 21, t*9.5), at(11.2*sign, 11, t*9.5),
                   at(11.2*sign, 9.8, t*9.5), at(0, 19.8, t*9.5), wood, mul(v, t))
        m.quad(at(0, 19.8, -9.5), at(0, 19.8, 9.5), at(11.2*sign, 9.8, 9.5),
               at(11.2*sign, 9.8, -9.5), wood, mul(Y, -1))
        block(sign*11.2, 10.45, 0, .8, 1.45, 19.4, shade(roof, .74))
    block(0, 4.3, -7.91, 4.5, 8.6, 1.1, wood)
    block(0, 21, 0, 1.8, 1.4, 19.8, mix(roof, LIGHT, .38))
    block(5.2, 18.3, 3.4, 3.4, 9, 3.2, "995B4F")
    block(5.2, 23, 3.4, 4.4, 1.6, 4.2, "623E44")
    jewel(m, at(0, 14.8, -7.6), 1.7*s, 2.1*s, lamp)


def lantern_post(m, p):
    lathe(m, p, [(0, 2.65, INK), (2, 2.65, BRASS), (3, 1.22, INK),
                 (13, 1.1, GOLD), (14.7, 3.3, INK)], 5)
    band(m, circle(add(p, (0, 14.7, 0)), 2.45, 5),
         circle(add(p, (0, 21, 0)), 3.1, 5), "FF9720", "FFF4A3", True)
    lathe(m, p, [(21, 4.1, GOLD), (22, 4.1, "244558"), (25, .7, GOLD)], 5)
    jewel(m, add(p, (0, 25.5, 0)), 1.05, 1.4, LAMP)


def pier(m):
    # A trail from the last cottage down to the head of the gangway.
    for i in range(5):
        foundation(m, 52+2.4*sin(2*i), 128+7.2*i, 3.4, "D1AF89", .38, 5, .4*i)

    def floor(z):
        return 16.7+.28*max(0, 198-z)

    # The pier head stops short of the 237 mm swimming circuit.
    for i in range(11):
        a, b = 163+5*i+.13, 168+5*i-.13
        w = 9 if i < 7 else 14
        loops = [[(52+dx, floor(z)+dy, z) for dx, dy in [(-w, 0), (-w, 2), (w, 2), (w, 0)]]
                 for z in (a, b)]
        timber = ("DFA163", "EFB775", "C4824B", "DEA365")[i % 4]
        sweep(m, loops, [(52, floor(z)+1, z) for z in (a, b)],
              lambda _, j: timber if j == 1 else "93503C")
        for x in (45, 59):
            z = (a+b)/2
            studs = [(x+dx, floor(z+dz)+2.09, z+dz) for dx, dz in
                     [(-.56, 0), (0, -.72), (.56, 0), (0, .72)]]
            m.quad(*studs, BRASS, Y)
    for side in (-1, 1):
        x = 52+side*7
        centres = [(x, floor(z)-1, z) for z in (163, 198, 217)]
        loops = [[add(p, (dx, dy, 0)) for dx, dy in [(-1, -1), (-1, 1), (1, 1), (1, -1)]]
                 for p in centres]
        sweep(m, loops, centres, "783B2B")
        for z in (169, 193, 214):
            # Final pair is submerged even at low tide. Landward piles are
            # individually cut into the slope under the gangway.
            p = foundation(m, x, z, 2, "674236", .28, 5) if z < 210 else (x, -3, z)
            rod(m, p, (x, floor(z)-.55, z), 1.85, "6B3933", n=5, tip="B96539")
        # A slack rope rail on each side of the ramp.
        line = []
        for i in range(5):
            z = 165.5+i*7.5
            q = (52+8*side, floor(z)+2, z)
            if i in (0, 4):
                rod(m, q, add(q, (0, 9, 0)), 1.04, "7E4231", n=4, tip=BRASS)
            line.append(add(q, (0, 8-.9*i*(4-i), 0)))
        sweep(m, [circle(p, .61, 3, 0, X, Y) for p in line], line, "FFCE7C", caps=False)
        lantern_post(m, (52+side*10.5, 18.7, 215.5))
        lathe(m, (52+side*11, 18.7, 200.5),
              [(0, 1.7, INK), (3, 1.7, GOLD), (4, 2.1, "8F5338"), (5.5, 2.1, GOLD)], 5)


def village(m):
    foundation(m, 61, 82, 15, "B8A993", 1.4, 10)
    for i, (x, z, s, angle) in enumerate([(27, 73, 1.02, .54), (52, 49, 1.18, .22),
                                         (87, 57, 1.05, -.42), (99, 92, .93, -.67),
                                         (49, 109, .82, .25)]):
        p = foundation(m, x, z, 13.7*s, "958878", 1.4, 8, math.pi/8)
        cottage(m, p, s, ["CB503C", "344D86", "E87142", "475480", "B74237"][i], math.pi-angle)
    pier(m)


def city(m):
    stone, slate = "96BDCF", "31566F"
    for i, (x, z, h, r) in enumerate([(-140, -12, 46, 10), (-118, -22, 69, 12),
                                       (-98, -12, 53, 8), (-129, 12, 31, 9),
                                       (-94, 15, 37, 8), (-148, 10, 24, 6)]):
        p = foundation(m, x, z, r+1, slate, 1.5, 6)
        for j in range(3):
            y = j*h*.21
            a, b = .94-j*.075, .94-(j+1)*.075
            # Recessed luminous clerestory between narrowing stories.
            lathe(m, p, [(y, r*a, stone if (i+j) % 2 else "5E88A5"),
                         (y+h*.16, r*b, slate)], 6, caps=False)
            lathe(m, p, [(y+h*.16, r*b, LAMP), (y+h*.21, r*b, LIGHT)], 6, True, caps=False)
        lathe(m, p, [(.63*h, .92*r, GOLD), (.68*h, r, "396590"), (h, 0, ICE)], 6)
        jewel(m, add(p, (0, h, 0)), 1.35, 3, LIGHT)
    # Soffit of a single-span arch joins the two gate towers.
    loops, centres = [], []
    for a in [math.pi*i/10 for i in range(11)]:
        x, y, z = -111.5+17.5*cos(a), 60+10*sin(a), 13.5+1.5*cos(a)
        loops.append([(x, h, z+d) for h, d in [(y, -3), (75, -3), (75, 3), (y, 3)]])
        centres.append((x, (y+75)/2, z))
    sweep(m, loops, centres, lambda i, j: GOLD if j == 1 else stone)
    rod(m, (-129, 75, 15), (-94, 75, 18), .85, LIGHT, n=4, glow=True)


def lighthouse(m):
    p = foundation(m, 150, 71, 15, "53637A", 2.5)
    red, white = "D74638", "FFF2D8"
    lathe(m, p, [(0, 14, INK), (4, 14, white), (20, 11, red), (33, 10, white),
                 (46, 8.7, red), (59, 7.5, INK), (61, 12, GOLD), (63, 12, INK)], 8)
    # A narrow Fresnel lens leaves open air between the lens and the cage.
    lens = [(63, 3.5, "F88116"), (66, 4.7, "FFBA27"), (68, 5.35, "FFF3A3"),
            (70, 5.35, "FFFCE4"), (72, 4.7, LAMP), (75, 3.5, "F98F17")]
    for (y, r, c), (h, s, t) in zip(lens, lens[1:]):
        band(m, circle(add(p, (0, y, 0)), r, 8), circle(add(p, (0, h, 0)), s, 8),
             c, t, True, variation=.035)
    lathe(m, p, [(75, 10, INK), (77, 10, red), (86, 1, GOLD)], 8)
    jewel(m, add(p, (0, 87, 0)), 1.8, 3, LIGHT)
    for a in around(8):
        q = add(p, (8.2*cos(a), 63, 8.2*sin(a)))
        rod(m, q, add(q, (0, 12, 0)), .84, INK, n=4, tip=BRASS)
    for h in (65, 73):
        ring(m, add(p, (0, h, 0)), 8.2, .61, GOLD, 8)
    ring(m, add(p, (0, 64, 0)), 11.4, .68, GOLD, 16)
    for h, r in [(12, 12.9), (39, 9.55)]:
        box(m, add(p, (0, h, r)), (3.2, 5.8, 1.3), LAMP, True)
    # Vertex alpha fades out along the search cone.
    axis = unit((1, -.13, .57))
    start = add(p, (0, 69, 0))
    u = unit(cross(axis, Y))
    v = cross(u, axis)
    last = circle(add(start, mul(axis, 5)), 3, 12, 0, u, v)
    warm = (*rgb("FFFFD6"), .8)
    for distance, radius, c, alpha in [(16, 5.4, "FFF59C", .46), (54, 13, "FFD163", .17),
                                      (109, 23, "FFEAA6", 0)]:
        loop = circle(add(start, mul(axis, distance)), radius, 12, 0, u, v)
        cool = (*rgb(c), alpha)
        for i, (d, e) in enumerate(edges(last)):
            m.quad(d, e, loop[(i+1) % 12], loop[i], [warm, warm, cool, cool],
                   cross(axis, sub(e, d)), True)
        last, warm = loop, cool


def flames(m, p, s, c, t):
    for i, (dx, dz, h, r, bend) in enumerate([(0, 3, 61, 16, 9), (-9, -4, 40, 11, -9),
                                              (6, -9, 33, 10, 8)]):
        last = [add(p, mul((dx, 0, dz), s))]
        low = shade(c, .65)
        for j, (y, k, drift, color) in enumerate([(.18, .88, .06, c), (.38, 1, .5, mix(c, t, .24)),
                                                   (.68, .59, -.17, t), (1, 0, 1, "FFFBC2")]):
            q = add(p, mul((dx+bend*drift, y*h, dz+sin(j*2)*3), s))
            loop = circle(q, k*r*s, 7, i*.5-j*.32) if k else [q]
            band(m, last, loop, low, color, True, variation=.11)
            low, last = color, loop
        c = mix(c, t, .44)


def campfire(m):
    p = foundation(m, 5, 111, 14, "624443", .75, 12)
    for i, a in enumerate(around(10)):
        gem(m, add(p, (11*cos(a), 2.2, 11*sin(a))), (3.5, 2.2, 3.5),
            "756077" if i % 2 else "57667A", "E0AD7A", 5, 2, phase=a)
    for j in (-1, 1):
        a, b = add(p, (-7, 2, j*6)), add(p, (7, 4, -j*6))
        rod(m, a, b, 2, "884030", n=6, tip="CE7132")
    flames(m, add(p, (0, 3, 0)), .38, "FC3618", "FFD545")
    for i in range(5):
        jewel(m, add(p, (6*sin(5*i), 18+2*i, 4*cos(i))), .72, 1.4, LIGHT)


def volcano(m):
    p = foundation(m, *PEAK, 23, "342E42", 1, 12)
    casting(m, p, [(23, 0, "403551"), (18, 7, "6A4752"), (15, 11, "382A39"),
                   (11, 10, "C6461E"), (10, 4, "592834"), (10, 0, "352134")], 12)
    lathe(m, p, [(4, 10.1, "FE4710"), (8, 10, LAMP)], 12, True)
    stream(m, LAVA, ["FF3C14", "FFCA26", "FF5911"], .45)
    # Spill over the elevated lip and down the outer wall before meeting the slope.
    x, _, z = p
    for i in (-1, 1):
        line = [(x-6, p[1]+8.2, z+6), (x-11, p[1]+12, z+11),
                (x-17, p[1]+1, z+17), (-55, ground(-55, -65)+.7, -65)]
        line = [add(q, (1.6*i, 0, 1.6*i)) for q in line]
        for a, b in zip(line, line[1:]):
            rod(m, a, b, 2.6, "FF6C0A" if i == 1 else LAMP, n=5, glow=True)
    for i, a in enumerate(around(11)):
        jewel(m, add(p, (13*cos(a), 15+(i*11) % 19, 12*sin(a))), 1.25, 2.2, LAMP)


# ---- Fauna. Longitudinal axis is -Z. ----

def deer(m):
    hide, shadow, milk = "B770CF", "634493", "FFE4DD"
    gem(m, (0, 30, 3), (8.8, 10.5, 18.8), shadow, hide, 10, 4)
    gem(m, (0, 32, -8), (7.5, 10.5, 8.8), hide, milk, 8, 3)
    rod(m, (0, 33, -9), (0, 49, -16), 7.3, shadow, 4.1, 8, tip=hide)
    gem(m, (0, 50, -17.5), (6.4, 6.6, 8.4), hide, "F5B5E1", 8, 3)
    rod(m, (0, 49, -21), (0, 47.6, -29), 4.65, milk, 2.72, 6)
    gem(m, (0, 48, -29), (2.75, 1.82, 1.43), INK, n=6)
    rod(m, (0, 33, 18), (0, 39, 26), 3.8, milk, 0, 6)
    for sign in (-1, 1):
        x = 4.6*sign
        for rear in (False, True):
            z = 13 if rear else -9
            stride = sign*(2.7 if rear else -3.1)
            hip = (x, 30, z)
            knee = (x*1.1, 16, z+(4 if rear else -1.4)+stride*.45)
            ankle = (x*1.22, 3, z+stride)
            rod(m, hip, knee, 3.65 if rear else 2.9, hide, 1.63, 5)
            rod(m, knee, ankle, 1.7, shadow, 1.03, 5, tip=milk)
            lathe(m, (ankle[0], 0, ankle[2]), [(0, 1.9, INK), (3.2, 1.27, INK)], 5)
        rod(m, (x*.8, 52, -16), (x*2.68, 58, -12), 2.9, hide, 0, 5, tip=milk)
        gem(m, (x*1.085, 51.4, -22), (1.28, 1.6, 1.18), INK, n=5, rows=1)
        for i in range(3):
            gem(m, (sign*(8.14-i*.32), 33+i%2, 2+4*i), (1, 1.4, 1.75), milk, n=4, rows=1)
        points = [(x*.67, 54, -16), (x*1.53, 61, -13), (x*2.75, 66, -9),
                  (x*3.68, 72, -10), (x*1.21, 69, -17), (x*2.64, 71, -13)]
        for i, j, r in [(0, 1, 1.65), (1, 2, 1.35), (2, 3, 1.1), (1, 4, 1.15), (2, 5, .94)]:
            rod(m, points[i], points[j], r, JADE, 0 if j > 2 else r*.8, 5, True, ICE)
    m.fit(size=(None, 72, 56), bottom=True)


def fin(m, outline, centre, axis, width, c, t, lit=False):
    """Two folded fans sharing a knife edge."""
    for s in (-1, 1):
        q = add(centre, mul(axis, s*width))
        for i, (a, b) in enumerate(edges(outline)):
            m.tri(a, b, q, [shade(c, .88+.11*sin(i)), c, t], mul(axis, s), lit)


def bird(m):
    gem(m, (0, 0, -1), (3.96, 4.1, 10.8), "147172", JADE, 9, 4)
    gem(m, (0, 1.6, -9), (3.22, 3.28, 4), "175B64", "87F6BF", 8, 3)
    rod(m, (0, 1, -12), (0, .4, -16.2), 1.65, LAMP, 0, 5)
    for sign in (-1, 1):
        def pt(x, y, z):
            return x*sign, y, z
        gem(m, pt(2.73, 2.2, -10.7), (.78, .9, .8), INK, n=5, rows=1)
        shoulder = pt(2, 1, -6)
        wrist = pt(13, 5.6, -5)
        fin(m, [shoulder, wrist, pt(14, 3, 3), pt(2, .6, 6)],
            pt(7, 2.4, 0), Y, 1.65, "11866C", "8CF0C4")
        for i in range(6):
            root = lerp(wrist, pt(7, 1, 5), i/6)
            tip = pt(28-2.42*i, 10-i*.97, 2+i*2.14)
            l, r = add(root, (0, 0, -1.6)), add(root, (0, 0, 2.6))
            a, b = lerp(l, tip, .73), lerp(r, tip, .73)
            fin(m, [l, a, b, r], lerp(root, tip, .34), Y, 1.06,
                "1F6870" if i % 2 else "16636A", "54DFAC")
            fin(m, [a, tip, b], lerp(root, tip, .81), Y, .43, GOLD, LIGHT, True)
        for i in range(3):
            fin(m, [pt(.2, 0, 5), pt(3.7, 0, 4), pt(6-2*i, 1, 16-1.4*i)],
                pt(2.4, .4, 9), Y, .8, "155368", "33DC9F")
    m.fit(size=(56, None, None))


def fish(m):
    # Oval sections narrow abruptly into the caudal peduncle.
    last = [(0, 0, -21)]
    for i, (z, r, h) in enumerate([(-18, 4, 4.6), (-13, 6.2, 7), (-5, 7, 9.2),
                                    (3, 5.3, 7), (9, 3.2, 4), (13, 1.7, 2.3)]):
        loop = [(r*cos(a), h*sin(a), z) for a in around(12, .14)]
        for j, (a, b) in enumerate(edges(loop)):
            c = ("167CCC" if a[1] > 1 else "42D9D8" if a[1] > -3 else "FFE5B5")
            if i in (2, 4):
                c = mix(c, "064697", .5)
            out = (a[0]+b[0], a[1]+b[1], 0)
            if i == 0:
                m.tri(*last, a, b, c, out)
            else:
                m.quad(last[j], last[(j+1) % 12], b, a, [c, c, c, shade(c, 1.17)], out)
        last = loop
    m.cap(last, "197BAF", Z)
    for s in (-1, 1):
        p = (s*5.53, 2, -14)
        gem(m, p, (1.57, 2.32, 2.36), GOLD, LIGHT, 7, 2)
        gem(m, add(p, (s*.89, 0, -.35)), (1.33, 1.68, 1.68), INK, n=7, rows=2)
        fin(m, [(s*5, 1, -8), (s*12, -3, 4), (s*5, -3, 1)], (s*8, -2, -1),
            Y, 1, "FF7354", "FFE77F")
        for j in range(5):
            a = (0, s*j*1.36, 16+j*1.34)
            b = (0, s*(j+1)*1.36, 17.34+j*1.34)
            fin(m, [(0, 0, 10), a, b], lerp((0, 0, 10), lerp(a, b, .5), .5),
                X, 1, "F34B38", "FFBD51")
    fin(m, [(0, 7, -10), (0, 15, 1), (0, 5, 8)], (0, 9, 0), X, 1.64, "1755C2", "5CEEFF")
    m.fit(size=(None, None, 44))


# ---- Celestial motifs, shared between world scale and hand scale ----

def star(m, p, r, count, c, t, ratio=.39, glow=True):
    points = []
    for i, a in enumerate(around(2*count)):
        d = r*(ratio if i % 2 else 1 if i % 4 == 0 else .74)
        points.append(add(p, (d*cos(a), d*sin(a), 0)))
    for sign in (-1, 1):
        centre = add(p, (0, 0, r*.36*sign))
        for i, (a, b) in enumerate(edges(points)):
            m.tri(a, b, centre, [shade(c, .84 if i % 2 else 1), c, t], mul(Z, sign), glow)


def sun(m, c="FF9024", t="FFF697"):
    gem(m, O, (28, 28, 24), c, t, 12, 5, True)
    ring(m, O, 30, 1.6, t, 24, math.pi/2, glow=True)
    for i, a in enumerate(around(12)):
        u, v = (cos(a), sin(a), 0), (-sin(a), cos(a), 0)
        p = mul(u, 32.5)
        rim = [add(p, mul(axis, d)) for axis, d in [(v, 6), (Z, 4), (v, -6), (Z, -4)]]
        for j, (b, d) in enumerate(edges(rim)):
            out = sub(lerp(b, d, .5), p)
            m.tri(b, d, mul(u, 52 if i % 2 == 0 else 45), [t, c, c], out, True)
            m.tri(b, d, mul(u, 29), c, out, True)


def moon(m, c="AAB9F7", t="F4FAFF"):
    loops, centres = [], []
    # Paired crescents bow around a hollow cut-out. Bevel thickness vanishes at each horn.
    for i in range(25):
        a = -1.55+3.10*i/24
        h = sin(a)*39
        outer, inner = 16-58*cos(a), 16-34*cos(a)
        p = ((outer+inner)/2, h, 0)
        centres.append(p)
        loops.append([(p[0]+cos(b)*(inner-outer)*.5, h, sin(b)*cos(a)*9) for b in around(8)])
    sweep(m, loops, centres, lambda i, j: mix(c, t, .75 if j in (2, 6) else .13))
    for x, y, r in [(15, 6, 15), (29, -17, 6), (2, 23, 4)]:
        star(m, (x, y, 0), r, 4, LIGHT, t, .25)
    m.fit(radius=44)


def rainbow(m):
    palette = ["FF5361", "FF983B", "FFED67", "48EB97", "42C9FF", "AC75FE"]
    for i, c in enumerate(palette):
        r = 255-6*i
        for j in range(32):
            a, b = math.pi*j/32, math.pi*(j+1)/32
            def pt(s, angle, z):
                return s*cos(angle), s*sin(angle), z
            for sign in (-1, 1):
                z = sign*2.8
                m.quad(pt(r, a, z), pt(r, b, z), pt(r-6, b, z), pt(r-6, a, z),
                       [c, c, shade(c, .86), shade(c, .86)], mul(Z, sign), True)
            if i == 0 or i == 5:
                radius = 255 if i == 0 else 219
                m.quad(pt(radius, a, -2.8), pt(radius, a, 2.8), pt(radius, b, 2.8),
                       pt(radius, b, -2.8), c, pt(1 if i == 0 else -1, a, 0), True)


def orbits(m):
    # The two outer planes are also followed by the runtime's moving glints.
    for i, (tilt, bank) in enumerate([(.32, .24), (-.47, -.28), (.27, -.39)]):
        if i < 2:
            track = ring(m, O, 349, 1.35, GOLD, 48, tilt, bank)
        else:
            track = ring(m, O, 342, .95, "54DFEF", 48, tilt, bank, True)
        for j in range(8):
            k = j*6+(0, 3, 1)[i]
            star(m, track[k], 11 if j % 2 == 0 else 7, 4, LIGHT if i != 1 else ICE, "FFFFF4", .26)
            jewel(m, track[(k+3) % 48], 3.4, 5.4, LAMP if i else "6EFBFF")


STAR_RADIUS = 2160
STAR_COUNT = 1450


def stars(m):
    rng = random.Random(136)
    palette = ["FFCD73", "78CEFF", "F7FBFF", "C8A8FF", "FFB5D4"]
    # Inclined great circle with two irregular lanes and a diffuse halo.
    azimuth, lean = -.29, .30
    along = (sin(azimuth), 0, -cos(azimuth))
    high = (cos(azimuth)*sin(lean), cos(lean), sin(azimuth)*sin(lean))
    pole = cross(along, high)

    def direction(galactic):
        a = rng.uniform(0, TAU)
        if galactic:
            a += .44*cos(a)  # Concentrate the band overhead, thinning towards the floor.
            lane = .038*sin(3*a)+.023*sin(8*a)+rng.choice([-.04, .038, .038])
            offset = rng.gauss(lane, .035 if rng.random() < .63 else .115)
            arc = add(mul(along, cos(a)), mul(high, sin(a)))
            return unit(add(arc, mul(pole, offset)))
        h = rng.uniform(-1, 1)
        r = math.sqrt(1-h*h)
        return r*sin(a), h, -r*cos(a)

    placed = []

    def place_star(shape, galactic):
        bright, dust = shape == "ray", shape == "dust"
        if bright:
            size, c = rng.uniform(13, 25), palette[len(placed) % len(palette)]
        elif dust:
            size = rng.uniform(2.6, 4.35)
            c = shade(rng.choice(palette[1:4]), rng.uniform(.68, .94))
        else:
            size = (3.7 if galactic else 2.75)+6.4*rng.random()**2.7
            c = shade(rng.choice(palette+["EEF6FF", "FBFDFF"]), rng.uniform(.76, 1))
        # Place the largest silhouettes first. Reject overlaps even in the dense lanes.
        for _ in range(100):
            d = direction(galactic)
            p = mul(d, STAR_RADIUS)
            if all(math.dist(p, q) > size+r for q, r in placed):
                break
        else:
            raise ValueError("star field too crowded")
        placed.append((p, size))
        right = unit(cross(d, Y))
        up = cross(right, d)
        turn = rng.uniform(-.32, .32)
        u = add(mul(right, cos(turn)), mul(up, sin(turn)))
        v = cross(u, d)

        def sky(x, y):
            q = add(p, add(mul(u, size*x), mul(v, size*y)))
            return mul(unit(q), STAR_RADIUS)

        if bright:
            # Concave four-point silhouette, icy hot centre and coloured rays.
            loop = []
            for j, a in enumerate(around(8)):
                r = .29 if j % 2 else 1
                loop.append(sky(.74*cos(a)*r, sin(a)*r))
            inner = mix(c, "FFFFFF", .42)
            for j, (a, b) in enumerate(edges(loop)):
                tints = [inner, c, "FFFFFF"] if j % 2 else [c, inner, "FFFFFF"]
                m.tri(a, b, p, tints, mul(d, -1), True)
        else:
            loop = [sky(.84*cos(a), sin(a)) for a in around(3 if dust else 4)]
            m.cap(loop, c, mul(d, -1), True)

    # Each group is (count, silhouette, in the Milky Way).
    groups = [(80, "ray", False), (32, "ray", True), (800, "point", False),
              (298, "point", True), (240, "dust", True)]
    for count, shape, galactic in groups:
        for _ in range(count):
            place_star(shape, galactic)
    check(len(placed) == STAR_COUNT, "star count mismatch")


# ---- Hand pieces. Palette inputs always come from the recipe book. ----

def water(m, c, t):
    # Keep only the enclosing shell in the transparent primitive. The prism,
    # ripples and satellite drops write depth in the opaque unlit pass.
    last, tint, opacity = [(0, -29, 0)], "1846AE", .94
    for y, r, x, color, alpha in [(-23, 15, 0, c, .81), (-12, 21, 0, c, .61),
                                  (0, 19, 0, mix(c, t, .32), .43), (12, 13, 1, t, .38),
                                  (26, 6, 4, c, .54), (42, 0, 10, t, .27)]:
        q = (x, y, 0)
        loop = circle(q, r, 10, -y*.012) if r else [q]
        band(m, last, loop, tint, color, variation=.13, alpha=(opacity, alpha))
        last, tint, opacity = loop, color, alpha
    last, tint = [(0, -24, 0)], "1167F0"
    for y, r, x, color in [(-10, 11, 0, "1CDFFA"), (1, 8, 0, "F2FFFF"),
                           (14, 4.5, 1.7, "5BEAFB"), (38, 0, 8.6, "FFFFFF")]:
        loop = circle((x, y, 0), r, 6, y*.012) if r else [(x, y, 0)]
        band(m, last, loop, tint, color, True, variation=.13)
        last, tint = loop, color
    for r, h, tilt in [(28, -18, -.18), (37, -21, .14)]:
        ring(m, (0, h, 0), r, 1.63, "52DEFF" if r < 30 else "268DFC", 24, tilt, .1, True)
    for p, r in [((23, 7, 1), 3.7), ((-18, 16, -2), 2.65), ((14, 37, 0), 1.8)]:
        gem(m, p, (r, r*1.38, r), c, ICE, 6, 2, True)
        jewel(m, add(p, mul((-.42, .68, .62), r)), r*.29, r*.37, "FFFFFF")
    jewel(m, (9.6, 39.5, 0), 1.65, 3.2, "E7FFFF")


def fire(m, c, t):
    flames(m, O, 1, c, t)
    for x, y, z in [(-22, 44, 1), (22, 34, 5), (-9, 59, 6)]:
        jewel(m, (x, y, z), 3, 5.75, t)


def earth(m, c, t):
    profile = [(-31, 0, shade(c, .58)), (-23, 16, c), (-13, 26, t), (-9, 27, c),
               (5, 30, mix(c, t, .5)), (9, 30, "337450"), (14, 27, "93CD51"), (20, 11, "98DB60")]
    rng = random.Random(826)
    last = [(0, -31, 0)]
    for i, (h, r, col) in enumerate(profile[1:]):
        loop = [(cos(a)*r*rng.uniform(.90, 1.09), h+rng.uniform(-1.6, 1.6), sin(a)*r)
                for a in around(9, -.078*i)]
        band(m, last, loop, profile[i][2], col, variation=.16)
        last = loop
    m.cap(last, "A1DC62", Y)
    for i, (x, y, z) in enumerate([(-33, 17, -5), (31, -17, 5), (18, 23, 9)]):
        gem(m, (x, y, z), (6+i, 6+i, 5), c, t, 5)
    for x, z, h in [(-8, -5, 9), (0, -3, 14), (7, 0, 8)]:
        crystal(m, (x, 18, z), 4.4, h, (.42*x, 1), "268956", "D1FA60", n=5)
    for x, z, h, dx in [(-8, 7, 10, -2.8), (3, 10, 8, 1.8)]:
        root = (x, 17, z)
        waist = circle(add(root, (dx*.56, h*.63, 1)), 2.65, 5)
        band(m, circle(root, 1.45, 5), waist, "087F64", "14F4A3", True)
        band(m, waist, [add(root, (dx, h, 1.55))], "14F4A3", "C8FFE3", True)


def ribbon(m, path, c, t, lit=False):
    loops, centres = [], []
    for p, radial, up in path:
        loops.append([add(p, v) for v in (radial, up, mul(radial, -1), mul(up, -1))])
        centres.append(p)
    sweep(m, loops, centres, lambda i, j: mix(c, t, (.15, .84, .55, .04)[j]), lit)


def wind(m, c, t):
    for strand in range(2):
        path = []
        for i in range(34):
            f = i/33
            a = 4.22*math.pi*f+strand*math.pi
            d = (cos(a), 0, sin(a))
            r = 7+25*f+3*sin(8*f)
            q = add(mul(d, r), (6*sin(f*5), -35+62*f+strand*4, 0))
            w = .05+sin(math.pi*f)**.65
            path.append((q, mul(d, w*3.6), (0, w*(9-3*strand), 0)))
        ribbon(m, path, c if not strand else "2AB6BC", t)
        # Three tapered highlights follow each helical blade's outer ridge.
        for start, end in [(3, 9), (12, 20), (22, 31)]:
            loops, centres = [], []
            for i in range(start, end+1):
                q, radial, _ = path[i]
                u = unit(radial)
                w = .09+sin(math.pi*(i-start)/(end-start))**.68
                p = add(add(q, radial), mul(u, w*1.5))
                centres.append(p)
                loops.append(circle(p, w*1.14, 3, 0, u, Y))
            sweep(m, loops, centres, lambda _, j: (ICE, "79EDE8", "F8FFFF")[j], True)
    for i, a in enumerate([.5, 2.4, 5.3]):
        jewel(m, (32*cos(a), 8+i*9, 32*sin(a)), 2.6, 6, t, False)


def lightning(m, c, t):
    # The folds reverse direction twice. Each span is a separate, solid chisel cut.
    for x, y, scale in [(0, 0, 1), (23, 8, .38), (-23, -12, .34)]:
        def p(u, v, z=0):
            return x+u*scale, y+v*scale, z*scale
        for a, b, d in [((-17, -4), (2, 37), (18, 37)),
                        ((-17, -4), (6, 9), (17, 9)), ((-14, -40), (-2, 9), (17, 9))]:
            poly = [p(*v) for v in (a, b, d)]
            centre = mul(add(add(*poly[:2]), poly[2]), 1/3)
            fin(m, poly, centre, Z, 7*scale, c, t, True)
    for i, a in enumerate(around(4, math.pi/4)):
        q = (31*cos(a), 31*sin(a), 0)
        for axis in (X, Y):
            rod(m, q, sub(q, mul(axis, dot(q, axis)*.44)), 1.6, t, 1, 4, True)


def lawn(m, c, t):
    lathe(m, O, [(-22, 0, "3A4862"), (-14, 19, c, 0, 0, -.2),
                 (-7, 29, t, 0, 0, -.32), (-3, 30, "438452", 0, 0, -.43),
                 (0, 28, "8ECF5B", 0, 0, -.51)], 12)


def pocket_island(m, c, t):
    lawn(m, c, t)
    ring(m, (0, -6, 0), 34, 2.9, "2DCEF1", 24, -.08)
    for x, z, h in [(-6, 6, 30), (8, 7, 22)]:
        lathe(m, (x, 0, z), [(0, 15, c), (.47*h, 9, "648385", 1, 0),
                              (.77*h, 5, "DFFAFF", 2, 0), (h, 0, ICE, 4, 0)], 7)
    for x, z, h in [(-13, -8, 17), (9, -11, 22), (18, -4, 14)]:
        pine(m, (x, 0, z), h, ("105C57", "218955", "6ACE71"), 5)


def leaf(m, a, b, width, c, t, across, bulge):
    loops, centres = [], []
    normal = unit(cross(sub(b, a), across))
    for i in range(8):
        u = i/7
        w = .012+sin(math.pi*u)**.82
        p = add(lerp(a, b, u), mul(bulge, w))
        centres.append(p)
        loops.append([add(p, mul(v, w*width*f)) for v, f in
                      [(across, 1), (normal, .34), (across, -1), (normal, -.34)]])
    sweep(m, loops, centres, lambda i, j: mix(c, t, (.38 if j in (1, 2) else .03)+.36*i/7))
    for i in range(0, 6, 2):
        rod(m, loops[i][3], loops[i+2][3], width*.06, t, width*.04, 3)


def plant(m, c, t):
    gem(m, (0, -20, 0), (15, 17, 14), "AC4F1E", "FFCC4B", 9, 4)
    rod(m, (0, -12, 0), (0, 9, 0), 3.2, "188354", 1.9, 7, tip=c)
    for s in (-1, 1):
        leaf(m, (0, s+4, 0), (s*34, 27+s*6, s*5), 13, "15965E" if s < 0 else c,
             t, unit((-.29*s, .48, .84)), (0, 7.5, 0))
    for a in around(5):
        rod(m, (0, -31, 0), (17*cos(a), -20, 17*sin(a)), 2, GOLD, 0, 4)


def life(m, c, t):
    for k in range(2):
        path = []
        for i in range(23):
            f = i/22
            a = 2.7*math.pi*f+k*math.pi
            d = (cos(a), 0, sin(a))
            q = add(mul(d, 14+3*sin(f*math.pi)), (0, -35+70*f, 0))
            path.append((q, mul(d, 3.55), (0, 4, 0)))
            if k == 0 and i % 3 == 1 and abs(i-11) > 3:
                rod(m, q, (-q[0], q[1], -q[2]), .98, t, n=4, glow=True)
        ribbon(m, path, c if k == 0 else "FFAB32", t, True)
    gem(m, O, (10, 13, 10), c, t, 8, 3, True)
    ring(m, O, 30, 1.32, GOLD, 26, .29, .14)


def hourglass(m, c, t):
    for sign in (-1, 1):
        p = (0, sign*30, 0)
        lathe(m, p, [(-3, 20, c), (-1, 24, t), (1, 24, c), (3, 20, t)], 12)
        # Frosted crystal ribs around an open cutaway, keeping the sand visible.
        for a in around(8):
            q = (17*cos(a), sign*27, 17*sin(a))
            rod(m, (2*cos(a), 0, 2*sin(a)), q, .75, "74CFEB", 1.65, 3, tip="DFFAFF")
    for a in around(4, math.pi/4):
        p = (21*cos(a), 0, 21*sin(a))
        lathe(m, p, [(-28, 2.5, c), (-21, 1.5, t), (21, 1.5, c), (28, 2.5, t)], 5)
        jewel(m, p, 3, 5, LIGHT, False)
    lathe(m, O, [(-27, 15, GOLD), (-23, 10, LAMP), (-17, 0, t)], 10, True)
    lathe(m, O, [(2, 1, LAMP), (17, 11, GOLD), (19, 11, t)], 10, True)
    rod(m, (0, -18, 0), (0, 3, 0), 1, LIGHT, n=5, glow=True)


def amethyst(m, c, t):
    for x, z, h, r, dx, dz in [(0, 2, 63, 12, 4, 0), (-11, 0, 44, 9, -17, 3),
                                (12, 3, 35, 10, 17, 6), (-6, -10, 26, 8, -5, -14),
                                (9, -8, 22, 7, 11, -9)]:
        crystal(m, (x, 0, z), r, h, (dx, dz), c, t, phase=h*.1)
    for i, a in enumerate(around(8)):
        gem(m, (17*cos(a), 1, 15*sin(a)), (7, 5, 6), "583B9E", c, 5, 2, phase=a)


def pocket_village(m, c, t):
    lawn(m, "755346", "DAA05F")
    cottage(m, (0, 0, 0), 1.64, c, -.23, t)
    pine(m, (19, 0, 9), 25, ("244C49", "177A57", "4BC078"), 5)
    for i in (-1, 0, 1):
        gem(m, (-4-i*5, .4, -20-i*2), (3, .75, 2), "C9B18E", n=5, rows=1)


def north_star(m, c, t):
    star(m, O, 40, 8, c, t, .32)
    star(m, (0, 0, -9), 17, 8, t, "FFFFFF", .52)
    star(m, (0, 0, 9), 17, 8, t, "FFFFFF", .52)
    for a in around(8, math.pi/8):
        jewel(m, (22*cos(a), 22*sin(a), 0), 1.7, 3, t)


def cosmos(m, c, t):
    gem(m, O, (21, 21, 21), c, "384EDC", 10, 4)
    for i, a in enumerate(around(2)):
        track = ring(m, O, 34+i*4, 1.49, GOLD, 24, .42*cos(a), .54*cos(a), True)
        for j in (1, 9, 17):
            star(m, track[j], 4, 4, t, "FFFFFF", .32)
    ring(m, O, 22, 1.4, t, 20, .2, -.38, True)
    for i, a in enumerate(around(8)):
        h = 13*sin(i*4)
        r = math.sqrt(21**2-h**2)
        jewel(m, (r*cos(a), h, r*sin(a)), 1.8, 3.1, t)
    # An inlaid constellation winds around the indigo planet, below the gold hoops.
    constellation = []
    for i, a in enumerate(around(16, .18)):
        h = 11*cos(a-.62)+3*sin(5*a)
        r = math.sqrt(21.5**2-h**2)
        p = (r*cos(a), h, r*sin(a))
        constellation.append(p)
        jewel(m, p, 1.28 if i % 4 else 2.3, 1.84 if i % 4 else 3.2,
              ("FFF1AF", "BDA6FF", ICE, "FFB4DD")[i % 4])
    for i, (a, b) in enumerate(edges(constellation)):
        if i % 4 != 3:
            rod(m, a, b, .49, "8E81FF", .34, 3, True, "C9BFFF")


def liquid(m, c, t):
    lathe(m, O, [(-37, 0, c), (-11, 19, "2379CE"), (-4, 22, t),
                 (3, 22, mix(c, t, .62)), (17, 15, c), (38, 0, t)], 8)
    ring(m, O, 32, 2.1, t, 24)
    for i, a in enumerate(around(6)):
        jewel(m, (31*cos(a), 0, 31*sin(a)), 3, 6, t, False)


def stone(m, c, t):
    rng = random.Random(161)
    for i, a in enumerate(around(7)):
        p = (18*cos(a), -7+rng.uniform(-4, 5), 16*sin(a))
        r = rng.uniform(9, 14)
        crystal(m, p, r, 2.4*r, (9*cos(a), 8*sin(a)), c, t, n=5, phase=a)
    gem(m, (0, 4, 0), (26, 31, 23), c, t, 7, 3)
    gem(m, (0, -12, 0), (24, 17, 24), shade(c, .64), c, 8, 2)


def flame(m, c, t):
    gem(m, (0, 3, 0), (14, 28, 14), c, t, 9, 3, True)
    for i, a in enumerate(around(7)):
        p = (10*cos(a), -20, 10*sin(a))
        q = (27*cos(a+.24), 9+17*(i % 2), 27*sin(a+.24))
        rod(m, p, q, 9.4, c, 0, 6, tip=t)
        rod(m, p, (0, -31, 0), 9.4, shade(c, .6), 0, 6)
        jewel(m, add(q, (0, 6, 0)), 1.69, 3.77, t)
    rod(m, (0, 14, 0), (6, 43, -4), 10, t, 0, 7, True, "FFFB96")


def mist(m, c, t):
    gem(m, O, (16, 14, 15), c, t, 9, 3)
    for i, a in enumerate(around(3)):
        track = ring(m, O, 29+i*2, 1.9, mix(c, t, .24*i), 20, .91*cos(a), sin(a))
        for j in (3, 12):
            gem(m, track[j], (4, 4, 4), c, t, 5, 2)
    star(m, (0, 0, -14), 9, 4, t, "FFFFFF", .29)


def bio(m, c, t):
    gem(m, (0, 1, 0), (18, 29, 18), c, t, 9, 4)
    for i, a in enumerate(around(6)):
        d, side = (cos(a), 0, sin(a)), (-sin(a), 0, cos(a))
        leaf(m, (0, -28, 0), add(mul(d, 17), (0, 17+i%2*8, 0)), 10,
             "14775D" if i % 2 else c, t, side, mul(d, 16))
    jewel(m, (0, 31, 0), 4.2, 7.4, t, False)


def metal(m, c, t):
    # A regular dodecahedron. Group coplanar pentagons by the normals of its dual.
    g = (1+math.sqrt(5))/2
    verts = [(i, j, k) for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)]
    axes = []
    for i in (-1, 1):
        for j in (-1, 1):
            for k in range(3):
                p, a = (0, i/g, j*g), (0, i*g, j)
                verts.append(p[k:]+p[:k])
                axes.append(unit(a[k:]+a[:k]))
    for axis in axes:
        pent = sorted(verts, key=lambda p: -dot(axis, p))[:5]
        u, v = unit(cross(axis, (1, 1, 1))), None
        v = cross(axis, u)
        pent.sort(key=lambda p: math.atan2(dot(p, v), dot(p, u)))
        rim = [mul(p, 16) for p in pent]
        centre = mul(axis, dot(axis, rim[0]))
        inset = [add(lerp(centre, p, .8), mul(axis, 1.7)) for p in rim]
        for (a, b), (e, d) in zip(edges(rim), edges(inset)):
            m.quad(a, b, d, e, t, axis)
            m.tri(e, d, add(centre, mul(axis, 4)), [c, c, mix(c, t, .32)], axis)
        jewel(m, add(centre, mul(axis, 4)), 1.8, 2.1, t)
    ring(m, O, 34, 2.2, GOLD, 28, .38, -.25)


SCENES = {
    "workbench_ring": workbench, "world_ocean_disc": ocean, "world_island": island,
    "world_clouds_rain": clouds, "world_forest": forest, "world_creature_deer": deer,
    "world_bird": bird, "world_fish": fish, "world_village": village,
    "world_campfire": campfire, "world_lighthouse": lighthouse, "world_city": city,
    "world_volcano_lava": volcano, "world_rainbow": rainbow, "world_crystals": crystals,
    "world_flowers": flowers, "world_sun": sun, "world_moon": moon,
    "world_star_rings": orbits, "stars": stars,
}
PIECES = {
    "elem_water": water, "elem_fire": fire, "elem_earth": earth, "elem_wind": wind,
    "elem_cloud": lambda m, c, t: cloud(m, O, 40, mix(c, t, .38), "FFFBFF", 25),
    "elem_lightning": lightning, "elem_island": pocket_island, "elem_plant": plant,
    "elem_life": life, "elem_hourglass": hourglass, "elem_sun": sun, "elem_moon": moon,
    "elem_crystal": amethyst, "elem_village": pocket_village, "elem_star": north_star,
    "elem_cosmos": cosmos, "orb_liquid": liquid, "orb_stone": stone, "orb_flame": flame,
    "orb_mist": mist, "orb_bio": bio, "orb_metal": metal,
}
# One baked palette per shared mesh. Preserve every alternative on the mesh extras.
REPRESENTATIVE = dict(orb_liquid="rain", orb_stone="rock", orb_flame="lava",
                      orb_mist="steam", orb_bio="forest", orb_metal="city")


def catalog():
    groups = {}
    for row in json.loads((ASSETS/"data/elements_recipes.json").read_text(encoding="utf-8"))["elements"]:
        for key in ("primaryColor", "accentColor"):
            check(len(rgb(row[key])) == 3, row["id"])
        check(type(row["emissive"]) is bool, row["id"])
        groups.setdefault(row["modelKey"], []).append(
            {key: row[key] for key in ("id", "primaryColor", "accentColor", "emissive")})
    check(groups.keys() == PIECES.keys(), f"modelKey mismatch: {groups.keys() ^ PIECES.keys()}")
    return groups


def build(key, groups):
    mesh = Mesh()
    extras = {}
    if key in SCENES:
        SCENES[key](mesh)
    else:
        rows = groups[key]
        owner = REPRESENTATIVE.get(key, rows[0]["id"])
        palette = next(row for row in rows if row["id"] == owner)
        PIECES[key](mesh, palette["primaryColor"], palette["accentColor"])
        mesh.fit(radius=42)
        extras = dict(palette=owner, elements=rows)
    return mesh, extras


# ---- glTF 2.0. Each nonempty face group is one unindexed TRIANGLES primitive. ----

UNLIT = "KHR_materials_unlit"
GROUNDED = {"world_island", "world_forest", "world_flowers", "world_village", "world_campfire",
            "world_lighthouse", "world_crystals", "world_city", "world_volcano_lava"}


def material(key, glow):
    pbr = dict(baseColorFactor=[1, 1, 1, 1])
    mat = dict(name="Unlit" if glow else "PBR", pbrMetallicRoughness=pbr)
    if glow:
        mat["extensions"] = {UNLIT: {}}
        if key in ("stars", "world_rainbow"):
            mat["doubleSided"] = True
        if key == "world_lighthouse":
            mat["alphaMode"] = "BLEND"
    else:
        pbr.update(metallicFactor=.08, roughnessFactor=.72)
        if key == "elem_water":
            mat["alphaMode"] = "BLEND"
    return mat


def metres(p):
    return f32(mul(p, .001))


def write_glb(path, mesh, extras):
    key = path.stem
    primitives, materials, views, accessors = [], [], [], []
    data = bytearray()

    def attribute(name, values):
        width = 4 if name == "COLOR_0" else 3
        offset = len(data)
        pack = struct.Struct(f"<{width}f").pack
        for value in values:
            data.extend(pack(*value))
        acc = dict(bufferView=len(views), componentType=5126, type=f"VEC{width}", count=len(values))
        if name == "POSITION":
            acc["min"], acc["max"] = bounds(values)
        views.append(dict(buffer=0, byteOffset=offset, byteLength=len(data)-offset, target=34962))
        accessors.append(acc)
        return len(accessors)-1

    for glow, group in enumerate(mesh.faces):
        if not group:
            continue
        points, normals, colors = [], [], []
        for i, (tri, tints, _) in enumerate(group):
            # Derive flat normals and accessor bounds from the rounded positions.
            a, b, c = map(metres, tri)
            points.extend((a, b, c))
            if not glow:
                normal = cross(sub(b, a), sub(c, a))
                check(length(normal) > 0, f"{key}: collapsed PBR triangle {i}")
                normals.extend([unit(normal)]*3)
            colors.extend(map(linear, tints))
        attrs = {"POSITION": attribute("POSITION", points)}
        if not glow:
            attrs["NORMAL"] = attribute("NORMAL", normals)
        attrs["COLOR_0"] = attribute("COLOR_0", colors)
        primitives.append(dict(attributes=attrs, material=len(materials), mode=4))
        materials.append(material(key, glow))

    doc = dict(asset=dict(version="2.0", generator="Genesis Lab"), scene=0,
               scenes=[dict(nodes=[0])], nodes=[dict(name=key, mesh=0)],
               meshes=[dict(name=key, primitives=primitives,
                            extras=dict(modelKey=key, units="m", **extras))],
               materials=materials, accessors=accessors, bufferViews=views,
               buffers=[dict(byteLength=len(data))])
    if mesh.faces[1]:
        doc["extensionsUsed"] = [UNLIT]
    meta = json.dumps(doc, separators=(",", ":"), allow_nan=False).encode("utf-8")
    meta += b" " * (-len(meta) % 4)
    data.extend(b"\x00" * (-len(data) % 4))
    with path.open("wb") as out:
        out.write(struct.pack("<4sII", b"glTF", 2, 28+len(meta)+len(data)))
        out.write(struct.pack("<I4s", len(meta), b"JSON"))
        out.write(meta)
        out.write(struct.pack("<I4s", len(data), b"BIN\x00"))
        out.write(data)


def read_glb(path):
    raw = path.read_bytes()
    check(len(raw) >= 28 and struct.unpack_from("<4sII", raw) == (b"glTF", 2, len(raw)),
          f"{path.name}: invalid GLB header")
    offset = 12
    chunks = []
    for expected in (b"JSON", b"BIN\x00"):
        check(offset+8 <= len(raw), f"{path.name}: missing {expected}")
        size, tag = struct.unpack_from("<I4s", raw, offset)
        offset += 8
        check(tag == expected and size % 4 == 0 and offset+size <= len(raw),
              f"{path.name}: invalid {expected} chunk")
        chunks.append(raw[offset:offset+size])
        offset += size
    check(offset == len(raw), f"{path.name}: unexpected trailing data")
    meta, data = chunks
    check(meta.rstrip(b" ").endswith(b"}") and len(meta)-len(meta.rstrip(b" ")) <= 3,
          f"{path.name}: invalid JSON padding")
    doc = json.loads(meta)
    size = doc["buffers"][0]["byteLength"]
    check(doc["asset"]["version"] == "2.0" and doc["buffers"] == [dict(byteLength=size)]
          and 0 <= len(data)-size <= 3 and not any(data[size:]), f"{path.name}: invalid buffer")
    return doc, data[:size], len(raw)


def read_attribute(doc, data, index, name, count):
    acc = doc["accessors"][index]
    view = doc["bufferViews"][acc["bufferView"]]
    width = 4 if name == "COLOR_0" else 3
    size = count*width*4
    start = view.get("byteOffset", 0)
    check(acc["componentType"] == 5126 and acc["type"] == f"VEC{width}" and acc["count"] == count
          and acc.get("byteOffset", 0) == 0 and view["buffer"] == 0 and view["target"] == 34962
          and "byteStride" not in view and view["byteLength"] == size and start % 4 == 0
          and 0 <= start <= len(data)-size, f"invalid {name} layout")
    values = list(struct.iter_unpack(f"<{width}f", data[start:start+size]))
    check(all(math.isfinite(x) for p in values for x in p), f"non-finite {name}")
    if name == "POSITION":
        check(bounds(values) == (acc["min"], acc["max"]), "POSITION bounds mismatch")
    if name == "COLOR_0":
        check(all(0 <= x <= 1 for p in values for x in p), "COLOR_0 outside [0, 1]")
    return values


def verify_glb(path, mesh, extras):
    key = path.stem
    doc, data, file_bytes = read_glb(path)
    model, = doc["meshes"]
    check(doc["scene"] == 0 and doc["scenes"] == [dict(nodes=[0])]
          and doc["nodes"] == [dict(name=key, mesh=0)], f"{key}: unexpected transform or hierarchy")
    check(model["extras"] == dict(modelKey=key, units="m", **extras), f"{key}: missing metadata")
    check(doc.get("extensionsUsed", []) == ([UNLIT] if mesh.faces[1] else []),
          f"{key}: wrong extensionsUsed")
    groups = [(i, g) for i, g in enumerate(mesh.faces) if g]
    check(len(model["primitives"]) == len(doc["materials"]) == len(groups) > 0,
          f"{key}: primitive count")
    points = set()
    counts = [0, 0]
    for prim, (glow, group) in zip(model["primitives"], groups):
        label = f"{key} {'unlit' if glow else 'PBR'}"
        check(prim["mode"] == 4 and "indices" not in prim and
              doc["materials"][prim["material"]] == material(key, glow), f"{label}: material or mode")
        attrs = prim["attributes"]
        expected = {"POSITION", "COLOR_0"} if glow else {"POSITION", "NORMAL", "COLOR_0"}
        check(attrs.keys() == expected, f"{label}: attributes")
        arrays = {k: read_attribute(doc, data, v, k, 3*len(group)) for k, v in attrs.items()}
        positions = arrays["POSITION"]
        counts[glow] = len(positions)//3
        points.update(positions)
        for i, (tri, tints, out) in enumerate(group):
            j = 3*i
            a, b, c = positions[j:j+3]
            normal = cross(sub(b, a), sub(c, a))
            check(length(normal) > 1e-14 and dot(normal, out) > 0,
                  f"{label}: degenerate or inward triangle {i}")
            check((a, b, c) == tuple(map(metres, tri)), f"{label}: vertex mismatch at {i}")
            if not glow:
                direction = unit(normal)
                for n in arrays["NORMAL"][j:j+3]:
                    check(abs(length(n)-1) < 1e-6 and math.dist(n, direction) < 1e-6 and dot(n, out) > 0,
                          f"{label}: invalid normal at {i}")
            for color, tint in zip(arrays["COLOR_0"][j:j+3], tints):
                check(math.dist(color, linear(tint)) < 1e-7, f"{label}: linear color mismatch at {i}")

    lo, hi = bounds(points)
    limit = 2.17 if key == "stars" else .36
    check(all(-limit <= a < b <= limit for a, b in zip(lo, hi)) and max(sub(hi, lo)) > .01,
          f"{key}: implausible AABB {lo}, {hi}")
    if key in PIECES:
        check(abs(max(map(length, points))-.042) < 1e-7, f"{key}: wrong hand scale")
    if key in ("workbench_ring", "world_ocean_disc"):
        radii = [math.hypot(x, z) for x, _, z in points]
        inner, outer = (.266, .335) if key == "workbench_ring" else (0, .265)
        check(abs(min(radii)-inner) < 1e-7 and abs(max(radii)-outer) < 1e-7,
              f"{key}: wrong inner/outer radius")
    if key == "workbench_ring":
        for a in around(8, math.pi/8)[:4]:
            rim = circle((301*cos(a), 39, 301*sin(a)), 26, 12)
            check(set(map(metres, rim)) <= points, f"{key}: misplaced tray at {a}")
    if key == "world_ocean_disc":
        flat = [y for x, y, z in points if math.hypot(x, z) < .201]
        check(flat and all(abs(y-.029) < 1e-7 for y in flat), f"{key}: wrong waterline")
    if key == "stars":
        check(not counts[0] and doc["materials"][0].get("doubleSided")
              and all(abs(length(p)-2.16) < 2e-7 for p in points), "invalid star shell")

    # Each foundation contact must survive serialization as an actual mesh vertex.
    contacts = set(map(metres, mesh.contacts))
    check(bool(contacts) == (key in GROUNDED) and contacts <= points, f"{key}: missing contacts")
    error = max((abs(y-island_height(x, z)) for x, y, z in contacts), default=0.)
    check(error < 1e-7, f"{key}: terrain gap {error} m")
    return dict(file=path.name, triCount=sum(counts), pbrTris=counts[0], unlitTris=counts[1],
                aabbMin=lo, aabbMax=hi, fileBytes=file_bytes, contactCount=len(contacts),
                maxContactError=error)


def verify_budget(triangles, size):
    check(triangles < 35_000, f"triangle budget exceeded: {triangles}")
    check(size < 4.5*1024**2, f"disk budget exceeded: {size}")


def generate(stage, groups):
    models = {}
    for key in [*SCENES, *PIECES]:
        mesh, extras = build(key, groups)
        path = stage/f"{key}.glb"
        write_glb(path, mesh, extras)
        models[key] = verify_glb(path, mesh, extras)
    check(len(models) == 42 and len(groups) == 22 and groups.keys() <= models.keys(),
          "model coverage incomplete")
    totals = {field: sum(row[field] for row in models.values())
              for field in ("triCount", "pbrTris", "unlitTris", "fileBytes", "contactCount")}
    check(totals["contactCount"] >= 600, "terrain contact coverage incomplete")
    totals.update(modelCount=len(models), modelKeyCount=len(groups),
                  elementCount=sum(map(len, groups.values())),
                  maxContactError=max(row["maxContactError"] for row in models.values()))
    manifest = dict(schemaVersion=1, units="m", summary=totals, models=models)
    index = stage/"manifest.json"
    index.write_text(json.dumps(manifest, indent=2, allow_nan=False)+"\n", encoding="utf-8")
    verify_budget(totals["triCount"], totals["fileBytes"]+index.stat().st_size)
    return totals


def negative_checks(scratch, groups):
    """Corrupt only the disposable second build and require the intended failure."""
    def rejects(reason, operation, *args):
        try:
            operation(*args)
        except ValueError as exc:
            if reason in str(exc):
                return
            raise
        raise ValueError(f"validator accepted bad input: {reason}")

    path = scratch/"world_lighthouse.glb"
    mesh, extras = build(path.stem, groups)
    raw = path.read_bytes()
    doc, data, _ = read_glb(path)
    path.write_bytes(raw[:-4])
    rejects("invalid GLB header", read_glb, path)
    attrs = doc["meshes"][0]["primitives"][0]["attributes"]
    for name, value, reason in [("POSITION", math.nan, "non-finite POSITION"),
                                ("NORMAL", 2., "invalid normal"),
                                ("COLOR_0", -1., "COLOR_0 outside")]:
        view = doc["accessors"][attrs[name]]["bufferView"]
        offset = len(raw)-len(data)+doc["bufferViews"][view]["byteOffset"]
        broken = bytearray(raw)
        struct.pack_into("<f", broken, offset, value)
        path.write_bytes(broken)
        rejects(reason, verify_glb, path, mesh, extras)
    path.write_bytes(raw)
    mesh.contacts.append(max(mesh.points(), key=lambda p: p[1]))
    rejects("terrain gap", verify_glb, path, mesh, extras)
    rejects("triangle budget", verify_budget, 35_000, 0)
    rejects("disk budget", verify_budget, 0, 4_718_592)


def main():
    groups = catalog()
    OUTPUT.mkdir(parents=True, exist_ok=True)
    # Publish only after two independent builds agree and validation fails closed.
    with TemporaryDirectory(dir=OUTPUT) as directory:
        stage = Path(directory)
        repeat = stage/"repeat"
        repeat.mkdir()
        totals = generate(stage, groups)
        generate(repeat, groups)
        files = [stage/f"{key}.glb" for key in [*SCENES, *PIECES]]+[stage/"manifest.json"]
        for path in files:
            check(path.read_bytes() == (repeat/path.name).read_bytes(), f"nondeterministic: {path.name}")
        negative_checks(repeat, groups)
        for path in files:
            path.replace(OUTPUT/path.name)
    print(f"PASS | {totals['modelCount']}/42 GLBs | {totals['triCount']:,} tris "
          f"({totals['pbrTris']:,} PBR + {totals['unlitTris']:,} unlit) | {totals['fileBytes']:,} bytes")
    print(f"PASS | {totals['elementCount']} elements, {len(groups)}/{len(groups)} modelKeys | "
          f"{totals['contactCount']} contacts, max error {totals['maxContactError']:.3g} m")
    print(f"PASS | {len(files)} byte-identical files across two builds | negative checks passed")


if __name__ == "__main__":
    main()

