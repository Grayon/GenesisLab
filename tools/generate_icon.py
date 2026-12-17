#!/usr/bin/env python3
"""Genesis Lab launcher, drawn from geometry in Display P3. Standard library only.

Back to front: indigo star field and alchemical dial, then a floating island
and its crystalline seed. Dark/light separation follows PICO R03, with C2
glass facets and M2 metallic highlights. The palette is the game's own.
"""
from math import atan2, ceil, cos, exp, hypot, pi, sin, sqrt
from pathlib import Path
from random import Random
from struct import pack, unpack_from
import zlib

N = 1024
SS = 4
RES = Path(__file__).resolve().parents[1] / "app/src/main/res"
TAU = 2 * pi
SIGNATURE = b"\x89PNG\r\n\x1a\n"


def chunk(kind, data):
    return pack(">I", len(data)) + kind + data + pack(">I", zlib.crc32(kind + data))


def save(path, rgba, artwork=True):
    path.parent.mkdir(exist_ok=True, parents=True)
    header = pack(">IIBBBBB", N, N, 8, 6, 0, 0, 0)
    raw = b"".join(b"\0" + rgba[i:i + 4*N] for i in range(0, len(rgba), 4*N))
    png = SIGNATURE + chunk(b"IHDR", header)
    if artwork:
        # Display P3 (D65, sRGB transfer). Include the system ICC where available.
        profile = Path("/System/Library/ColorSync/Profiles/Display P3.icc")
        if profile.is_file():
            png += chunk(b"iCCP", b"Display P3\0\0" + zlib.compress(profile.read_bytes()))
        png += chunk(b"cICP", bytes((12, 13, 0, 1)))
    png += chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    path.write_bytes(png)
    # Verify the actual on-disk stream, dimensions, CRCs, row lengths and pixels.
    data = path.read_bytes()
    assert data[:8] == SIGNATURE
    pos, tags = 8, {}
    while pos < len(data):
        length, tag = unpack_from(">I4s", data, pos)
        value = data[pos+8:pos+8+length]
        assert zlib.crc32(tag + value) == unpack_from(">I", data, pos+8+length)[0]
        tags[tag] = value
        pos += 12 + length
    assert pos == len(data) and tags[b"IHDR"] == header and tags[b"IEND"] == b""
    assert len(raw) == N * (4*N + 1) and zlib.decompress(tags[b"IDAT"]) == raw
    assert min(rgba[3::4]) == 0 and max(rgba[3::4]) == 255
    print(f"{path.name:26} {N} x {N}  RGBA8  {len(data):7} bytes", flush=True)


def mix(a, b, t):
    return tuple(round(x + (y-x)*t) for x, y in zip(a, b))


def star(buf, x, y, radius, color, rays=False, glow_only=False):
    extent = ceil(radius * 2)
    for j in range(max(0, y-extent), min(N, y+extent+1)):
        for i in range(max(0, x-extent), min(N, x+extent+1)):
            dx, dy = abs(i-x) / radius, abs(j-y) / radius
            r2 = dx*dx + dy*dy
            t = .34*exp(-r2*2)
            if rays:
                t += max(0, min(1, (1.1 - dx - dy*.74 - 11*dx*dy)*5))
            elif not glow_only:
                t += max(0, min(1, (.64 - sqrt(r2))*radius + .5))
            at = (j*N+i)*4
            if t > .002 and buf[at+3]:
                buf[at:at+3] = bytes(mix(buf[at:at+3], color, min(1, t)))


def firmament():
    buf = bytearray(N*N*4)
    for j in range(N):
        y = j + .5 - N/2
        for i in range(N):
            x = i + .5 - N/2
            r = hypot(x, y)
            if r > 513:
                continue
            # 155 degree gradient, a violet limb and a cyan aureole behind the seed.
            g = .5 + (.423*x + .906*y) / N
            violet = exp(-((r-327)/103)**2)
            light = exp(-(x*x/24000 + (y+118)**2/30000))
            halo = exp(-abs(r-374)/17)
            rim = exp(-abs(r-509)/3)
            rgb = (int(7 + 22*g + 28*violet + 10*light + 89*halo + 35*rim),
                   int(10 + 14*g + 14*violet + 126*light + 47*halo + 38*rim),
                   int(43 + 39*g + 59*violet + 134*light + 17*halo + 63*rim))
            if 333 < r < 412:
                a = atan2(y, x)
                # Raised gold band, dark bevel and a wire-fine inner rail.
                t = min(1, .54 + .30*sin(4*a+.7) + .17*cos(9*a) - .045*(r-374))
                gold = mix((197, 97, 28), (255, 247, 165), max(0, t))
                edge = abs(r-374)
                if edge < 9:
                    if edge > 5:
                        gold = (255, 239, 172) if r < 374 else (194, 108, 49)
                    rgb = mix(rgb, gold, min(1, 9-edge))
                for radius, width, strength in ((345, 1.8, .83), (403, 1.3, .64)):
                    rgb = mix(rgb, (255, 215, 127), max(0, min(1, width-abs(r-radius)))*strength)
                tick = round(a*96/TAU)
                major = tick % 4 == 0
                if 389 < r < (406 if major else 397):
                    d = abs(a - tick*TAU/96)*r
                    rgb = mix(rgb, (255, 220, 126), max(0, min(1, (2.6 if major else 1.4)-d)))
            alpha = 255
            if r > 511:
                coverage = sum((x+(u+.5)/SS-.5)**2 + (y+(v+.5)/SS-.5)**2 <= 512**2
                               for u in range(SS) for v in range(SS))
                alpha = round(255*coverage/SS**2)
            at = (j*N+i)*4
            if alpha:
                buf[at:at+4] = bytes((*rgb, alpha))
    rng = Random(634)
    for _ in range(430):
        x, y = rng.randrange(N), rng.randrange(N)
        r = hypot(x-512, y-512)
        if r < 326 or 419 < r < 491:
            star(buf, x, y, rng.uniform(.65, 2.9), rng.choice(
                [(162, 196, 255), (255, 227, 163), (126, 127, 200)]))
    for k in range(12):
        x, y = round(512+374*cos(k*TAU/12)), round(512+374*sin(k*TAU/12))
        star(buf, x, y, 35 if k % 3 == 0 else 13, (255, 251, 191), True)
    for x, y, r in [(300, 322, 21), (678, 275, 13), (735, 363, 25), (365, 244, 8),
                    (258, 426, 9), (716, 713, 10), (323, 725, 14), (585, 792, 11)]:
        star(buf, x, y, r, (255, 242, 186), True)
    return buf


class Facets:
    """4x supersampled scan-line rasterizer with vertical gradients per facet."""
    def __init__(self):
        self.width = N * SS
        self.pixels = bytearray(self.width**2 * 4)

    def face(self, colors, *points):
        colors = [bytes.fromhex(c) for c in colors.split()]
        points = [(x*SS, y*SS) for x, y in points]
        low, high = min(y for _, y in points), max(y for _, y in points)
        edges = list(zip(points, points[1:]+points[:1]))
        for j in range(ceil(low-.5), ceil(high-.5)):
            y = j+.5
            xs = sorted(x1 + (x2-x1)*(y-y1)/(y2-y1) for (x1, y1), (x2, y2) in edges
                        if (y1 <= y) != (y2 <= y))
            rgb = mix(colors[0], colors[-1], (y-low)/(high-low))
            pixel = bytes((*rgb, 255))
            for left, right in zip(xs[::2], xs[1::2]):
                a, b = ceil(left-.5), ceil(right-.5)
                at = 4*(j*self.width+a)
                self.pixels[at:at+(b-a)*4] = pixel*(b-a)

    def oval(self, x, y, w, h, colors):
        self.face(colors, *((x+w*cos(i*TAU/96), y+h*sin(i*TAU/96)) for i in range(96)))

    def render(self):
        # All subpixels are opaque pigment or transparent black. Divide by
        # covered samples only to keep straight-alpha edges free of dark fringes.
        out = bytearray(N*N*4)
        for y in range(150, 880):
            for x in range(150, 875):
                start = 4*SS*(y*self.width+x)
                block = b"".join(self.pixels[p:p+4*SS] for p in
                                 range(start, start+4*SS*self.width, 4*self.width))
                count = sum(block[3::4]) // 255
                if count:
                    at = 4*(y*N+x)
                    rgb = [round(sum(block[i::4])/count) for i in range(3)]
                    out[at:at+4] = bytes((*rgb, round(255*count/SS**2)))
        return out


def pine(canvas, x, y, height):
    face = canvas.face
    w = height*.24
    face("512751 472467", (x-w*.12, y), (x+w*.12, y), (x+w*.1, y-height*.4), (x-w*.1, y-height*.4))
    for level in range(3):
        r = w*(1-level*.18)
        base = y-height*(.1+.224*level)
        tip = (x, base-height*.45)
        face("53F8AC 087C84", tip, (x-r, base-3), (x, base+4))
        face("25C197 16416F", tip, (x, base+4), (x+r, base-3))


def island():
    c = Facets()
    f = c.face
    # A hanging geode. Neighbouring facets share vertices so there are no seams.
    lip = [(218, 553), (287, 597), (379, 620), (482, 643), (608, 628), (715, 596), (805, 554)]
    belt = [(246, 615), (317, 666), (400, 718), (505, 777), (620, 711), (704, 665), (773, 615)]
    keel = (496, 826)
    faces = ["6BAEFB 3752B9", "5385E3 292986", "7770EB 273399",
             "415AD5 30227C", "24397E 522B98", "273177 3959B9"]
    shadows = ["2B49B1 7579F2", "2D48A5 552F8C", "3C369D 8253DB",
               "152265 5344CC", "172160 4034A1", "263081 7454DE"]
    for k in range(6):
        a, b, u, v = lip[k], lip[k+1], belt[k], belt[k+1]
        f(faces[k], a, b, u)
        f(shadows[k], u, v, b)
        f(faces[k] if k < 3 else shadows[k], u, v, keel)
    f("71C4FF 5641EB", (400, 718), (505, 777), keel)
    f("251759 4066F0", (505, 777), (620, 711), keel)
    f("FCB34C FFFBC2", (608, 628), (612, 633), (586, 684), (595, 699), (533, 758),
      (587, 698), (579, 685))
    f("65E1DE 2699A1", *lip, (748, 497), (603, 461), (400, 467), (282, 504))
    # A warm stratum immediately below the turf.
    for a, b in zip(lip, lip[1:]):
        f("FFF7AB DB8238", a, b, (b[0], b[1]+8), (a[0], a[1]+8))
    f("87E6A1 0CA994", (218, 553), (282, 504), (428, 487), (493, 541), (379, 620), (287, 597))
    f("B5FF9F 27CC96", (218, 553), (333, 545), (287, 597))
    f("61EDA7 17B491", (287, 597), (333, 545), (419, 577), (379, 620))
    f("36CCAD 0D7288", (526, 554), (706, 495), (805, 554), (715, 596), (608, 628))
    f("99F996 18CF9F", (526, 554), (687, 521), (754, 567), (608, 628))
    f("94F8AD 2EC09A", (715, 596), (754, 534), (805, 554))
    # Snow-cut peaks and a grove, staggered on either side of the central pool.
    for x, y, h in [(369, 526, 123), (669, 533, 116), (719, 536, 77)]:
        top = (x, y-h)
        f("B2ECFF 357EC4", (x-h*.68, y), top, (x-h*.08, y+9))
        f("5FA2FA 29458A", top, (x+h*.68, y), (x-h*.08, y+9))
        f("FFFFFF B1FBFF", top, (x+h*.28, y-.59*h), (x+.07*h, y-.67*h),
          (x-.06*h, y-.54*h), (x-.16*h, y-.67*h), (x-.28*h, y-.59*h))
    for x, y, h in [(304, 548, 133), (258, 550, 74), (349, 564, 87), (751, 555, 117),
                    (696, 563, 81), (647, 555, 60), (316, 588, 65)]:
        pine(c, x, y, h)
    # Meltwater runs from the luminous pool over the front lip.
    c.oval(512, 549, 144, 45, "12569E 00BDDB")
    f("0A91E6 91FFFD", (487, 569), (604, 572), (541, 602), (456, 625), (407, 626), (434, 600))
    f("9CFFF8 187BFE", (407, 626), (478, 642), (463, 721), (434, 762), (412, 738))
    f("F1FFFF 28C7FF", (407, 626), (422, 629), (421, 714), (412, 738))
    f("77FDFF 6863FF", (443, 635), (461, 638), (444, 771), (432, 799), (429, 714))
    f("FFFFFF 58EDFC", (407, 626), (436, 616), (490, 606), (465, 621), (478, 642))
    c.oval(512, 546, 117, 33, "FCA342 FFF5AC")
    c.oval(512, 545, 104, 26, "0374DB 20E9F6")
    c.oval(512, 544, 68, 15, "00B8FF BCFFFF")
    # Large glass seed. A cool-blue pavilion, transmitting central face and
    # pale reflective crown share a single six-sided outline.
    top, left, right, base = (512, 196), (387, 321), (637, 321), (512, 491)
    l, r = (415, 431), (609, 431)
    a, b, d, e = (453, 294), (566, 294), (463, 413), (563, 413)
    f("87FEFF 00B7F9", top, left, l, base, r, right)
    f("F0FFFF 5FFFFB", top, left, a)
    f("E8FFFF 0EEBFA", top, a, b)
    f("7DEAFD 1689F3", top, b, right)
    f("89FFFC 03E4D3", left, a, d, l)
    f("20C7EE 0676DB", left, l, d)
    f("04ADF6 085BDD", b, right, r, e)
    f("4CD6FE 3440DC", right, r, e)
    f("009CE7 67FFF0", a, b, e, d)
    f("87FFF9 11BEEE", a, (512, 353), b)
    f("83EBFF 105AF3", l, d, base)
    f("00D8F7 185AE4", d, e, base)
    f("0E88FC 313ED7", e, r, base)
    f("FFFFFF 85F9FF", left, top, (457, 288), (450, 305))
    f("EDFFFF 7DFEFC", a, b, (553, 303), (466, 303))
    f("FFFFFF BFFFFE", left, (395, 324), l)
    f("F8FFFF B8FCFF", top, (517, 212), (608, 299))
    f("FFFCBD FFFFFF", (512, 294), (527, 345), (569, 360), (527, 375),
      (512, 427), (497, 375), (455, 360), (497, 345))
    f("FFFFFF FDE580", (512, 310), (523, 352), (555, 360), (523, 368), (512, 411))
    out = c.render()
    star(out, 512, 360, 72, (253, 255, 236), glow_only=True)
    star(out, 449, 291, 24, (255, 255, 255), True)
    star(out, 512, 544, 40, (228, 255, 250), glow_only=True)
    star(out, 606, 565, 10, (255, 255, 224), True)
    return out


def distance_field(rgba):
    """Signed Euclidean distance to the opposite mask, encoded in all four
    channels like the stock PICO SDFs. Clip searches outside the 16 px ramp.
    """
    span = 16
    mask = bytearray(a >= 128 for a in rgba[3::4])
    field = bytearray(len(mask)*4)
    for inside in (0, 1):
        # Nearest opposite pixel along each row.
        horizontal = bytearray(len(mask))
        for y in range(N):
            start = y*N
            d = span
            for i in range(start, start+N):
                d = min(span, d+1) if mask[i] == inside else 0
                horizontal[i] = d
            d = span
            for i in range(start+N-1, start-1, -1):
                d = min(d+1, horizontal[i])
                horizontal[i] = d
        # Local lower envelope of the squared-distance parabolas in each column.
        lut = [bytes([round(127.5*(1+(1 if inside else -1) *
                      min(1, (sqrt(s)-.5)/(span-.5))))]*4) for s in range(span**2+1)]
        for x in range(N):
            col = horizontal[x::N]
            last = -span
            safe_start = safe_end = -1
            for y, dx in enumerate(col):
                if dx == 0:
                    continue
                best = dx*dx
                if best == span**2 and y >= last:
                    # A constant run is at least span pixels from any feature.
                    stop = y
                    while stop < N and col[stop] == span:
                        stop += 1
                    last = stop
                    safe_start, safe_end = y+span, stop-span
                if best < span**2 or not safe_start <= y < safe_end:
                    for j in range(max(0, y-dx+1), min(N, y+dx)):
                        best = min(best, (y-j)**2 + col[j]**2)
                i = (y*N+x)*4
                field[i:i+4] = lut[best]
    assert all((v >= 128) == bit for v, bit in zip(field[3::4], mask))
    return field


def generate():
    background, foreground = firmament(), island()
    flat = background.copy()
    for i in range(0, len(flat), 4):
        a = foreground[i+3]
        if a:
            assert background[i+3] == 255
            for k in range(i, i+3):
                flat[k] = (foreground[k]*a + background[k]*(255-a) + 127)//255
    for i, layer in enumerate((background, foreground)):
        save(RES / f"drawable/icon_3d_layer_{i}.png", layer)
        save(RES / f"drawable/icon_3d_sdf_{i}.png", distance_field(layer), artwork=False)
    save(RES / "mipmap-xxxhdpi/ic_spatial_launcher.png", flat)
    save(RES / "drawable/ic_launcher_foreground.png", flat)


if __name__ == "__main__":
    generate()
