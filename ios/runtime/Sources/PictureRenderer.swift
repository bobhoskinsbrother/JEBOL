import CoreGraphics
import CoreText
import Foundation

struct PictureRenderer {
    private static let italicSlant = tan(12 * Double.pi / 180)
    private static let boldStrokePercent = -3.0

    let font: CarriedFont

    func paint(_ drawing: Drawing, in context: CGContext) {
        for call in drawing.paint {
            paint(call, in: context)
        }
    }

    func renderOnWhite(_ drawing: Drawing, scale: Int) -> RenderedPixels {
        let wide = drawing.wide * scale
        let high = drawing.high * scale
        let context = CGContext(data: nil, width: max(wide, 1), height: max(high, 1), bitsPerComponent: 8,
                                bytesPerRow: 0, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.translateBy(x: 0, y: CGFloat(high))
        context.scaleBy(x: CGFloat(scale), y: -CGFloat(scale))
        context.setFillColor(CGColor(srgbRed: 1, green: 1, blue: 1, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: drawing.wide, height: drawing.high))
        paint(drawing, in: context)
        let bytes = context.data!.assumingMemoryBound(to: UInt8.self)
        var rgba = [UInt8](repeating: 0, count: wide * high * 4)
        for row in 0..<high {
            let from = bytes + row * context.bytesPerRow
            for at in 0..<(wide * 4) { rgba[row * wide * 4 + at] = from[at] }
        }
        return RenderedPixels(wide: wide, high: high, rgba: rgba)
    }

    private func paint(_ call: DrawingCall, in context: CGContext) {
        let placed = call.placement
        context.saveGState()
        defer { context.restoreGState() }
        context.clip(to: placed.clip.rectangle)
        if !placed.clipShape.isEmpty {
            let shape = Self.path(of: placed.clipShape)
            var transform = placed.transform
            if let moved = shape.copy(using: &transform) {
                context.addPath(moved)
                context.clip()
            }
        }
        context.setAlpha(CGFloat(placed.opacity) / 255)
        context.concatenate(placed.transform)
        switch call {
        case .fill(_, let fill): paint(fill, in: context)
        case .stroke(_, let stroke): paint(stroke, in: context)
        case .picture(_, let picture): paint(picture, in: context)
        case .text(_, let text): paint(text, in: context)
        }
    }

    private func paint(_ fill: Fill, in context: CGContext) {
        context.setShouldAntialias(fill.smooth)
        context.addPath(Self.path(of: fill.path))
        let rule: CGPathFillRule = fill.rule == .evenOdd ? .evenOdd : .winding
        if let gradient = fill.gradient {
            context.clip(using: rule)
            paint(gradient, in: context)
        } else if let colour = fill.colour {
            context.setFillColor(colour.cgColor)
            context.fillPath(using: rule)
        }
    }

    private func paint(_ gradient: Gradient, in context: CGContext) {
        let stops = gradient.stops
        guard let shaded = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB),
                                      colors: stops.map(\.colour.cgColor) as CFArray,
                                      locations: stops.map { CGFloat(min(1, max(0, $0.at))) }) else { return }
        let start = CGPoint(x: gradient.acrossStart, y: gradient.downStart)
        let beyond: CGGradientDrawingOptions = [.drawsBeforeStartLocation, .drawsAfterEndLocation]
        if gradient.radial {
            context.drawRadialGradient(shaded, startCenter: start, startRadius: 0, endCenter: start,
                                       endRadius: gradient.radius, options: beyond)
        } else {
            context.drawLinearGradient(shaded, start: start,
                                       end: CGPoint(x: gradient.acrossEnd, y: gradient.downEnd), options: beyond)
        }
    }

    private func paint(_ stroke: Stroke, in context: CGContext) {
        context.setShouldAntialias(stroke.smooth)
        context.addPath(Self.path(of: stroke.path))
        context.setStrokeColor(stroke.colour.cgColor)
        context.setLineWidth(stroke.width)
        context.setLineCap(Self.cap(stroke.cap))
        context.setLineJoin(Self.join(stroke.join))
        context.setLineDash(phase: 0, lengths: stroke.dashes.map { CGFloat($0) })
        context.strokePath()
    }

    private func paint(_ picture: PlacedPicture, in context: CGContext) {
        guard let image = Self.image(of: picture) else { return }
        context.interpolationQuality = .none
        context.translateBy(x: picture.across, y: picture.down + picture.drawHigh)
        context.scaleBy(x: 1, y: -1)
        context.draw(image, in: CGRect(x: 0, y: 0, width: picture.drawWide, height: picture.drawHigh))
    }

    private func paint(_ text: PlacedText, in context: CGContext) {
        if !text.selection.isEmpty {
            context.setFillColor(text.selectionColour.cgColor)
            context.fill(text.selection.map(\.rectangle))
        }
        if let shadow = text.shadow {
            write(text.lines, movedBy: CGPoint(x: shadow.across, y: shadow.down), colour: shadow.colour, in: context)
        }
        write(text.lines, movedBy: .zero, colour: nil, in: context)
        if let caret = text.caret {
            context.setFillColor(caret.colour.cgColor)
            context.fill(caret.rectangle)
        }
    }

    private func write(_ lines: [TextLine], movedBy moved: CGPoint, colour: DrawingColour?, in context: CGContext) {
        for piece in lines.flatMap(\.pieces) {
            let shown = colour ?? piece.colour
            let written = piece.fixedWidth ? CarriedFont.fixedWidth : font
            var attributes: [NSAttributedString.Key: Any] = [
                NSAttributedString.Key(kCTFontAttributeName as String): written.face(size: piece.size, italic: piece.italic),
                NSAttributedString.Key(kCTForegroundColorAttributeName as String): shown.cgColor,
                NSAttributedString.Key(kCTKernAttributeName as String): piece.spacing,
            ]
            if piece.bold {
                attributes[NSAttributedString.Key(kCTStrokeWidthAttributeName as String)] = Self.boldStrokePercent
                attributes[NSAttributedString.Key(kCTStrokeColorAttributeName as String)] = shown.cgColor
            }
            let line = CTLineCreateWithAttributedString(NSAttributedString(string: piece.text, attributes: attributes))
            context.saveGState()
            context.textMatrix = CGAffineTransform(scaleX: 1, y: -1)
            context.textPosition = CGPoint(x: piece.across + moved.x, y: piece.baseline + moved.y)
            CTLineDraw(line, context)
            context.restoreGState()
        }
    }

    static func italicMatrix() -> CGAffineTransform {
        CGAffineTransform(a: 1, b: 0, c: italicSlant, d: 1, tx: 0, ty: 0)
    }

    static func path(of steps: [PathStep]) -> CGPath {
        let shape = CGMutablePath()
        let turn = Double.pi / 180
        for step in steps {
            switch step {
            case .moveTo(let at): shape.move(to: at)
            case .lineTo(let at): shape.addLine(to: at)
            case .quadraticTo(let at, let control): shape.addQuadCurve(to: at, control: control)
            case .cubicTo(let at, let first, let second): shape.addCurve(to: at, control1: first, control2: second)
            case .ellipseAt(let centre, let radii):
                shape.addEllipse(in: CGRect(x: centre.x - radii.width, y: centre.y - radii.height,
                                            width: radii.width * 2, height: radii.height * 2))
            case .arcTo(let centre, let radii, let begins, let turns, let closes):
                if closes { shape.move(to: centre) }
                let scaled = CGAffineTransform(translationX: centre.x, y: centre.y)
                    .scaledBy(x: radii.width, y: radii.height)
                shape.addArc(center: .zero, radius: 1, startAngle: begins * turn,
                             endAngle: (begins + turns) * turn, clockwise: turns < 0, transform: scaled)
                if closes { shape.closeSubpath() }
            case .close: shape.closeSubpath()
            }
        }
        return shape
    }

    static func image(of picture: PlacedPicture) -> CGImage? {
        var premultiplied = [UInt8](picture.pixels)
        for at in stride(from: 0, to: premultiplied.count, by: 4) {
            let alpha = UInt16(premultiplied[at + 3])
            for channel in at..<(at + 3) {
                premultiplied[channel] = UInt8((UInt16(premultiplied[channel]) * alpha + 127) / 255)
            }
        }
        guard let provider = CGDataProvider(data: Data(premultiplied) as CFData) else { return nil }
        return CGImage(width: picture.pixelWide, height: picture.pixelHigh, bitsPerComponent: 8, bitsPerPixel: 32,
                       bytesPerRow: picture.pixelWide * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                       bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                       provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent)
    }

    private static func cap(_ spelled: String) -> CGLineCap {
        switch spelled {
        case "square": .square
        case "rounded": .round
        default: .butt
        }
    }

    private static func join(_ spelled: String) -> CGLineJoin {
        switch spelled {
        case "round": .round
        case "bevel": .bevel
        default: .miter
        }
    }
}

struct RenderedPixels {
    let wide: Int
    let high: Int
    let rgba: [UInt8]

    func rgb(across: Int, down: Int) -> (red: Int, green: Int, blue: Int) {
        let at = (down * wide + across) * 4
        return (Int(rgba[at]), Int(rgba[at + 1]), Int(rgba[at + 2]))
    }
}

final class CarriedFont {
    static let shared = carried(named: "NotoSans-Regular")
    static let fixedWidth = carried(named: "NotoSansMono-Regular")

    private static func carried(named name: String) -> CarriedFont {
        guard let carried = CarriedFont(bundle: Bundle(for: CarriedFont.self), named: name) else {
            preconditionFailure("the app carries no \(name).ttf, so it cannot write text as JEBOL measured it")
        }
        return carried
    }

    private let graphicsFont: CGFont
    private let facesLock = NSLock()
    private var faces: [String: CTFont] = [:]

    init?(bundle: Bundle, named name: String) {
        guard let url = bundle.url(forResource: name, withExtension: "ttf"),
              let provider = CGDataProvider(url: url as CFURL),
              let read = CGFont(provider) else { return nil }
        graphicsFont = read
    }

    var postScriptName: String { graphicsFont.postScriptName as String? ?? "" }

    var facesHeld: Int {
        facesLock.lock()
        defer { facesLock.unlock() }
        return faces.count
    }

    func dropFaces() {
        facesLock.lock()
        defer { facesLock.unlock() }
        faces.removeAll()
    }

    func face(size: Double, italic: Bool) -> CTFont {
        let key = "\(size) \(italic)"
        facesLock.lock()
        defer { facesLock.unlock() }
        if let made = faces[key] { return made }
        var matrix = italic ? PictureRenderer.italicMatrix() : .identity
        let made = CTFontCreateWithGraphicsFont(graphicsFont, size, &matrix, nil)
        faces[key] = made
        return made
    }
}
