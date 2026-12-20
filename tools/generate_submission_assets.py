#!/usr/bin/env python3
"""Build the Genesis Lab store pack from the original Vulkan captures.

Rendering uses macOS Swift, Core Graphics and Core Text via stdin.
Produces:
- docs/submission/icon_1024x1024.png (1024x1024)
- docs/submission/cover_landscape_1920x1080.png (1920x1080)
- docs/submission/poster_portrait_1080x1440.png (1080x1440)
- docs/submission/video_cover_1920x1080.png (1920x1080 hero video thumbnail)
- docs/submission/screenshot_01..05_*.png (1920x1080 annotated store feature cards)

Optionally pass --vibelab-out <dir> to also render native 2560x1440 VibeLab
submission graphics (video cover + 5 annotated detail cards, auto-checked <= 5 MB).
Run with --check for a portable, read-only integrity check of docs/submission/.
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
DEFAULT_SOURCE = Path.home() / ".gemini/antigravity/brain/fcd81408-cf8d-4c54-908b-a05ad70d4c05/v110_store"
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
    "video_cover_1920x1080.png": (1920, 1080),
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


# Store artwork renderer. Coordinates in the renderer are top-left, in pixels.
RENDERER = r"""
import AppKit
import CoreText
import ImageIO

let args = CommandLine.arguments
let output = URL(fileURLWithPath: args[1])
let sources = URL(fileURLWithPath: args[2])
let iconUrl = URL(fileURLWithPath: args[3])
let vibelabOut: URL? = args.count > 4 && !args[4].isEmpty ? URL(fileURLWithPath: args[4]) : nil
let space = CGColorSpace(name: CGColorSpace.sRGB)!

func load(_ url: URL) -> CGImage {
    let source = CGImageSourceCreateWithURL(url as CFURL, nil)!
    return CGImageSourceCreateImageAtIndex(source, 0, nil)!
}

let icon = load(iconUrl)
let stage0 = load(sources.appendingPathComponent("live_m6_stage0_v2.png"))
let rainbow = load(sources.appendingPathComponent("live_m8_rainbow_diorama.png"))
let lightning = load(sources.appendingPathComponent("live_m6_lightning.png"))
let village = load(sources.appendingPathComponent("live_m6_village.png"))
let finale = load(sources.appendingPathComponent("live_m6_finale.png"))
let pillar = load(sources.appendingPathComponent("live_m7_iconic.png"))

let gold = 0xFFDC97, ice = 0x88F5FF, white = 0xFFF8E9, frost = 0xD8EEF8

func color(_ hex: Int, _ a: CGFloat = 1) -> CGColor {
    CGColor(colorSpace: space, components: [
        CGFloat(hex >> 16) / 255,
        CGFloat((hex >> 8) & 255) / 255,
        CGFloat(hex & 255) / 255,
        a
    ])!
}
func point(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x, y: y) }
func oval(_ x: CGFloat, _ y: CGFloat, _ rx: CGFloat, _ ry: CGFloat) -> CGRect {
    CGRect(x: x - rx, y: y - ry, width: 2 * rx, height: 2 * ry)
}
func polygon(_ vertices: [(CGFloat, CGFloat)]) -> CGMutablePath {
    let p = CGMutablePath()
    p.addLines(between: vertices.map { point($0.0, $0.1) })
    p.closeSubpath()
    return p
}

struct Canvas {
    let g: CGContext
    let w: CGFloat, h: CGFloat

    init(_ width: Int, _ height: Int) {
        w = CGFloat(width)
        h = CGFloat(height)
        g = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8,
            bytesPerRow: 0, space: space, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
        )!
        g.translateBy(x: 0, y: h)
        g.scaleBy(x: 1, y: -1)
        g.interpolationQuality = .high
    }

    func save(_ filename: String, in dir: URL = output) {
        let path = dir.appendingPathComponent(filename)
        let destination = CGImageDestinationCreateWithURL(path as CFURL, "public.png" as CFString, 1, nil)!
        CGImageDestinationAddImage(destination, g.makeImage()!, nil)
        precondition(CGImageDestinationFinalize(destination), "Could not write \(path)")
    }

    func saveJPEG(_ filename: String, quality: CGFloat = 0.92, in dir: URL = output) {
        let path = dir.appendingPathComponent(filename)
        let destination = CGImageDestinationCreateWithURL(path as CFURL, "public.jpeg" as CFString, 1, nil)!
        let opts: CFDictionary = [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
        CGImageDestinationAddImage(destination, g.makeImage()!, opts)
        precondition(CGImageDestinationFinalize(destination), "Could not write \(path)")
    }

    func layer(_ draw: () -> Void) {
        g.saveGState()
        draw()
        g.restoreGState()
    }

    func photo(_ image: CGImage, _ rect: CGRect) {
        layer {
            g.translateBy(x: rect.minX, y: rect.maxY)
            g.scaleBy(x: 1, y: -1)
            g.draw(image, in: CGRect(origin: .zero, size: rect.size))
        }
    }

    func wash(_ colors: [CGColor], locations: [CGFloat]? = nil, from: CGPoint, to: CGPoint) {
        let grad: CGGradient
        if let locs = locations {
            grad = CGGradient(colorsSpace: space, colors: colors as CFArray, locations: locs)!
        } else {
            grad = CGGradient(colorsSpace: space, colors: colors as CFArray, locations: nil)!
        }
        g.drawLinearGradient(grad, start: from, end: to, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
    }

    func glow(_ x: CGFloat, _ y: CGFloat, _ rx: CGFloat, _ ry: CGFloat, _ hue: Int, _ opacity: CGFloat) {
        layer {
            g.translateBy(x: x, y: y)
            g.scaleBy(x: rx, y: ry)
            let colors = [opacity, opacity * 0.38, opacity * 0.09, 0].map { color(hue, $0) }
            let grad = CGGradient(colorsSpace: space, colors: colors as CFArray, locations: nil)!
            g.drawRadialGradient(grad, startCenter: .zero, startRadius: 0, endCenter: .zero, endRadius: 1, options: [])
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
        path.addLines(between: [a, b])
        stroke(path, ink, thickness)
    }

    func star(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ hue: Int) {
        glow(x, y, r * 2.8, r * 2.8, hue, 0.33)
        let path = CGMutablePath()
        path.move(to: point(x, y - r))
        for (dx, dy) in [(0.74, 0.0), (0.0, 1.0), (-0.74, 0.0), (0.0, -1.0)] {
            path.addQuadCurve(to: point(x + r * dx, y + r * dy), control: point(x, y))
        }
        g.setFillColor(color(hue))
        g.addPath(path)
        g.fillPath()
    }

    func makeRun(_ value: String, _ font: String, _ size: CGFloat, _ tracking: CGFloat, _ ink: Int, _ alpha: CGFloat = 1) -> (CTLine, CGRect) {
        let nsFont = NSFont(name: font, size: size) ?? NSFont.systemFont(ofSize: size, weight: .semibold)
        let string = NSAttributedString(string: value, attributes: [
            .font: nsFont,
            .kern: tracking,
            .foregroundColor: NSColor(cgColor: color(ink, alpha))!
        ])
        let run = CTLineCreateWithAttributedString(string)
        let box = CTLineGetBoundsWithOptions(run, [.useGlyphPathBounds])
        return (run, box)
    }

    // Center-aligned label on visual ink bounds.
    func label(_ value: String, _ font: String, _ size: CGFloat, _ tracking: CGFloat,
               _ x: CGFloat, _ y: CGFloat, _ ink: Int, _ alpha: CGFloat = 1, shadow: Bool = false) {
        let (run, box) = makeRun(value, font, size, tracking, ink, alpha)
        layer {
            if shadow {
                g.setShadow(offset: CGSize(width: 0, height: -2), blur: 10, color: color(0x020612, 0.85))
            }
            g.translateBy(x: x - box.midX, y: y + box.midY)
            g.scaleBy(x: 1, y: -1)
            g.textMatrix = .identity
            g.textPosition = .zero
            CTLineDraw(run, g)
        }
    }

    // Left-aligned label, vertically centered on y.
    func labelLeft(_ value: String, _ font: String, _ size: CGFloat, _ tracking: CGFloat,
                   _ x: CGFloat, _ y: CGFloat, _ ink: Int, _ alpha: CGFloat = 1, shadow: Bool = true) {
        let (run, box) = makeRun(value, font, size, tracking, ink, alpha)
        layer {
            if shadow {
                g.setShadow(offset: CGSize(width: 0, height: -2), blur: 12, color: color(0x020612, 0.88))
            }
            g.translateBy(x: x - box.minX, y: y + box.midY)
            g.scaleBy(x: 1, y: -1)
            g.textMatrix = .identity
            g.textPosition = .zero
            CTLineDraw(run, g)
        }
    }

    func glass(_ rect: CGRect, _ radius: CGFloat, _ alpha: CGFloat, borderHex: Int = 0xB0E5F9, borderAlpha: CGFloat = 0.34, borderWidth: CGFloat = 1.3) {
        let path = CGPath(roundedRect: rect, cornerWidth: radius, cornerHeight: radius, transform: nil)
        layer {
            g.addPath(path)
            g.clip()
            wash(
                [color(0x304560, alpha * 0.72), color(0x0D1930, alpha), color(0x132F46, alpha * 0.84)],
                from: point(rect.minX, rect.minY), to: point(rect.maxX, rect.maxY)
            )
        }
        stroke(path, color(borderHex, borderAlpha), borderWidth)
    }

    func pillLeft(_ text: String, _ x: CGFloat, _ cy: CGFloat, fontSize: CGFloat, padX: CGFloat, height: CGFloat,
                  font: String = "PingFangSC-Medium", textHex: Int = white, borderHex: Int = 0x9ADFF5,
                  borderAlpha: CGFloat = 0.42, fillAlpha: CGFloat = 0.82, dotHex: Int? = nil) -> CGFloat {
        let (_, box) = makeRun(text, font, fontSize, 0.8, textHex)
        let dotExtra: CGFloat = dotHex != nil ? fontSize * 0.92 : 0
        let pillW = ceil(box.width + padX * 2 + dotExtra)
        let rect = CGRect(x: x, y: cy - height / 2, width: pillW, height: height)
        glass(rect, height / 2, fillAlpha, borderHex: borderHex, borderAlpha: borderAlpha, borderWidth: max(1.2, height * 0.032))
        if let dh = dotHex {
            star(x + padX + fontSize * 0.25, cy, fontSize * 0.34, dh)
        }
        labelLeft(text, font, fontSize, 0.8, x + padX + dotExtra, cy, textHex, 1, shadow: false)
        return x + pillW
    }

    func sky(_ cx: CGFloat, _ cy: CGFloat) {
        wash([color(0x060D20), color(0x102745), color(0x070D21)], from: .zero, to: point(w * 0.24, h))
        glow(cx, cy, 900, 810, 0x007E99, 0.64)
        glow(cx + 270, cy - 265, 720, 680, 0x5548AC, 0.55)
        glow(cx - 560, cy + 380, 800, 420, 0x413895, 0.52)
        var seed: UInt64 = 2026
        func sample() -> CGFloat {
            seed = seed &* 6364136223846793005 &+ 1
            return CGFloat(seed >> 32) / 4294967296
        }
        for i in 0..<Int(w * h / 1500) {
            let x = sample() * w, y = sample() * h, r = 0.43 + pow(sample(), 6) * 1.68
            let hue = [white, ice, gold, 0xBBB5FF][i % 4]
            if i % 49 == 0 {
                star(x, y, r * 3.5, hue)
            } else {
                g.setFillColor(color(hue, 0.16 + 0.72 * sample()))
                g.fillEllipse(in: oval(x, y, r, r))
            }
        }
    }

    func arch() {
        let source = rainbow.cropping(to: CGRect(x: 937, y: 608, width: 216, height: 172))!
        layer {
            g.translateBy(x: 700, y: 445)
            g.scaleBy(x: 2.02, y: 2.02)
            g.setBlendMode(.screen)
            g.setAlpha(0.94)
            g.beginTransparencyLayer(auxiliaryInfo: nil)
            for i in 0..<4 {
                layer {
                    g.rotate(by: CGFloat(i - 4) * .pi / 4 + 53 * .pi / 180)
                    let sector = CGMutablePath()
                    sector.addArc(center: .zero, radius: 213.7, startAngle: -53.1 * .pi / 180,
                                  endAngle: -7.7 * .pi / 180, clockwise: false)
                    sector.addArc(center: .zero, radius: 178.5, startAngle: -7.7 * .pi / 180,
                                  endAngle: -53.1 * .pi / 180, clockwise: true)
                    sector.closeSubpath()
                    g.addPath(sector)
                    g.clip()
                    photo(source, CGRect(x: 0, y: -171, width: 216, height: 172))
                }
            }
            g.endTransparencyLayer()
        }
    }

    func island() {
        let art = finale.cropping(to: CGRect(x: 580, y: 555, width: 700, height: 440))!
        let edge = CGMutablePath()
        let contour: [(CGFloat, CGFloat)] = [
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
        edge.addLines(between: contour.map { point($0.0, $0.1) })
        edge.closeSubpath()
        layer {
            g.addPath(edge)
            g.clip()
            photo(art, CGRect(x: 0, y: 0, width: 1400, height: 880))
        }
    }

    func hero(_ x: CGFloat, _ y: CGFloat, _ scale: CGFloat) {
        layer {
            g.translateBy(x: x - 700 * scale, y: y - 440 * scale)
            g.scaleBy(x: scale, y: scale)
            glow(700, 798, 775, 158, 0x109ACB, 0.65)
            glow(700, 375, 601, 580, 0x36C2DB, 0.68)
            for radius: CGFloat in [465, 478, 530] {
                stroke(CGPath(ellipseIn: oval(700, 445, radius, radius), transform: nil),
                       color(gold, radius == 478 ? 0.65 : 0.32), 1.5)
            }
            for i in 0..<120 {
                let a = CGFloat(i) * .pi / 60
                let len: CGFloat = i % 10 == 0 ? 26 : (i % 5 == 0 ? 15 : 7)
                line(point(700 + 482 * cos(a), 445 + 482 * sin(a)),
                     point(700 + (482 + len) * cos(a), 445 + (482 + len) * sin(a)),
                     color(gold, i % 5 == 0 ? 0.88 : 0.53), i % 5 == 0 ? 2.5 : 1.3)
            }
            for i in [1, 2, 4, 5] {
                let a = CGFloat(i) * .pi / 6
                star(700 - 478 * cos(a), 445 - 478 * sin(a), i % 2 == 0 ? 22 : 15, gold)
            }
            arch()
            layer {
                g.setBlendMode(.screen)
                g.addPath(polygon([(697, -28), (703, -28), (718, 228), (682, 228)]))
                g.clip()
                photo(pillar.cropping(to: CGRect(x: 895, y: 100, width: 26, height: 365))!,
                      CGRect(x: 681, y: -28, width: 38, height: 256))
            }
            glow(700, 52, 182, 204, 0xFCBD6F, 0.52)
            glow(700, 13, 135, 132, 0x39F2FF, 0.87)
            layer {
                g.translateBy(x: 700, y: 13)
                g.scaleBy(x: 0.58, y: 0.58)
                g.addPath(polygon([(0, -147), (-124, -23), (-96, 87), (0, 146), (96, 87), (124, -23)]))
                g.clip()
                photo(icon, CGRect(x: -512, y: -344, width: 1024, height: 1024))
            }
            star(700, -106, 19, white)
            glow(700, 580, 689, 355, 0x000B22, 0.87)
            let orbit = CGMutablePath()
            orbit.move(to: point(244, 448))
            orbit.addCurve(to: point(442, 224), control1: point(-206, 564), control2: point(137, 376))
            orbit.addCurve(to: point(1345, 518), control1: point(813, 39), control2: point(1420, 548))
            orbit.addLine(to: point(1230, 455))
            stroke(orbit, color(gold, 0.79), 2.3)
            let tail = CGMutablePath()
            tail.move(to: point(857, 217))
            tail.addCurve(to: point(1085, 391), control1: point(1355, -21), control2: point(1532, -13))
            stroke(tail, color(gold, 0.84), 3.4)
            line(point(520, 61), point(643, 132), color(gold, 0.82), 3)
            island()
            for (sx, sy, sr) in [(104, 475, 13), (1240, 78, 21), (312, 775, 14), (1048, 741, 19),
                                 (592, 899, 10), (1344, 517, 16), (520, 61, 13)] {
                star(CGFloat(sx), CGFloat(sy), CGFloat(sr), white)
            }
        }
    }

    func badge(_ x: CGFloat, _ y: CGFloat) {
        glass(oval(x, y, 151, 30), 30, 0.92)
        star(x - 117, y, 14, gold)
        label("PICO Spatial MR", "AvenirNext-DemiBold", 26, 1.5, x + 18, y, white)
    }

    func title(_ x: CGFloat, _ y: CGFloat, _ factor: CGFloat) {
        layer {
            g.translateBy(x: x, y: y)
            g.scaleBy(x: factor, y: factor)
            label("创世实验台", "STSongti-SC-Black", 119, 7, 0, 0, white)
            label("·", "Baskerville", 64, 0, 0, 79, gold)
            for side: CGFloat in [-1, 1] {
                line(point(side * 18, 79), point(side * 125, 79), color(gold, 0.65), 1.2)
                star(side * 136, 79, 7, gold)
            }
            label("Genesis Lab", "Baskerville", 65, 2.6, 0, 126, gold)
            label("把一座从零诞生的微缩宇宙，放在你的桌面上", "PingFangSC-Medium", 30, 1, 0,
                  w < h ? 194 : 228, 0xD4ECF6)
        }
    }

    // Dedicated hero video cover (rendered cleanly at 16:9 any resolution, center kept clear for platform play icon).
    func renderVideoCover() {
        let s = w / 2560.0
        sky(1780 * s, 760 * s)

        // Center on the rainbow arch and stop just above the dock at source y=972.
        // Derive the draw width from the integral crop so rounding never stretches the image.
        let cropH: CGFloat = 648
        let cropW = (cropH * (2040.0 / 1440.0)).rounded()
        let cropX = min(max(0, (939 - cropW / 2).rounded()), CGFloat(rainbow.width) - cropW)
        let cropRect = CGRect(x: cropX, y: 322, width: cropW, height: cropH)
        let destW = h * (cropRect.width / cropRect.height)
        let destRect = CGRect(x: w - destW, y: 0, width: destW, height: h)
        precondition(abs((destRect.width / destRect.height) - (cropRect.width / cropRect.height)) < 0.002,
                     "Video cover must preserve the capture's aspect ratio")
        print("Video cover cropRect=\(cropRect) destRect=\(destRect)",
              "scaleX=\(destRect.width / cropRect.width) scaleY=\(destRect.height / cropRect.height)")
        photo(rainbow.cropping(to: cropRect)!, destRect)

        // Keep the title backdrop dark and ease out the Celestial Night fade before the fire.
        wash(
            [color(0x050B1C), color(0x061026), color(0x071430, 0.90), color(0x071430, 0.52),
             color(0x071430, 0.12), color(0x050B1C, 0.0)],
            locations: [0.0, 0.31, 0.35, 0.39, 0.43, 0.46],
            from: point(0, 720 * s), to: point(2560 * s, 720 * s)
        )
        // Subtle top & bottom framing vignette (strictly clipped to top/bottom bands so center stays vivid).
        layer {
            g.clip(to: CGRect(x: 0, y: 0, width: w, height: 220 * s))
            wash([color(0x050B1C, 0.68), color(0x050B1C, 0.0)], from: point(0, 0), to: point(0, 220 * s))
        }
        layer {
            // Start below the bright core of the flame.
            g.clip(to: CGRect(x: 0, y: 1240 * s, width: w, height: 200 * s))
            wash([color(0x050B1C, 0.0), color(0x050B1C, 0.86)], from: point(0, 1240 * s), to: point(0, h))
        }
        // Subtle top gold hairline accent (strictly clipped to 5*s height!).
        layer {
            g.clip(to: CGRect(x: 0, y: 0, width: w, height: 5 * s))
            wash(
                [color(gold, 0.0), color(gold, 0.75), color(ice, 0.48), color(gold, 0.0)],
                locations: [0.0, 0.22, 0.68, 1.0],
                from: point(0, 0), to: point(w, 0)
            )
        }

        // Celestial astrolabe accents on left backdrop.
        glow(440 * s, 540 * s, 540 * s, 420 * s, 0x168EB0, 0.26)
        stroke(CGPath(ellipseIn: oval(470 * s, 590 * s, 455 * s, 455 * s), transform: nil), color(gold, 0.16), 1.6 * s)
        stroke(CGPath(ellipseIn: oval(470 * s, 590 * s, 510 * s, 510 * s), transform: nil), color(ice, 0.11), 1.2 * s)
        star(920 * s, 210 * s, 14 * s, gold)
        star(840 * s, 880 * s, 10 * s, ice)

        // Top-left hero title block (ends around x = 960*s so dead center 1280*s, 720*s stays 100% clear for VibeLab's play icon!).
        let lx = 104 * s
        _ = pillLeft(
            "PICO Spatial MR · V1.1.0 实机演示",
            lx, 210 * s, fontSize: 30 * s, padX: 28 * s, height: 64 * s,
            font: "PingFangSC-Semibold", textHex: gold, borderHex: gold, borderAlpha: 0.68, fillAlpha: 0.90, dotHex: gold
        )

        labelLeft("创世实验台", "STSongti-SC-Black", 150 * s, 7 * s, lx, 386 * s, white, 1, shadow: true)

        line(point(lx, 496 * s), point(lx + 185 * s, 496 * s), color(gold, 0.82), 2.4 * s)
        star(lx + 210 * s, 496 * s, 11 * s, gold)
        line(point(lx + 235 * s, 496 * s), point(lx + 420 * s, 496 * s), color(gold, 0.45), 1.6 * s)

        labelLeft("Genesis Lab · 桌面上的微缩宇宙", "PingFangSC-Semibold", 42 * s, 1.4 * s, lx, 568 * s, gold, 1, shadow: true)
        labelLeft("伸手抓取融合 40 种元素，亲手点亮满屋星海", "PingFangSC-Medium", 31 * s, 0.7 * s, lx, 644 * s, frost, 0.96, shadow: true)

        // Compact bottom-left feature pills (well clear of dead center).
        var px = lx
        for pill in ["40种元素 · 60条配方", "流体3D真火", "全屋写实天象"] {
            px = pillLeft(
                pill, px, 1272 * s, fontSize: 29 * s, padX: 26 * s, height: 64 * s,
                font: "PingFangSC-Semibold", textHex: white, borderHex: ice, borderAlpha: 0.50, fillAlpha: 0.88, dotHex: gold
            ) + 18 * s
        }

        // Bottom-right crisp duration badge (sits cleanly over empty dark floor, zero UI panel overlap!).
        _ = pillLeft(
            "30s 实机预告", 2170 * s, 1272 * s, fontSize: 27 * s, padX: 24 * s, height: 58 * s,
            font: "PingFangSC-Semibold", textHex: gold, borderHex: gold, borderAlpha: 0.52, fillAlpha: 0.86
        )
    }

    // Annotated flagship store feature card (16:9 at any resolution).
    func renderFeatureCard(
        image: CGImage,
        tag: String,
        headline: String,
        subtitle: String,
        pills: [String],
        isLightning: Bool = false
    ) {
        let s = w / 2560.0
        photo(image, CGRect(x: 0, y: 0, width: w, height: h))

        // Top celestial scrim strictly clipped to y=0..450*s so the 3D diorama & UI windows below stay 100% vivid and untouched!
        let topAlpha: CGFloat = isLightning ? 0.86 : 0.94
        let midAlpha: CGFloat = isLightning ? 0.56 : 0.78
        layer {
            g.clip(to: CGRect(x: 0, y: 0, width: w, height: 455 * s))
            wash(
                [color(0x050B1C, topAlpha), color(0x07132B, midAlpha), color(0x07132B, 0.18), color(0x050B1C, 0.0)],
                locations: [0.0, 0.56, 0.84, 1.0],
                from: point(0, 0), to: point(0, 455 * s)
            )
            // Extra left-top local contrast halo behind text block (leaves lightning bolt at x>=1190*s bright & vivid!).
            glow(520 * s, 185 * s, 780 * s, 250 * s, 0x040917, isLightning ? 0.62 : 0.45)
        }

        // Subtle gold celestial hairline accent strictly clipped to top 5*s edge!
        layer {
            g.clip(to: CGRect(x: 0, y: 0, width: w, height: 5 * s))
            wash(
                [color(gold, 0.0), color(gold, 0.78), color(ice, 0.48), color(gold, 0.0)],
                locations: [0.0, 0.22, 0.65, 1.0],
                from: point(0, 0), to: point(w, 0)
            )
        }

        let lx = 92 * s
        // Row 1: Numbered tag pill
        _ = pillLeft(
            tag, lx, 86 * s, fontSize: 28 * s, padX: 24 * s, height: 54 * s,
            font: "PingFangSC-Semibold", textHex: gold, borderHex: gold, borderAlpha: 0.68, fillAlpha: 0.90, dotHex: gold
        )

        // Top-right subtle brand chip (far right, clear of lightning fork).
        _ = pillLeft(
            "创世实验台 · V1.1.0", 2140 * s, 86 * s, fontSize: 25 * s, padX: 22 * s, height: 50 * s,
            font: "PingFangSC-Medium", textHex: frost, borderHex: ice, borderAlpha: 0.38, fillAlpha: 0.80
        )

        // Row 2: Bold editorial headline
        labelLeft(headline, "STSongti-SC-Black", 74 * s, 3 * s, lx, 180 * s, white, 1, shadow: true)

        // Row 3: Crisp 1-line subtitle
        labelLeft(subtitle, "PingFangSC-Medium", 31 * s, 0.6 * s, lx, 256 * s, frost, 0.98, shadow: true)

        // Row 4: 3 compact dark-glass feature pills (all stay neatly inside y <= 362*s, above the SpatialUI panels!)
        var px = lx
        for pill in pills {
            px = pillLeft(
                pill, px, 330 * s, fontSize: 25 * s, padX: 22 * s, height: 50 * s,
                font: "PingFangSC-Semibold", textHex: white, borderHex: ice, borderAlpha: 0.46, fillAlpha: 0.86
            ) + 16 * s
        }
    }
}

struct FeatureSpec {
    let filename: String
    let image: CGImage
    let tag: String
    let headline: String
    let subtitle: String
    let pills: [String]
    let isLightning: Bool
}

let featureSpecs: [FeatureSpec] = [
    FeatureSpec(
        filename: "screenshot_01_workbench.png",
        image: stage0,
        tag: "01 · 桌面炼金",
        headline: "伸手配对，开启桌面创世",
        subtitle: "从水火土风出发，单手抓取磁吸合成 40 种元素与 60 条配方",
        pills: ["Navier-Stokes 流体真火", "三窗暗色玻璃 UI", "17 组空间音效"],
        isLightning: false
    ),
    FeatureSpec(
        filename: "screenshot_02_rainbow_island.png",
        image: rainbow,
        tag: "02 · 写实微景",
        headline: "42 个写实 PBR 微缩奇观",
        subtitle: "每次投入都在桌面实时演化，点亮 8 大阶段与 15 处额外风景",
        pills: ["77,000+ 精雕三角面", "高饱和实心彩虹", "程序化 PBR 纹理"],
        isLightning: false
    ),
    FeatureSpec(
        filename: "screenshot_03_lightning_strike.png",
        image: lightning,
        tag: "03 · 全屋天象",
        headline: "雷电暴雨，降临真实房间",
        subtitle: "风暴暗幕中 36 段分形雷电劈向台座，倾盆暴雨与丁达尔阳光席卷全屋",
        pills: ["风暴压暗穹顶", "24° 倾盆暴雨", "程序合成雷鸣"],
        isLightning: true
    ),
    FeatureSpec(
        filename: "screenshot_04_village.png",
        image: village,
        tag: "04 · 活态生态",
        headline: "俯身细看，会呼吸的灯火人间",
        subtitle: "旋转灯塔光束、跃动篝火、蓬松积云与瀑布水雾，支持双手捏合自由缩放",
        pills: ["单束旋转灯塔", "动态村落篝火", "双手自由缩放"],
        isLightning: false
    ),
    FeatureSpec(
        filename: "screenshot_05_cosmic_finale.png",
        image: finale,
        tag: "05 · 创世星海",
        headline: "从零开始，点亮整片星海",
        subtitle: "最终投入展开满屋星穹与创世光柱，内置一键「30s 引导演示」",
        pills: ["满屋星海终幕", "一键 30s 演示", "PICO Spatial SDK 6.3.4"],
        isLightning: false
    ),
]

// 1. Core docs/submission/ assets (1024, 1920x1080, 1080x1440)
let square = Canvas(1024, 1024)
square.wash([color(0x080D2F), color(0x17134B)], from: .zero, to: point(300, 1024))
square.photo(icon, CGRect(x: 0, y: 0, width: 1024, height: 1024))
square.save("icon_1024x1024.png")

let cover = Canvas(1920, 1080)
cover.sky(1320, 530)
cover.hero(1341, 548, 0.8)
cover.glass(CGRect(x: 54, y: 270, width: 726, height: 536), 48, 0.76)
cover.badge(417, 357)
cover.title(417, 509, 1)
cover.save("cover_landscape_1920x1080.png")

let poster = Canvas(1080, 1440)
poster.sky(540, 840)
poster.badge(540, 84)
poster.title(540, 214, 1.16)
poster.hero(540, 895, 0.75)
for (i, feature) in ["40 种元素", "60 条配方", "8 阶段演化"].enumerated() {
    let x = 540 + CGFloat(i - 1) * 297
    poster.glass(oval(x, 1344, 133, 41), 41, 0.96)
    poster.label(feature, "PingFangSC-Semibold", 32, 1.5, x, 1344, white)
}
poster.save("poster_portrait_1080x1440.png")

let vcover1080 = Canvas(1920, 1080)
vcover1080.renderVideoCover()
vcover1080.save("video_cover_1920x1080.png")

for spec in featureSpecs {
    let card = Canvas(1920, 1080)
    card.renderFeatureCard(
        image: spec.image, tag: spec.tag, headline: spec.headline,
        subtitle: spec.subtitle, pills: spec.pills, isLightning: spec.isLightning
    )
    card.save(spec.filename)
}

// 2. Optional native 2560x1440 VibeLab assets (razor-sharp 2.5K vector text!)
if let vOut = vibelabOut {
    let vcover2560 = Canvas(2560, 1440)
    vcover2560.renderVideoCover()
    vcover2560.save("GenesisLab_Promo_30s_cover.png", in: vOut)
    vcover2560.saveJPEG("GenesisLab_Promo_30s_cover.jpg", quality: 0.93, in: vOut)

    for spec in featureSpecs {
        let card = Canvas(2560, 1440)
        card.renderFeatureCard(
            image: spec.image, tag: spec.tag, headline: spec.headline,
            subtitle: spec.subtitle, pills: spec.pills, isLightning: spec.isLightning
        )
        card.save(spec.filename, in: vOut)
        let jpgName = spec.filename.replacingOccurrences(of: ".png", with: ".jpg")
        card.saveJPEG(jpgName, quality: 0.93, in: vOut)
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", type=Path, help="Folder containing the six raw live_*.png captures")
    parser.add_argument("--vibelab-out", type=Path, help="Optional folder for native 2560x1440 VibeLab video cover & detail cards")
    parser.add_argument("--check", action="store_true", help="Check existing docs/submission files without rendering")
    args = parser.parse_args()
    source = (args.source_dir or DEFAULT_SOURCE).expanduser().resolve()
    if not args.check:
        check_png(ICON, (1024, 1024))
        for filename in [*GALLERY.values(), "live_m7_iconic.png"]:
            check_png(source / filename, (1920, 1080))
        if not shutil.which("swift"):
            parser.error("Rendering requires macOS and the Swift command line tools.")
        OUT.mkdir(parents=True, exist_ok=True)
        vibelab_arg = ""
        if args.vibelab_out:
            v_out = args.vibelab_out.expanduser().resolve()
            v_out.mkdir(parents=True, exist_ok=True)
            vibelab_arg = str(v_out)
        subprocess.run(["swift", "-", str(OUT), str(source), str(ICON), vibelab_arg], input=RENDERER, text=True, check=True)

    for name, size in SIZES.items():
        path = OUT / name
        count = check_png(path, size)
        print(f"{name:<40} {size[0]}×{size[1]}  {count:>10,} bytes")


if __name__ == "__main__":
    main()
