#!/usr/bin/env python3
"""Build the Genesis Lab store pack from the original Vulkan captures.

Rendering uses macOS Swift, Core Graphics and Core Text via stdin. The five
gallery images are copied byte for byte. No package downloads or device access.
Run with --check for a portable, read-only integrity check of the finished pack.
"""

import argparse
import shutil
import struct
import subprocess
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "docs/submission"
ICON = ROOT / "app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png"
GALLERY = {
    "screenshot_01_workbench.png": "live_m6_stage0_v2.png",
    "screenshot_02_rainbow_island.png": "live_m8_rainbow_diorama.png",
    "screenshot_03_lightning_strike.png": "live_m6_lightning.png",
    "screenshot_04_village.png": "live_m6_village.png",
    "screenshot_05_cosmic_finale.png": "live_m6_finale.png",
}
SIZES = {
    "icon_1024x1024.png": (1024, 1024),
    "cover_landscape_1920x1080.png": (1920, 1080),
    "poster_portrait_1080x1440.png": (1080, 1440),
    **{name: (1920, 1080) for name in GALLERY},
}


def check_png(path, expected):
    """Validate the 8-bit non-interlaced RGB/RGBA files used by this pack."""
    data = path.read_bytes()
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):
        raise ValueError(f"Missing PNG signature in {path}")
    pos, channels = 8, None
    stream = bytearray()
    while pos < len(data):
        length, tag = struct.unpack_from(">I4s", data, pos)
        end = pos + 8 + length
        chunk = data[pos + 8:end]
        if zlib.crc32(tag + chunk) != struct.unpack_from(">I", data, end)[0]:
            raise ValueError(f"Bad CRC in {path} {tag!r}")
        pos = end + 4
        if tag == b"IHDR":
            width, height, bits, mode, _, _, interlace = struct.unpack(">IIBBBBB", chunk)
            if (width, height) != expected or bits != 8 or mode not in (2, 6) or interlace:
                raise ValueError(f"Unexpected PNG format in {path} ({width}×{height})")
            channels = 3 if mode == 2 else 4
        elif tag == b"IDAT":
            stream.extend(chunk)
        elif tag == b"IEND":
            break
    else:
        raise ValueError(f"Incomplete PNG in {path}")
    if not channels or len(zlib.decompress(stream)) != height * (1 + width * channels):
        raise ValueError(f"Invalid raster in {path}")
    return len(data)


# Store artwork only. Coordinates in the renderer are top-left, in pixels.
RENDERER = r"""
import AppKit
import CoreText
import ImageIO

let args = CommandLine.arguments
let output = URL(fileURLWithPath: args[1])
let sources = URL(fileURLWithPath: args[2])
let space = CGColorSpace(name: CGColorSpace.sRGB)!
func load(_ url: URL) -> CGImage {
    let source = CGImageSourceCreateWithURL(url as CFURL, nil)!
    return CGImageSourceCreateImageAtIndex(source, 0, nil)!
}
let icon = load(URL(fileURLWithPath: args[3]))
let finale = load(sources.appendingPathComponent("live_m6_finale.png"))
let rainbow = load(sources.appendingPathComponent("live_m8_rainbow_diorama.png"))
let pillar = load(sources.appendingPathComponent("live_m7_iconic.png"))
let gold = 0xFFDC97, ice = 0x88F5FF, white = 0xFFF8E9
func color(_ hex: Int, _ a: CGFloat = 1) -> CGColor {
    CGColor(colorSpace: space, components: [CGFloat(hex >> 16) / 255,
        CGFloat((hex >> 8) & 255) / 255, CGFloat(hex & 255) / 255, a])!
}
func point(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x:x, y:y) }
func oval(_ x: CGFloat, _ y: CGFloat, _ rx: CGFloat, _ ry: CGFloat) -> CGRect {
    CGRect(x:x-rx, y:y-ry, width:2*rx, height:2*ry)
}
func polygon(_ vertices: [(CGFloat,CGFloat)]) -> CGMutablePath {
    let p = CGMutablePath()
    p.addLines(between:vertices.map { point($0.0, $0.1) })
    p.closeSubpath()
    return p
}

struct Canvas {
    let g: CGContext
    let w: CGFloat, h: CGFloat

    init(_ width: Int, _ height: Int) {
        w = CGFloat(width)
        h = CGFloat(height)
        g = CGContext(data:nil, width:width, height:height, bitsPerComponent:8,
            bytesPerRow:0, space:space, bitmapInfo:CGImageAlphaInfo.noneSkipLast.rawValue)!
        g.translateBy(x:0, y:h)
        g.scaleBy(x:1, y:-1)
        g.interpolationQuality = .high
    }

    func save(_ filename: String) {
        let path = output.appendingPathComponent(filename)
        let destination = CGImageDestinationCreateWithURL(path as CFURL, "public.png" as CFString, 1, nil)!
        CGImageDestinationAddImage(destination, g.makeImage()!, nil)
        precondition(CGImageDestinationFinalize(destination), "Could not write \(path)")
    }

    func layer(_ draw: () -> Void) {
        g.saveGState()
        draw()
        g.restoreGState()
    }

    func photo(_ image: CGImage, _ rect: CGRect) {
        layer {
            g.translateBy(x:rect.minX, y:rect.maxY)
            g.scaleBy(x:1, y:-1)
            g.draw(image, in:CGRect(origin:.zero, size:rect.size))
        }
    }

    func wash(_ colors: [CGColor], from: CGPoint, to: CGPoint) {
        let grad = CGGradient(colorsSpace:space, colors:colors as CFArray, locations:nil)!
        g.drawLinearGradient(grad, start:from, end:to, options:[.drawsBeforeStartLocation,.drawsAfterEndLocation])
    }

    func glow(_ x: CGFloat, _ y: CGFloat, _ rx: CGFloat, _ ry: CGFloat, _ hue: Int, _ opacity: CGFloat) {
        layer {
            g.translateBy(x:x, y:y)
            g.scaleBy(x:rx, y:ry)
            let colors = [opacity, opacity * 0.38, opacity * 0.09, 0].map { color(hue, $0) }
            let grad = CGGradient(colorsSpace:space, colors:colors as CFArray, locations:nil)!
            g.drawRadialGradient(grad, startCenter:.zero, startRadius:0, endCenter:.zero, endRadius:1, options:[])
        }
    }

    func stroke(_ path: CGPath, _ ink: CGColor, _ thickness: CGFloat = 1) {
        g.addPath(path)
        g.setStrokeColor(ink)
        g.setLineWidth(thickness)
        g.strokePath()
    }

    func line(_ a: CGPoint, _ b: CGPoint, _ ink: CGColor, _ thickness: CGFloat = 1) {
        let path = CGMutablePath()
        path.addLines(between:[a,b])
        stroke(path, ink, thickness)
    }

    func star(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ hue: Int) {
        glow(x, y, r*2.8, r*2.8, hue, 0.33)
        let path = CGMutablePath()
        path.move(to:point(x, y-r))
        for (dx,dy) in [(0.74,0.0), (0.0,1.0), (-0.74,0.0), (0.0,-1.0)] {
            path.addQuadCurve(to:point(x+r*dx, y+r*dy), control:point(x,y))
        }
        g.setFillColor(color(hue))
        g.addPath(path)
        g.fillPath()
    }

    // Centre on the ink bounds, keeping English baselines and Chinese punctuation independent.
    func label(_ value: String, _ font: String, _ size: CGFloat, _ tracking: CGFloat,
               _ x: CGFloat, _ y: CGFloat, _ ink: Int) {
        let string = NSAttributedString(string:value, attributes:[
            .font:NSFont(name:font,size:size)!, .kern:tracking, .foregroundColor:NSColor(cgColor:color(ink))!])
        let run = CTLineCreateWithAttributedString(string)
        let box = CTLineGetBoundsWithOptions(run, [.useGlyphPathBounds])
        layer {
            g.translateBy(x:x-box.midX, y:y+box.midY)
            g.scaleBy(x:1, y:-1)
            g.textMatrix = .identity
            g.textPosition = .zero
            CTLineDraw(run,g)
        }
    }

    func glass(_ rect: CGRect, _ radius: CGFloat, _ alpha: CGFloat) {
        let path = CGPath(roundedRect:rect, cornerWidth:radius, cornerHeight:radius, transform:nil)
        layer {
            g.addPath(path)
            g.clip()
            wash([color(0x40546B,alpha*0.65),color(0x111F39,alpha),color(0x183950,alpha*0.76)],
                 from:point(rect.minX,rect.minY), to:point(rect.maxX,rect.maxY))
        }
        stroke(path, color(0xB0E5F9,0.34), 1.3)
    }

    func sky(_ cx: CGFloat, _ cy: CGFloat) {
        wash([color(0x060D20),color(0x102745),color(0x070D21)], from:.zero, to:point(w*0.24,h))
        glow(cx, cy, 900, 810, 0x007E99, 0.64)
        glow(cx+270, cy-265, 720, 680, 0x5548AC, 0.55)
        glow(cx-560, cy+380, 800, 420, 0x413895, 0.52)
        // A fixed seed keeps the stellar dust in the same place across renders.
        var seed: UInt64 = 2026
        func sample() -> CGFloat {
            seed = seed &* 6364136223846793005 &+ 1
            return CGFloat(seed >> 32) / 4294967296
        }
        for i in 0..<Int(w*h/1500) {
            let x = sample()*w, y = sample()*h, r = 0.43 + pow(sample(),6)*1.68
            let hue = [white,ice,gold,0xBBB5FF][i%4]
            if i%49 == 0 {
                star(x, y, r*3.5, hue)
            } else {
                g.setFillColor(color(hue, 0.16+0.72*sample()))
                g.fillEllipse(in:oval(x,y,r,r))
            }
        }
    }

    // The graph window covers the crown of the rainbow. Tile a clear 45° arc from
    // the M8 capture around the same centre, behind the M6 village silhouette.
    func arch() {
        let source = rainbow.cropping(to:CGRect(x:937,y:608,width:216,height:172))!
        layer {
            g.translateBy(x:700, y:445)
            g.scaleBy(x:2.02,y:2.02)
            g.setBlendMode(.screen)
            g.setAlpha(0.94)
            g.beginTransparencyLayer(auxiliaryInfo:nil)
            for i in 0..<4 {
                layer {
                    g.rotate(by:CGFloat(i-4) * .pi/4 + 53 * .pi/180)
                    let sector = CGMutablePath()
                    sector.addArc(center:.zero, radius:213.7, startAngle:-53.1 * .pi/180,
                                  endAngle:-7.7 * .pi/180, clockwise:false)
                    sector.addArc(center:.zero, radius:178.5, startAngle:-7.7 * .pi/180,
                                  endAngle:-53.1 * .pi/180, clockwise:true)
                    sector.closeSubpath()
                    g.addPath(sector)
                    g.clip()
                    photo(source,CGRect(x:0,y:-171,width:216,height:172))
                }
            }
            g.endTransparencyLayer()
        }
    }

    // Trace the diorama in the 700×440 crop at (580,555). Use 2× coordinates
    // for half-pixel edge placement around the trees, lighthouse and brass rim.
    func island() {
        let art = finale.cropping(to:CGRect(x:580,y:555,width:700,height:440))!
        let edge = CGMutablePath()
        let contour: [(CGFloat,CGFloat)] = [
            (100,590),(115,519),(140,482),(138,457),(178,392),(181,422),(196,452),
            (204,452),(258,405),(283,389),(385,350),(405,345),(403,326),(386,316),
            (384,296),(399,292),(400,277),(417,266),(436,274),(439,260),(450,271),
            (464,262),(450,253),(464,246),(476,225),(482,244),(493,248),(486,266),
            (498,275),(507,264),(503,263),(516,239),(507,240),(520,219),(511,219),
            (526,189),(538,218),(531,218),(544,238),(536,238),(543,251),(625,135),
            (656,98),(697,160),(724,218),(751,251),(797,182),(824,162),(864,207),
            (881,193),(889,180),(898,202),(891,203),(902,230),(895,230),(924,282),
            (940,270),(960,264),(978,277),(991,304),(998,238),(991,232),(1000,230),
            (1000,203),(995,202),(1015,176),(1037,204),(1030,205),(1030,230),
            (1038,231),(1032,238),(1044,348),(1115,376),(1161,401),(1192,428),
            (1182,395),(1194,407),(1217,393),(1246,388),(1297,394),(1244,393),
            (1208,407),(1277,412),(1290,427),(1278,441),(1260,454),(1269,473),
            (1252,489),(1279,494),(1300,537),(1308,590),(1304,623),(1295,644),
            (1280,668),(1260,690),(1240,708),(1220,722),(1200,734),(1160,754),
            (1120,772),(1080,786),(1040,798),(1000,806),(960,816),(900,826),
            (840,834),(780,840),(700,843),(620,840),(560,834),(500,826),
            (440,816),(380,804),(320,789),(260,767),(220,748),(180,725),
            (160,710),(140,692),(120,670),(105,646),(99,622)
        ]
        edge.addLines(between:contour.map { point($0.0,$0.1) })
        edge.closeSubpath()
        layer {
            g.addPath(edge)
            g.clip()
            photo(art, CGRect(x:0,y:0,width:1400,height:880))
        }
    }

    func hero(_ x: CGFloat, _ y: CGFloat, _ scale: CGFloat) {
        layer {
            g.translateBy(x:x-700*scale,y:y-440*scale)
            g.scaleBy(x:scale,y:scale)
            glow(700,798,775,158,0x109ACB,0.65)
            glow(700,375,601,580,0x36C2DB,0.68)
            for radius: CGFloat in [465,478,530] {
                stroke(CGPath(ellipseIn:oval(700,445,radius,radius),transform:nil),
                       color(gold,radius == 478 ? 0.65 : 0.32),1.5)
            }
            for i in 0..<120 {
                let a = CGFloat(i) * .pi/60
                let len: CGFloat = i%10 == 0 ? 26 : (i%5 == 0 ? 15 : 7)
                line(point(700+482*cos(a),445+482*sin(a)),point(700+(482+len)*cos(a),445+(482+len)*sin(a)),
                     color(gold,i%5 == 0 ? 0.88 : 0.53),i%5 == 0 ? 2.5 : 1.3)
            }
            for i in [1,2,4,5] {
                let a = CGFloat(i) * .pi/6
                star(700-478*cos(a),445-478*sin(a),i%2 == 0 ? 22 : 15,gold)
            }
            arch()
            // A sliver of the M7 gold shaft runs between the icon gem and the summit.
            layer {
                g.setBlendMode(.screen)
                g.addPath(polygon([(697,-28),(703,-28),(718,228),(682,228)]))
                g.clip()
                photo(pillar.cropping(to:CGRect(x:895,y:100,width:26,height:365))!,
                      CGRect(x:681,y:-28,width:38,height:256))
            }
            glow(700,52,182,204,0xFCBD6F,0.52)
            glow(700,13,135,132,0x39F2FF,0.87)
            layer {
                g.translateBy(x:700,y:13)
                g.scaleBy(x:0.58,y:0.58)
                g.addPath(polygon([(0,-147),(-124,-23),(-96,87),(0,146),(96,87),(124,-23)]))
                g.clip()
                photo(icon,CGRect(x:-512,y:-344,width:1024,height:1024))
            }
            star(700,-106,19,white)
            glow(700,580,689,355,0x000B22,0.87)
            let orbit = CGMutablePath()
            orbit.move(to:point(244,448))
            orbit.addCurve(to:point(442,224),control1:point(-206,564),control2:point(137,376))
            orbit.addCurve(to:point(1345,518),control1:point(813,39),control2:point(1420,548))
            orbit.addLine(to:point(1230,455))
            stroke(orbit,color(gold,0.79),2.3)
            let tail = CGMutablePath()
            tail.move(to:point(857,217))
            tail.addCurve(to:point(1085,391),control1:point(1355,-21),control2:point(1532,-13))
            stroke(tail,color(gold,0.84),3.4)
            line(point(520,61),point(643,132),color(gold,0.82),3)
            island()
            for (sx,sy,sr) in [(104,475,13),(1240,78,21),(312,775,14),(1048,741,19),
                               (592,899,10),(1344,517,16),(520,61,13)] {
                star(CGFloat(sx),CGFloat(sy),CGFloat(sr),white)
            }
        }
    }

    func badge(_ x: CGFloat, _ y: CGFloat) {
        glass(oval(x,y,151,30),30,0.92)
        star(x-117,y,14,gold)
        label("PICO Spatial MR","AvenirNext-DemiBold",26,1.5,x+18,y,white)
    }

    func title(_ x: CGFloat, _ y: CGFloat, _ factor: CGFloat) {
        layer {
            g.translateBy(x:x, y:y)
            g.scaleBy(x:factor,y:factor)
            label("创世实验台","STSongti-SC-Black",119,7,0,0,white)
            label("·","Baskerville",64,0,0,79,gold)
            for side: CGFloat in [-1,1] {
                line(point(side*18,79),point(side*125,79),color(gold,0.65),1.2)
                star(side*136,79,7,gold)
            }
            label("Genesis Lab","Baskerville",65,2.6,0,126,gold)
            label("把一座从零诞生的微缩宇宙，放在你的桌面上","PingFangSC-Medium",30,1,0,
                  w < h ? 194 : 228,0xD4ECF6)
        }
    }
}

let square = Canvas(1024,1024)
square.wash([color(0x080D2F),color(0x17134B)],from:.zero,to:point(300,1024))
square.photo(icon,CGRect(x:0,y:0,width:1024,height:1024))
square.save("icon_1024x1024.png")

let cover = Canvas(1920,1080)
cover.sky(1320,530)
cover.hero(1341,548,0.8)
cover.glass(CGRect(x:54,y:270,width:726,height:536),48,0.76)
cover.badge(417,357)
cover.title(417,509,1)
cover.save("cover_landscape_1920x1080.png")

let poster = Canvas(1080,1440)
poster.sky(540,840)
poster.badge(540,84)
poster.title(540,214,1.16)
poster.hero(540,895,0.75)
for (i,feature) in ["40 种元素","60 条配方","8 阶段演化"].enumerated() {
    let x = 540 + CGFloat(i-1)*297
    poster.glass(oval(x,1344,133,41),41,0.96)
    poster.label(feature,"PingFangSC-Semibold",32,1.5,x,1344,white)
}
poster.save("poster_portrait_1080x1440.png")
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", type=Path, help="Folder containing the six live_*.png captures")
    parser.add_argument("--check", action="store_true", help="Check existing files without rendering")
    args = parser.parse_args()
    if not args.check and args.source_dir is None:
        parser.error("--source-dir is required to render new assets")
    source = args.source_dir.expanduser().resolve() if args.source_dir else None
    if not args.check:
        check_png(ICON, (1024, 1024))
        for filename in [*GALLERY.values(), "live_m7_iconic.png"]:
            check_png(source / filename, (1920, 1080))
        if not shutil.which("swift"):
            parser.error("Rendering requires macOS and the Swift command line tools.")
        OUT.mkdir(parents=True, exist_ok=True)
        subprocess.run(["swift", "-", OUT, source, ICON], input=RENDERER, text=True, check=True)
        for name, capture in GALLERY.items():
            shutil.copyfile(source / capture, OUT / name)

    for name, size in SIZES.items():
        path = OUT / name
        count = check_png(path, size)
        if name in GALLERY and source is not None:
            if path.read_bytes() != (source / GALLERY[name]).read_bytes():
                raise ValueError(f"Gallery copy differs from {GALLERY[name]}")
        print(f"{name:<40} {size[0]}×{size[1]}  {count:>10,} bytes")


if __name__ == "__main__":
    main()
