// Genesis Lab • 30 s master. Run from the repository root via tools/promo/build.sh.
// Time units in the edit are output frames. Source anchor points are *seconds*,
// never sample indices: PICO screen recordings have variable frame durations.
import Foundation
import AVFoundation
import CoreImage
import CoreGraphics
import CoreText
import ImageIO
import VideoToolbox

let root = URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
let media = root.appendingPathComponent("tools/promo")
let work = media.appendingPathComponent(".work")
let master = root.appendingPathComponent("dist/GenesisLab_Promo_30s.mp4")
let fps = 30, length = 900
let W = 1920, H = 1080
let canvas = CGRect(x: 0, y: 0, width: W, height: H)
let rgb = CGColorSpace(name: CGColorSpace.sRGB)!
let flags = CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue
let ci = CIContext(options: [.cacheIntermediates: false, .workingColorSpace: NSNull(),
                             .outputColorSpace: rgb, .useSoftwareRenderer: false])

func check(_ ok: Bool, _ why: @autoclosure () -> String) {
    if !ok {
        FileHandle.standardError.write(Data(("Error: " + why() + "\n").utf8))
        exit(1)
    }
}
func timecode(_ frame: Int) -> CMTime { CMTime(value: Int64(frame), timescale: 30) }
func sec(_ t: Double) -> CMTime { CMTime(seconds: t, preferredTimescale: 60000) }
func clamp(_ v: Double) -> Double { max(0, min(1, v)) }
func mix(_ a: Double, _ b: Double, _ v: Double) -> Double { a + (b-a)*v }
func smooth(_ v: Double) -> Double { let x = clamp(v); return x*x*(3-2*x) }
func ramp(_ x: Double, _ a: Double, _ b: Double) -> Double { smooth((x-a)/(b-a)) }
func color(_ hex: Int, _ alpha: Double = 1) -> CGColor {
    CGColor(colorSpace: rgb, components: [Double(hex >> 16)/255, Double(hex >> 8 & 255)/255,
                                         Double(hex & 255)/255, clamp(alpha)])!
}
func bitmap() -> CGContext {
    CGContext(data: nil, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W*4,
              space: rgb, bitmapInfo: flags)!
}
func gradient(_ colors: [CGColor], _ positions: [CGFloat]) -> CGGradient {
    CGGradient(colorsSpace: rgb, colors: colors as CFArray, locations: positions)!
}
let ivory = 0xFFF9EF, brass = 0xFFD390, ice = 0x9CEFEA
// All art coordinates are design pixels, measured from the top left.
func point(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: x, y: 1080-y) }
func box(_ x: Double, _ y: Double, _ w: Double, _ h: Double) -> CGRect {
    CGRect(x: x, y: 1080-y-h, width: w, height: h)
}
func line(_ c: CGContext, _ a: CGPoint, _ b: CGPoint, _ ink: CGColor, _ weight: Double = 1) {
    c.setStrokeColor(ink); c.setLineWidth(weight)
    c.move(to: a); c.addLine(to: b); c.strokePath()
}
func dot(_ c: CGContext, _ x: Double, _ y: Double, _ r: Double, _ ink: CGColor) {
    c.setFillColor(ink); c.fillEllipse(in: box(x-r,y-r,2*r,2*r))
}
func glow(_ c: CGContext, _ x: Double, _ y: Double, _ rx: Double, _ ry: Double,
          _ hue: Int, _ alpha: Double) {
    c.saveGState()
    c.translateBy(x: x, y: 1080-y); c.scaleBy(x: rx, y: ry)
    let g = gradient([color(hue,alpha),color(hue,alpha*0.48),color(hue,alpha*0.12),color(hue,0)],
                     [0,0.21,0.59,1])
    c.drawRadialGradient(g, startCenter: .zero, startRadius: 0, endCenter: .zero, endRadius: 1, options: [])
    c.restoreGState()
}
func star(_ c: CGContext, _ x: Double, _ y: Double, _ size: Double,
          _ hue: Int, _ opacity: Double, _ flare: Bool = false) {
    if flare { glow(c,x,y,size*3,size*3,hue,opacity*0.46) }
    c.saveGState(); c.translateBy(x:x,y:1080-y)
    c.scaleBy(x:size*0.72,y:size)
    c.setFillColor(color(hue,opacity))
    c.move(to: CGPoint(x:0,y:1))
    for _ in 0..<4 {
        c.addCurve(to: CGPoint(x:1,y:0), control1: CGPoint(x:0.09,y:0.16), control2: CGPoint(x:0.16,y:0.09))
        c.rotate(by: -.pi/2)
    }
    c.closePath(); c.fillPath(); c.restoreGState()
}

struct Rand {
    var state: UInt64
    mutating func next() -> Double {
        state = state &* 6364136223846793005 &+ 1442695040888963407
        return Double(state >> 32) / 4294967296.0
    }
}
struct Speck {
    let x,y,z,phase,size: Double
    let hue: Int
}
let specks: [Speck] = {
    var r = Rand(state: 462786)
    return (0..<1450).map { _ in
        Speck(x: (r.next()-0.5)*2270, y: (r.next()-0.5)*1330, z: r.next(),
              phase: r.next()*6.283, size: 0.5 + pow(r.next(),5)*1.65,
              hue: [0xFFF6E5,0x9CCDF2,0xFFDEA3,0xC5F7FF][Int(r.next()*4)])
    }
}()

// Recurring motif: a fine, slightly inclined brass armillary and small moving lights.
func orbit(_ c: CGContext, _ x: Double, _ y: Double, _ rx: Double, _ ry: Double,
           _ angle: Double, _ phase: Double, _ alpha: Double, _ ink: Int, _ weight: Double) {
    c.saveGState(); c.translateBy(x:x,y:1080-y); c.rotate(by:angle)
    c.setStrokeColor(color(ink,alpha)); c.setLineWidth(weight)
    c.strokeEllipse(in:CGRect(x:-rx,y:-ry,width:2*rx,height:2*ry))
    for j in 0..<3 {
        let a = phase + Double(j)*2.09
        let p = CGPoint(x:rx*cos(a), y:ry*sin(a))
        let d = j == 0 ? 4.4 : 2.3
        c.setFillColor(color(ink,min(1,alpha*3)))
        c.fillEllipse(in:CGRect(x:p.x-d,y:p.y-d,width:d*2,height:d*2))
        if j == 0 {
            c.setLineWidth(1)
            c.strokeEllipse(in:CGRect(x:p.x-9,y:p.y-9,width:18,height:18))
        }
    }
    c.restoreGState()
}

// Layered, deterministic star clouds. Static fine grain prevents banding in the sky.
let sky: CGImage = {
    let c = bitmap()
    var r = Rand(state: 8484)
    let grid = (0..<65536).map { _ in r.next() }
    func noise(_ x: Double, _ y: Double) -> Double {
        let u = Int(floor(x)), v = Int(floor(y))
        let a = smooth(x-Double(u)), b = smooth(y-Double(v))
        func h(_ i: Int,_ j: Int) -> Double { grid[(j & 255)*256+(i & 255)] }
        return mix(mix(h(u,v),h(u+1,v),a),mix(h(u,v+1),h(u+1,v+1),a),b)
    }
    let p = c.data!.assumingMemoryBound(to: UInt8.self)
    for j in 0..<H {
        let y = Double(j)/1080
        for i in 0..<W {
            let x = Double(i)/1920
            var f = 0.0, amp = 0.56, freq = 4.0
            for _ in 0..<7 {
                f += amp*noise(x*freq+7,y*freq*0.57+4)
                freq *= 2.07; amp *= 0.51
            }
            let dust = 0.16 + f*f*1.8
            let path = y-0.88+0.8*x+0.34*(f-0.5)
            let cloud = exp(-18*path*path)*dust
            let edge = abs(x-0.5)*2
            let violet = exp(-8*(x-0.12)*(x-0.12)-6*(y-0.71)*(y-0.71))
            let ocean = exp(-7*(x-0.81)*(x-0.81)-7*(y-0.52)*(y-0.52))
            let grain = (r.next()-0.5)*3
            let k = 4*(j*W+i)
            p[k+2] = UInt8(3 + 13*violet + 3*ocean + 10*cloud*edge + grain)
            p[k+1] = UInt8(9 + 13*violet + 27*ocean + 32*cloud*edge + grain)
            p[k]   = UInt8(21 + 26*violet + 36*ocean + 41*cloud*edge + grain)
            p[k+3] = 255
        }
    }
    return c.makeImage()!
}()

func field(_ c: CGContext, _ t: Double, _ alpha: Double, finale: Bool = false) {
    guard alpha > 0 else { return }
    c.saveGState()
    let radius = finale ? 0.13 + 1.07*(1-exp(-1.24*t)) : 1.0 + 0.015*t
    let a = finale ? t*0.042 : 0.009*t
    let ca = cos(a), sa = sin(a)
    c.setBlendMode(.screen)
    for (i,s) in specks.enumerated() {
        let k = radius * (0.76 + 0.49*s.z)
        let x = 960+(s.x*ca-s.y*sa)*k
        let y = (finale ? 548.0 : 530.0)+(s.y*ca+s.x*sa)*k
        if x < 0 || x > 1920 || y < 0 || y > 1080 { continue }
        let mask = finale ? ramp(hypot((x-960)*0.68,y-555),125,412) : 0.34+0.66*ramp(abs(x-960),190,870)
        let flicker = 0.65+0.35*sin(s.phase+t*(1.3+s.z*2))
        let b = alpha*mask*flicker*(0.45+s.z*0.53)
        if i % (finale ? 23 : 47) == 0 {
            star(c,x,y,(3+s.z*6)*(finale ? 1.55 : 1),s.hue,b*1.8,true)
        }
        else { dot(c,x,y,s.size*(0.59+s.z*0.56),color(s.hue,b)) }
    }
    c.restoreGState()
}

func lettering(_ text: String, _ font: String, _ size: Double, _ kern: Double,
               _ hue: Int) -> CTLine {
    let attrs: [NSAttributedString.Key:Any] = [
        .init(kCTFontAttributeName as String): CTFontCreateWithName(font as CFString,size,nil),
        .init(kCTForegroundColorAttributeName as String): color(hue),
        .init(kCTKernAttributeName as String): kern]
    return CTLineCreateWithAttributedString(NSAttributedString(string:text,attributes:attrs))
}
@discardableResult
func type(_ c: CGContext, _ text: String, _ x: Double, _ y: Double, _ size: Double,
          _ font: String, _ hue: Int, _ tracking: Double = 0) -> Double {
    let l = lettering(text,font,size,tracking,hue)
    let r = CTLineGetBoundsWithOptions(l, [.useGlyphPathBounds])
    c.textMatrix = .identity
    c.textPosition = point(x-r.midX,y+r.midY)
    CTLineDraw(l,c)
    return r.width
}
func brand(_ c: CGContext, _ y: Double, _ size: Double) {
    let latin = lettering("Genesis Lab","Baskerville-SemiBold",size,1.2,ivory)
    let zh = lettering("创世实验台","SongtiSC-Bold",size*0.82,5,ivory)
    let a = CTLineGetBoundsWithOptions(latin,[.useGlyphPathBounds])
    let b = CTLineGetBoundsWithOptions(zh,[.useGlyphPathBounds])
    let gap = size*0.84, x = 960-(a.width+gap+b.width)/2
    c.textMatrix = .identity
    c.textPosition = point(x-a.minX,y+a.midY)
    CTLineDraw(latin,c)
    let split = x+a.width+gap*0.5
    dot(c,split,y,size*0.058,color(brass))
    c.textPosition = point(x+a.width+gap-b.minX,y+b.midY)
    CTLineDraw(zh,c)
}
let icon: CGImage = {
    let asset = root.appendingPathComponent("app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png")
    return CGImageSourceCreateImageAtIndex(CGImageSourceCreateWithURL(asset as CFURL,nil)!,0,nil)!
}()

func card(_ ending: Bool, _ t: Double) -> CGImage {
    let c = bitmap()
    c.interpolationQuality = .high
    c.draw(sky,in:canvas)
    field(c,t+(ending ? 6 : 0),1)
    let horizon = (ending ? 940.0 : 847.0) - 19*t
    let radius = 2820.0
    let center = point(960,horizon+radius)
    // A curved atmospheric limb, with independent backlight and forward scattering.
    let atmo = gradient([color(0xCAF9FA),color(0x65D9FA,0.75),color(0x46C4F4,0.27),
                         color(0x25779B,0.14),color(0x25779B,0)], [0,0.014,0.082,0.40,1])
    c.drawRadialGradient(atmo,startCenter:center,startRadius:radius,endCenter:center,
                         endRadius:radius+354,options:[])
    let planet = gradient([color(0x02050C),color(0x06111F),color(0x0F2941),color(0x559AB5)],
                          [0,0.82,0.982,1])
    c.drawRadialGradient(planet,startCenter:center,startRadius:radius-375,endCenter:center,
                         endRadius:radius,options:[.drawsBeforeStartLocation])
    let sunrise = 946+20*t
    glow(c,sunrise,horizon,654,101,0xFFB164,0.64)
    glow(c,sunrise,horizon,320,27,0xFFE49E,0.83)
    glow(c,sunrise,horizon,208,5,0xFFFEF6,1)
    star(c,sunrise,horizon,12,ivory,0.97,true)
    orbit(c,960,516,1240,434,0.28,1.57+0.068*t,0.32,brass,1.2)
    orbit(c,960,516,1290,456,0.28,4.61+0.037*t,0.14,ice,1)
    orbit(c,960,507,1405,575,-0.28,2.03-0.04*t,0.23,ice,1.2)
    let f = ramp(t,0,0.65)
    let y = (ending ? 315.0 : 298.0) + 20*(1-f)
    if ending {
        glow(c,960,y,360,265,0x279FDD,0.34)
        orbit(c,960,y,258,56,0.17,t*0.45,0.68,brass,1.4)
        orbit(c,960,y,161,161,0,-t*0.29,0.5,brass,1.4)
        let s = 274+15*f+4*t
        c.draw(icon,in:box(960-s/2,y-s/2,s,s))
    } else {
        glow(c,960,y,252,174,0x36C7D9,0.36)
        orbit(c,960,y,157,41,0.31+t*0.074,t*0.73,0.9,brass,1.8)
        orbit(c,960,y,157,41,-0.31-t*0.074,t*0.60+2.4,0.75,ice,1.6)
        orbit(c,960,y,84,84,0,t*0.55,0.42,brass,1.2)
        for i in 0..<60 {
            let a = Double(i) * .pi/30 + 0.15*t
            let len = i%5 == 0 ? 9.0 : 3.0
            line(c,point(960+cos(a)*92,y+sin(a)*92),point(960+cos(a)*(92+len),y+sin(a)*(92+len)),color(brass,0.64),1.2)
        }
        star(c,960,y,55,0xFFDE9E,1,true)
        star(c,960,y,34,ivory,1)
    }
    c.saveGState()
    let z = (ending ? 0.99 : 0.969) + 0.017*f + 0.009*t
    c.translateBy(x:960,y:540-14*(1-f)); c.scaleBy(x:z,y:z); c.translateBy(x:-960,y:-540)
    c.setShadow(offset:CGSize(width:0,height:-3),blur:16,color:color(0x00040C,0.7))
    brand(c,ending ? 576 : 524,ending ? 94 : 120)
    if ending {
        type(c,"Built natively with PICO Spatial SDK 6.3.4",960,690,36,"AvenirNext-Medium",0xD3E8F2,1.4)
        type(c,"PICO SPACE PROGRAM 2026",960,800,30,"AvenirNext-DemiBold",brass,6.4)
    } else {
        type(c,"把一座从零诞生的微缩宇宙，放在你的桌面上",960,677,43,"PingFangSC-Regular",0xE4F4FA,4)
    }
    c.restoreGState()
    return c.makeImage()!
}

// MARK: - Live plates and edit decision list
// Centre coordinates are in the 1440 x 1438 recording, with y increasing downward.
// A pin is a (master frame, source PTS) pair. This preserves contact frames while
// allowing a different speed on either side of a hit.
struct Crop {
    let x, y, width: Double
    init(_ x: Double,_ y: Double,_ width: Double) { self.x=x; self.y=y; self.width=width }
}
struct Shot {
    let at: Int
    let name: String
    let pins: [(Int,Double)]
    let enter, leave: Crop
    let fade: Int
    init(_ at: Int,_ name: String,_ pins: [(Int,Double)],_ enter: Crop,_ leave: Crop,_ fade: Int = 12) {
        self.at=at; self.name=name; self.pins=pins; self.enter=enter; self.leave=leave; self.fade=fade
    }
    func pts(_ frame: Int) -> Double {
        var j = 1
        while j < pins.count-1 && frame > pins[j].0 { j += 1 }
        let a = pins[j-1], b = pins[j]
        return mix(a.1,b.1,Double(frame-a.0)/Double(b.0-a.0))
    }
}
let full = Crop(720,719,1440)
let shots = [
    Shot(0, "intro", [], full, full, 0),
    Shot(68, "demo", [(68,3.0),(96,4.1)], Crop(720,881,1440),Crop(733,926,1310)),
    Shot(96, "fusion", [(96,4.30),(129,5.14),(154,5.78)], Crop(740,1030,1110),Crop(753,1000,917)),
    Shot(154, "macro", [(154,5.00),(164,5.34),(187,6.48)], Crop(736,815,1385),Crop(720,706,1440)),
    Shot(187, "macro", [(187,9.995),(191,10.13),(251,11.92)], Crop(720,706,1440),Crop(751,655,1190)),
    Shot(254, "macro", [(254,19.18),(261,19.67),(275,20.94),(282,22.345),(298,22.635),(307,23.4)],
         Crop(707,655,1180),Crop(709,530,1055)),
    Shot(307, "prism", [(307,4.99),(318,5.31),(384,7.52)], Crop(720,664,1440),Crop(746,665,1264)),
    Shot(384, "fx", [(384,5.152),(405,5.515),(418,5.97)], Crop(720,904,1440),Crop(762,926,1190),0),
    Shot(416, "storm", [(416,11.875),(423,12.162),(438,12.72),(466,14.46)],
         Crop(742,900,1324),Crop(720,883,1440)),
    Shot(443, "demo", [(443,19.96),(465,20.52)], Crop(720,883,1440),Crop(737,916,1260)),
    Shot(465, "macro", [(465,27.23),(470,27.425),(510,28.89)], Crop(720,707,1440),Crop(813,659,1180)),
    Shot(507, "flight", [(507,5.24),(542,7.75),(586,10.42)], Crop(720,674,1440),Crop(720,607,1440)),
    Shot(588, "demo", [(588,35.37),(595,35.72),(630,37.164),(739,41.51)],
         Crop(752,974,1090),Crop(720,844,1440)),
    Shot(738, "orbit", [(738,5.27),(810,7.18)], Crop(720,717,1440),Crop(720,632,1440)),
    Shot(810, "end", [], full, full)
]

final class Plate {
    let reader: AVAssetReader
    let output: AVAssetReaderTrackOutput
    var sample: CMSampleBuffer?
    var upcoming: CMSampleBuffer?
    init(_ name: String, start: Double) throws {
        let url = media.appendingPathComponent("raw_\(name).mp4")
        let asset = AVURLAsset(url:url)
        guard let track = asset.tracks(withMediaType:.video).first else {
            throw NSError(domain:"Missing video \(url.path)",code:1)
        }
        check(track.naturalSize == CGSize(width:1440,height:1438),"Unexpected plate size: \(name)")
        reader = try AVAssetReader(asset:asset)
        output = AVAssetReaderTrackOutput(track:track,outputSettings:[
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange])
        output.alwaysCopiesSampleData = false
        reader.add(output)
        let t = max(0,start-0.1)
        reader.timeRange = CMTimeRange(start:sec(t),end:asset.duration)
        check(reader.startReading(),"Cannot decode \(name): \(String(describing:reader.error))")
        upcoming = output.copyNextSampleBuffer()
    }
    deinit { reader.cancelReading() }
    func image(at t: Double) -> CIImage {
        // Nearest presentation sample, including VFR and short gaps on the emulator.
        while let next = upcoming {
            if let current = sample, t < (next.presentationTimeStamp.seconds+current.presentationTimeStamp.seconds)/2 { break }
            sample = next
            upcoming = output.copyNextSampleBuffer()
        }
        check(sample != nil,"No frame near \(t)")
        let actual = sample!.presentationTimeStamp.seconds
        check(abs(actual-t) < 0.16,"Missed source frame at \(t), got \(actual)")
        return CIImage(cvPixelBuffer:sample!.imageBuffer!)
    }
}

var plates = [Int:Plate]()
func picture(_ i: Int,_ frame: Int) throws -> CIImage {
    let shot = shots[i]
    if shot.name == "intro" || shot.name == "end" {
        let t = max(0,Double(frame-shot.at)/30)
        return CIImage(cgImage:card(shot.name=="end",t))
    }
    let t = shot.pts(frame)
    if plates[i] == nil { plates[i] = try Plate(shot.name,start:t) }
    let source = plates[i]!.image(at:t)
    let dur = Double(shots[i+1].at-shot.at)
    let u = clamp(Double(frame-shot.at)/dur)
    let progress = 0.38*u + 0.62*smooth(u)
    let a = shot.enter, b = shot.leave
    let width = mix(a.width,b.width,progress)
    let centerX = mix(a.x,b.x,progress)
    let centerY = mix(a.y,b.y,progress)
    let scale = 1920 / width
    let affine = CGAffineTransform(a:scale,b:0,c:0,d:scale,tx:960-centerX*scale,
                                   ty:540-(source.extent.height-centerY)*scale)
    check(source.extent.applying(affine).insetBy(dx:-0.5,dy:-0.5).contains(canvas),"Crop outside \(shot.name)")
    let result = source.clampedToExtent().transformed(by:affine).cropped(to:canvas)
    let weather = frame >= 384 && frame < 465
    let live = result.applyingFilter("CIColorControls",parameters:[
        kCIInputContrastKey:1.072, kCIInputSaturationKey:weather ? 1.06 : 1.13,
        kCIInputBrightnessKey:weather ? -0.033 : 0.003])
        .applyingFilter("CISharpenLuminance",parameters:[kCIInputSharpnessKey:0.25])
    return live.cropped(to:canvas)
}
func composite(_ f: Int) throws -> CIImage {
    var index = 0
    for i in 1..<shots.count where f >= shots[i].at-shots[i].fade/2 { index = i }
    let s = shots[index]
    let alpha = s.fade == 0 ? 1 : smooth(Double(f-s.at+s.fade/2)/Double(s.fade))
    let image = try picture(index,f)
    var output = image
    if alpha < 1 {
        let prior = try picture(index-1,f)
        output = image.applyingFilter("CIColorMatrix",parameters:[
            "inputAVector":CIVector(x:0,y:0,z:0,w:alpha)]).composited(over:prior)
    }
    for key in Array(plates.keys) where key < index - (alpha < 1 ? 1 : 0) { plates[key] = nil }
    return output
}

// MARK: - Screen-space typography and light
let shade = gradient([color(0x020813,0.99),color(0x030C1B,0.95),color(0x030916,0.80),
                      color(0x030A19,0.35),color(0x020615,0)], [0,0.19,0.39,0.68,1])
let brow = gradient([color(0x000A1A,0.43),color(0x000616,0)], [0,1])
let texture: CGImage = {
    let c = bitmap()
    c.drawLinearGradient(shade,start:point(0,1080),end:point(0,737),options:[])
    c.drawLinearGradient(brow,start:point(0,0),end:point(0,167),options:[])
    c.saveGState(); c.translateBy(x:960,y:540); c.scaleBy(x:1.67,y:1)
    let edge = gradient([color(0x061020,0),color(0x061020,0.07),color(0x020919,0.53)],[0,0.5,1])
    c.drawRadialGradient(edge,startCenter:.zero,startRadius:236,endCenter:.zero,endRadius:807,
                         options:[.drawsAfterEndLocation])
    c.restoreGState()
    return c.makeImage()!
}()

func label(_ c: CGContext, _ f: Double, _ start: Double,_ end: Double,
           _ english: String, _ chinese: String) {
    let intro = ramp(f,start,start+11)
    let alpha = intro * (1-ramp(f,end-9,end))
    guard alpha > 0 else { return }
    c.saveGState()
    c.setAlpha(alpha)
    let y = 899+15*(1-intro)
    c.setShadow(offset: CGSize(width:0,height:-2), blur:7, color:color(0x00020A,0.8))
    let width = type(c,english,960,y,23,"AvenirNext-DemiBold",brass,5.4)
    let gap = width/2 + 32
    for dir in [-1.0,1.0] {
        let x = 960+dir*gap
        line(c,point(x,y),point(x+dir*104*intro,y),color(brass,0.74),1.25)
        star(c,x,y,6,brass,1)
    }
    type(c,chinese,960,y+68,english == "COSMOS" ? 51 : 48,
         english == "COSMOS" ? "SongtiSC-Bold" : "PingFangSC-Medium",ivory,2.3)
    c.restoreGState()
}

func finish(_ c: CGContext,_ frame: Int) {
    let f = Double(frame)
    let live = ramp(f,62,74)*(1-ramp(f,804,816))
    if live > 0 {
        // Let the starfield replace the bright wall behind the side panels as
        // the room recedes. Leave the actual 3D centre clear for the reveal.
        if f >= 630 {
            let fade = ramp(f,630,680)*live
            c.saveGState()
            c.setAlpha(fade)
            c.translateBy(x:960,y:410)
            c.scaleBy(x:1.42,y:1.0)
            let dome = gradient([color(0x020A1D,0),color(0x020A1D,0.25),color(0x010519,0.76)],
                                [0,0.5,1])
            c.drawRadialGradient(dome,startCenter:.zero,startRadius:205,endCenter:.zero,
                                 endRadius:673,options:[.drawsAfterEndLocation])
            c.restoreGState()
        }
        c.saveGState()
        c.setAlpha(live)
        c.draw(texture,in:canvas)
        c.restoreGState()
        // Mask the quick-action dock when its live buttons sit behind the captions.
        let dock = ramp(f,86,100)*(1-ramp(f,148,160))
        if dock > 0 {
            c.saveGState()
            c.setAlpha(dock)
            c.drawLinearGradient(gradient([color(0x020A19),color(0x030B18,0.88),color(0x030B18,0)],
                                          [0,0.6,1]),start:point(0,1080),end:point(0,786),options:[])
            c.restoreGState()
        }
        // Soft additions follow the recorded flashes. The bolt, sparks, island,
        // weather, rings, village and celestial dome all belong to the game.
        c.saveGState()
        c.setBlendMode(.screen)
        for (at,x,y,tint,level) in [(129.0,980.0,752.0,0xFFD582,0.62),(164,948,467,ice,0.31),
                                   (191,994,459,ice,0.28),(318,990,442,0xFFCB8E,0.20),
                                   (384,1030,420,0xA8D7FF,0.66),(423,1160,510,0x9ABFFF,0.49),
                                   (470,1120,496,brass,0.31),(630,972,484,ice,0.58)] {
            let a = ramp(f,at-2,at) * exp(-max(0,f-at)/4.4)
            if a > 0.006 {
                glow(c,x,y,780,752,tint,level*a)
                glow(c,x,y,870,8,tint,level*0.44*a)
            }
        }
        c.restoreGState()
        if f >= 630 {
            field(c,(f-630)/30,live*ramp(f,630,657)*1.32,finale:true)
        }
        label(c,f,93,254,"ELEMENTAL ALCHEMY","40 种元素  ·  60 条配方  ·  裸手抓取合成")
        label(c,f,254,463,"LIVING WEATHER","沙盘贴合彩虹  ·  天降 3D 雷电  ·  全场景天气")
        label(c,f,465,619,"CIVILIZATION","8 阶段微缩世界实时演化")
        label(c,f,647,805,"COSMOS","世界最初一无所有，直到你伸出了手。")
    }
    let brightness = ramp(f,0,15)*(1-ramp(f,884,899))
    if brightness < 1 {
        c.setFillColor(color(0x000000,1-brightness)); c.fill(canvas)
    }
}

// MARK: - AVC + AAC master
func encode() throws {
    let scratch = work.appendingPathComponent("master-\(UUID().uuidString).mp4")
    let writer = try AVAssetWriter(outputURL:scratch,fileType:.mp4)
    writer.movieTimeScale = 44100
    writer.shouldOptimizeForNetworkUse = true
    let videoSettings: [String:Any] = [
        AVVideoCodecKey:AVVideoCodecType.h264,
        AVVideoWidthKey:W, AVVideoHeightKey:H,
        AVVideoEncoderSpecificationKey:[
            kVTVideoEncoderSpecification_EnableHardwareAcceleratedVideoEncoder as String:true],
        AVVideoColorPropertiesKey:[AVVideoColorPrimariesKey:AVVideoColorPrimaries_ITU_R_709_2,
            AVVideoTransferFunctionKey:AVVideoTransferFunction_ITU_R_709_2,
            AVVideoYCbCrMatrixKey:AVVideoYCbCrMatrix_ITU_R_709_2],
        AVVideoCompressionPropertiesKey:[
            AVVideoAverageBitRateKey:9_400_000, AVVideoExpectedSourceFrameRateKey:fps,
            AVVideoMaxKeyFrameIntervalKey:60,AVVideoAllowFrameReorderingKey:false,
            AVVideoProfileLevelKey:AVVideoProfileLevelH264HighAutoLevel]]
    let vi = AVAssetWriterInput(mediaType:.video,outputSettings:videoSettings)
    vi.mediaTimeScale = 30000
    let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput:vi,sourcePixelBufferAttributes:[
        kCVPixelBufferWidthKey as String:W,kCVPixelBufferHeightKey as String:H,
        kCVPixelBufferPixelFormatTypeKey as String:kCVPixelFormatType_32BGRA,
        kCVPixelBufferIOSurfacePropertiesKey as String:[:] as [String:Any],
        kCVPixelBufferCGImageCompatibilityKey as String:true,
        kCVPixelBufferCGBitmapContextCompatibilityKey as String:true])
    let ai = AVAssetWriterInput(mediaType:.audio,outputSettings:[
        AVFormatIDKey:kAudioFormatMPEG4AAC,AVSampleRateKey:44100,AVNumberOfChannelsKey:2,
        AVEncoderBitRateKey:192000,AVEncoderBitRateStrategyKey:AVAudioBitRateStrategy_Constant])
    check(writer.canAdd(vi),"Unsupported video settings"); writer.add(vi)
    check(writer.canAdd(ai),"Unsupported audio settings"); writer.add(ai)
    let wav = AVURLAsset(url:media.appendingPathComponent("promo_audio.wav"))
    check(wav.duration == timecode(length),"Run make_audio.py first.")
    let reader = try AVAssetReader(asset:wav)
    let audio = AVAssetReaderTrackOutput(track:wav.tracks(withMediaType:.audio)[0],
        outputSettings:[AVFormatIDKey:kAudioFormatLinearPCM,AVLinearPCMBitDepthKey:16,
                        AVLinearPCMIsFloatKey:false,AVLinearPCMIsBigEndianKey:false,
                        AVLinearPCMIsNonInterleaved:false])
    reader.add(audio)
    check(reader.startReading() && writer.startWriting(),"Failed starting A/V: \(String(describing:writer.error))")
    writer.startSession(atSourceTime:.zero)
    let pool = adaptor.pixelBufferPool!
    // The encoders apply independent backpressure. A serial audio queue lets
    // AAC run ahead far enough for the hardware video encoder to drain.
    let audioDone = DispatchSemaphore(value:0)
    ai.requestMediaDataWhenReady(on: DispatchQueue(label:"genesis.audio")) {
        while ai.isReadyForMoreMediaData {
            if let sample = audio.copyNextSampleBuffer() {
                check(ai.append(sample),"AAC encode failed")
            } else {
                ai.markAsFinished()
                audioDone.signal()
                return
            }
        }
    }
    func wait(_ input: AVAssetWriterInput) {
        let start = Date()
        while !input.isReadyForMoreMediaData {
            check(writer.status == .writing && Date().timeIntervalSince(start) < 12,
                  "Encoder stalled: \(String(describing:writer.error))")
            Thread.sleep(forTimeInterval:0.002)
        }
    }
    let start = Date()
    for f in 0..<length {
        try autoreleasepool {
            wait(vi)
            let frame = try composite(f)
            var buf: CVPixelBuffer?
            check(CVPixelBufferPoolCreatePixelBuffer(nil,pool,&buf)==kCVReturnSuccess,"Video buffer allocation failed")
            let px = buf!
            ci.render(frame,to:px,bounds:canvas,colorSpace:rgb)
            CVPixelBufferLockBaseAddress(px,[])
            do {
                let ctx = CGContext(data:CVPixelBufferGetBaseAddress(px),width:W,height:H,
                                    bitsPerComponent:8,bytesPerRow:CVPixelBufferGetBytesPerRow(px),
                                    space:rgb,bitmapInfo:flags)!
                finish(ctx,f)
                ctx.flush()
            }
            CVPixelBufferUnlockBaseAddress(px,[])
            check(adaptor.append(px,withPresentationTime:timecode(f)),"Video: \(String(describing:writer.error))")
        }
        if f % 90 == 0 { print("frame \(f)/900   \(Int(Date().timeIntervalSince(start)))s"); fflush(stdout) }
    }
    vi.markAsFinished()
    check(audioDone.wait(timeout:.now()+15) == .success && reader.status == .completed,"Incomplete PCM read")
    writer.endSession(atSourceTime:timecode(length))

    let done = DispatchSemaphore(value:0)
    writer.finishWriting { done.signal() }
    done.wait()
    check(writer.status == .completed, "Finalization failed: \(String(describing:writer.error))")
    let fm = FileManager.default
    if fm.fileExists(atPath:master.path) { _ = try fm.replaceItemAt(master,withItemAt:scratch) }
    else { try fm.moveItem(at:scratch,to:master) }
    print(master.path)
}
try FileManager.default.createDirectory(at:work,withIntermediateDirectories:true)
try FileManager.default.createDirectory(at:master.deletingLastPathComponent(),withIntermediateDirectories:true)
try encode()
