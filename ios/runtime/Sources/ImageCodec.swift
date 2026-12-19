import Accelerate
import CoreGraphics
import Foundation
import ImageIO

private let straightRgba = CGBitmapInfo(rawValue: CGImageAlphaInfo.last.rawValue)
private let opaqueRgba = CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue)
private let lossyQuality = 0.6

private let writtenTypes: [String: (identifier: String, keepsAlpha: Bool)] = [
    "png": ("public.png", true),
    "jpeg": ("public.jpeg", false),
    "tiff": ("public.tiff", true),
]

func decodeImage(context: UnsafeMutableRawPointer?, encoded: UnsafePointer<UInt8>?, length: Int, frame: Int32,
                 wide: UnsafeMutablePointer<Int32>?, high: UnsafeMutablePointer<Int32>?,
                 rgba: UnsafeMutablePointer<UnsafeMutablePointer<UInt8>?>?) -> Int32 {
    guard let encoded, let wide, let high, let rgba, frame >= 1,
          let source = CGImageSourceCreateWithData(Data(bytes: encoded, count: length) as CFData, nil),
          Int(frame) <= CGImageSourceGetCount(source),
          let image = CGImageSourceCreateImageAtIndex(source, Int(frame) - 1, nil),
          let pixels = straightPixels(of: image) else { return 0 }
    wide.pointee = Int32(image.width)
    high.pointee = Int32(image.height)
    rgba.pointee = pixels
    return 1
}

private func straightPixels(of image: CGImage) -> UnsafeMutablePointer<UInt8>? {
    guard var stored = vImage_CGImageFormat(cgImage: image),
          let wanted = vImage_CGImageFormat(bitsPerComponent: 8, bitsPerPixel: 32,
                                            colorSpace: rgbSpace(of: image), bitmapInfo: straightRgba),
          let converter = try? vImageConverter.make(sourceFormat: stored, destinationFormat: wanted)
    else { return nil }
    var source = vImage_Buffer()
    guard vImageBuffer_InitWithCGImage(&source, &stored, nil, image, vImage_Flags(kvImageNoFlags)) == kvImageNoError
    else { return nil }
    defer { free(source.data) }
    let rowLength = image.width * 4
    guard let pixels = malloc(rowLength * image.height) else { return nil }
    var target = vImage_Buffer(data: pixels, height: vImagePixelCount(image.height),
                               width: vImagePixelCount(image.width), rowBytes: rowLength)
    guard (try? converter.convert(source: source, destination: &target)) != nil else {
        free(pixels)
        return nil
    }
    return pixels.assumingMemoryBound(to: UInt8.self)
}

private func rgbSpace(of image: CGImage) -> CGColorSpace {
    if let own = image.colorSpace, own.model == .rgb { return own }
    return CGColorSpace(name: CGColorSpace.sRGB)!
}

func encodeImage(context: UnsafeMutableRawPointer?, rgba: UnsafePointer<UInt8>?, wide: Int32, high: Int32,
                 type: UnsafePointer<CChar>?, encoded: UnsafeMutablePointer<UnsafeMutablePointer<UInt8>?>?,
                 length: UnsafeMutablePointer<Int>?) -> Int32 {
    guard let rgba, let type, let encoded, let length,
          let written = writtenTypes[String(cString: type)],
          let image = cgImage(from: rgba, wide: Int(wide), high: Int(high), keepsAlpha: written.keepsAlpha)
    else { return 0 }
    let output = NSMutableData()
    guard let destination = CGImageDestinationCreateWithData(output as CFMutableData,
                                                             written.identifier as CFString, 1, nil) else { return 0 }
    CGImageDestinationAddImage(destination, image,
                               [kCGImageDestinationLossyCompressionQuality: lossyQuality] as CFDictionary)
    guard CGImageDestinationFinalize(destination), output.length > 0,
          let copy = malloc(output.length)?.assumingMemoryBound(to: UInt8.self) else { return 0 }
    memcpy(copy, output.bytes, output.length)
    encoded.pointee = copy
    length.pointee = output.length
    return 1
}

private func cgImage(from rgba: UnsafePointer<UInt8>, wide: Int, high: Int, keepsAlpha: Bool) -> CGImage? {
    guard wide > 0, high > 0, let space = CGColorSpace(name: CGColorSpace.sRGB),
          let provider = CGDataProvider(data: Data(bytes: rgba, count: wide * high * 4) as CFData) else { return nil }
    return CGImage(width: wide, height: high, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: wide * 4,
                   space: space, bitmapInfo: keepsAlpha ? straightRgba : opaqueRgba, provider: provider,
                   decode: nil, shouldInterpolate: false, intent: .defaultIntent)
}
