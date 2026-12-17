// Check the actual distribution file, decoding both elementary streams in full.
import Foundation
import AVFoundation
import CoreGraphics
import ImageIO

let dist = URL(fileURLWithPath:FileManager.default.currentDirectoryPath).appendingPathComponent("dist")
let url = dist.appendingPathComponent("GenesisLab_Promo_30s.mp4")
let proof = dist.appendingPathComponent("promo_storyboard_preview.png")
func require(_ value: Bool, _ issue: String) {
    if !value { FileHandle.standardError.write(Data(("QC failed: "+issue+"\n").utf8)); exit(1) }
}
let bytes = try url.resourceValues(forKeys:[.fileSizeKey]).fileSize!
require(bytes > 0,"empty MP4")
let asset = AVURLAsset(url:url,options:[AVURLAssetPreferPreciseDurationAndTimingKey:true])
let video = asset.tracks(withMediaType:.video), audio = asset.tracks(withMediaType:.audio)
require(video.count == 1 && audio.count == 1,"expected one picture and one sound track")
let v = video[0], a = audio[0], end = CMTime(value:900,timescale:30)
let vfmt = v.formatDescriptions[0] as! CMFormatDescription
let afmt = a.formatDescriptions[0] as! CMFormatDescription
let desc = CMAudioFormatDescriptionGetStreamBasicDescription(afmt)!.pointee
require(CMFormatDescriptionGetMediaSubType(vfmt)==kCMVideoCodecType_H264,"expected avc1")
require(CMFormatDescriptionGetMediaSubType(afmt)==kAudioFormatMPEG4AAC,"expected AAC")
require(v.naturalSize==CGSize(width:1920,height:1080) && abs(v.nominalFrameRate-30)<0.001,"raster or frame rate")
require(desc.mSampleRate==44100 && desc.mChannelsPerFrame==2,"sample rate or channel count")
require(asset.duration==end && v.timeRange.duration==end && a.timeRange.duration==end,
        "durations \(asset.duration.seconds) v=\(v.timeRange.duration.seconds) a=\(a.timeRange.duration.seconds)")
require(v.timeRange.start == .zero && a.timeRange.start == .zero,"non-zero start")
let r = try AVAssetReader(asset:asset)
let vo = AVAssetReaderTrackOutput(track:v,outputSettings:[
    kCVPixelBufferPixelFormatTypeKey as String:kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange])
let ao = AVAssetReaderTrackOutput(track:a,outputSettings:[
    AVFormatIDKey:kAudioFormatLinearPCM,AVLinearPCMIsFloatKey:true,
    AVLinearPCMBitDepthKey:32,AVLinearPCMIsNonInterleaved:false,AVLinearPCMIsBigEndianKey:false])
vo.alwaysCopiesSampleData=false
r.add(vo); r.add(ao)
require(r.startReading(),"asset reader could not start")
var frames=0, pcm=0, energy=0.0, peak=0.0, stereo=0.0
var levels = [Double](repeating:0,count:30)
while let s = vo.copyNextSampleBuffer() {
    require(s.presentationTimeStamp == CMTime(value:Int64(frames),timescale:30),"invalid PTS at \(frames)")
    guard let p = s.imageBuffer else { fatalError("missing picture") }
    require(CVPixelBufferGetWidth(p)==1920 && CVPixelBufferGetHeight(p)==1080,"decoded size")
    CVPixelBufferLockBaseAddress(p,.readOnly)
    let base = CVPixelBufferGetBaseAddressOfPlane(p,0)!.assumingMemoryBound(to:UInt8.self)
    let strideY = CVPixelBufferGetBytesPerRowOfPlane(p,0)
    var maximum = 0
    for y in stride(from:0,to:1080,by:13) {
        for x in stride(from:0,to:1920,by:13) { maximum = max(maximum,Int(base[y*strideY+x])) }
    }
    CVPixelBufferUnlockBaseAddress(p,.readOnly)
    if (15...884).contains(frames) { require(maximum > 60,"black frame \(frames)") }
    if frames == 0 || frames == 899 { require(maximum < 25,"fade endpoint \(frames)") }
    frames+=1
}
while let s = ao.copyNextSampleBuffer() {
    let b = s.dataBuffer!
    let count = CMBlockBufferGetDataLength(b)
    var samples = [Float](repeating:0,count:count/4)
    let result = samples.withUnsafeMutableBytes { buf in
        CMBlockBufferCopyDataBytes(b,atOffset:0,dataLength:count,destination:buf.baseAddress!)
    }
    require(result == noErr,"bad PCM buffer")
    for j in stride(from:0,to:samples.count,by:2) {
        let l=Double(samples[j]), r=Double(samples[j+1])
        let e = (l*l+r*r)/2
        energy += e; stereo += (l-r)*(l-r)
        levels[min(29,pcm/44100)] += e
        peak = max(peak,abs(l),abs(r)); pcm+=1
    }
}
require(r.status == .completed,"decoder failed")
require(frames==900,"decoded \(frames) frames")
require(pcm==1323000,"decoded \(pcm) stereo frames")
require(peak > 0.2 && peak < 0.90 && stereo > 0.05 && levels.allSatisfy({ $0/44100 > 1e-8 }),"audio peak \(peak), silence or mono")
require((8_000_000...10_000_000).contains(v.estimatedDataRate),"video bitrate")
require((187_000...197_000).contains(a.estimatedDataRate),"AAC bitrate")
let mbps = Double(bytes)*8/30e6
print(String(format:"%.6f s  avc1  1920x1080  %.3f fps  %d frames  %.3f Mbps",
             asset.duration.seconds,Double(v.nominalFrameRate),frames,Double(v.estimatedDataRate)/1e6))
print(String(format:"AAC  stereo  %.0f Hz  %.2f kbps  %d samples  decoded peak %.2f dBFS  RMS %.2f dBFS",
             desc.mSampleRate,Double(a.estimatedDataRate)/1000,pcm,20*log10(peak),10*log10(energy/Double(pcm))))
print(String(format:"%d bytes  %.3f MiB  %.3f Mbps overall",bytes,Double(bytes)/1048576,mbps))

// Six exact output PTS values. No re-created artwork or substituted stills.
let request = [45,195,360,540,720,855]
let gen = AVAssetImageGenerator(asset:asset)
gen.appliesPreferredTrackTransform=true
gen.requestedTimeToleranceAfter = .zero
gen.requestedTimeToleranceBefore = .zero
let width=800, height=450, gap=5
let sheet=CGContext(data:nil,width:3*width+2*gap,height:2*height+gap,bitsPerComponent:8,bytesPerRow:0,
                    space:CGColorSpace(name:CGColorSpace.sRGB)!,bitmapInfo:CGImageAlphaInfo.premultipliedLast.rawValue)!
sheet.setFillColor(red:0.02,green:0.04,blue:0.07,alpha:1)
sheet.fill(CGRect(x:0,y:0,width:sheet.width,height:sheet.height))
sheet.interpolationQuality = .high
for (i,frame) in request.enumerated() {
    let time = CMTime(value:Int64(frame),timescale:30)
    var actual = CMTime.invalid
    let cg = try gen.copyCGImage(at:time,actualTime:&actual)
    require(actual == time,"incorrect frame returned at \(time.seconds)")
    sheet.draw(cg,in:CGRect(x:(i%3)*(width+gap),y:(1-i/3)*(height+gap),width:width,height:height))
}
let dst = CGImageDestinationCreateWithURL(proof as CFURL,"public.png" as CFString,1,nil)!
CGImageDestinationAddImage(dst,sheet.makeImage()!,nil)
require(CGImageDestinationFinalize(dst),"contact sheet write")
let source = CGImageSourceCreateWithURL(proof as CFURL,nil)!
require(CGImageSourceCreateImageAtIndex(source,0,nil)?.width == sheet.width,"contact sheet decoding")
print("QC passed. \(proof.path)")
