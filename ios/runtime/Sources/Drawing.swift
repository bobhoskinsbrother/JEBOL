import CoreGraphics
import Foundation

struct Drawing: Decodable {
    let wide: Int
    let high: Int
    let paint: [DrawingCall]

    static func decode(_ bytes: Data) throws -> Drawing {
        try JSONDecoder().decode(Drawing.self, from: bytes)
    }
}

struct DrawingRectangle: Decodable {
    let across: Double
    let down: Double
    let wide: Double
    let high: Double

    var rectangle: CGRect { CGRect(x: across, y: down, width: wide, height: high) }
}

struct Placement {
    let clip: DrawingRectangle
    let clipShape: [PathStep]
    let opacity: Int
    let transform: CGAffineTransform
}

enum DrawingCall: Decodable {
    case fill(Placement, Fill)
    case stroke(Placement, Stroke)
    case picture(Placement, PlacedPicture)
    case text(Placement, PlacedText)

    var placement: Placement {
        switch self {
        case .fill(let placed, _), .stroke(let placed, _), .picture(let placed, _), .text(let placed, _): placed
        }
    }

    private enum Keys: String, CodingKey {
        case type, clip, clipShape = "clip-shape", opacity, transform
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: Keys.self)
        let numbers = try fields.decode([Double].self, forKey: .transform)
        guard numbers.count == 6 else {
            throw DecodingError.dataCorruptedError(forKey: .transform, in: fields,
                                                   debugDescription: "a transform is six numbers")
        }
        let placed = Placement(
            clip: try fields.decode(DrawingRectangle.self, forKey: .clip),
            clipShape: try fields.decode([PathStep].self, forKey: .clipShape),
            opacity: try fields.decode(Int.self, forKey: .opacity),
            transform: CGAffineTransform(a: numbers[0], b: numbers[1], c: numbers[2],
                                         d: numbers[3], tx: numbers[4], ty: numbers[5]))
        switch try fields.decode(String.self, forKey: .type) {
        case "fill": self = .fill(placed, try Fill(from: decoder))
        case "stroke": self = .stroke(placed, try Stroke(from: decoder))
        case "picture": self = .picture(placed, try PlacedPicture(from: decoder))
        case "text": self = .text(placed, try PlacedText(from: decoder))
        case let unknown:
            throw DecodingError.dataCorruptedError(forKey: .type, in: fields,
                                                   debugDescription: "no call is a \(unknown)")
        }
    }
}

enum FillRule: String, Decodable {
    case nonZero = "non-zero"
    case evenOdd = "even-odd"
}

struct Fill: Decodable {
    let path: [PathStep]
    let rule: FillRule
    let colour: DrawingColour?
    let gradient: Gradient?
    let smooth: Bool
}

struct Stroke: Decodable {
    let path: [PathStep]
    let colour: DrawingColour
    let width: Double
    let cap: String
    let join: String
    let dashes: [Double]
    let smooth: Bool
}

struct PlacedPicture: Decodable {
    let across: Double
    let down: Double
    let drawWide: Double
    let drawHigh: Double
    let pixelWide: Int
    let pixelHigh: Int
    let pixels: Data

    private enum Keys: String, CodingKey {
        case across, down, drawWide = "draw-wide", drawHigh = "draw-high"
        case pixelWide = "pixel-wide", pixelHigh = "pixel-high", pixels
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: Keys.self)
        across = try fields.decode(Double.self, forKey: .across)
        down = try fields.decode(Double.self, forKey: .down)
        drawWide = try fields.decode(Double.self, forKey: .drawWide)
        drawHigh = try fields.decode(Double.self, forKey: .drawHigh)
        pixelWide = try fields.decode(Int.self, forKey: .pixelWide)
        pixelHigh = try fields.decode(Int.self, forKey: .pixelHigh)
        guard let octets = Data(base64Encoded: try fields.decode(String.self, forKey: .pixels)),
              octets.count == pixelWide * pixelHigh * 4 else {
            throw DecodingError.dataCorruptedError(forKey: .pixels, in: fields,
                                                   debugDescription: "a picture's pixels are four octets each")
        }
        pixels = octets
    }
}

struct TextPiece: Decodable {
    let across: Double
    let baseline: Double
    let text: String
    let colour: DrawingColour
    let size: Double
    let bold: Bool
    let italic: Bool
    let fixedWidth: Bool
    let spacing: Double

    private enum CodingKeys: String, CodingKey {
        case across, baseline, text, colour, size, bold, italic, fixedWidth = "fixed-width", spacing
    }
}

struct TextLine: Decodable {
    let pieces: [TextPiece]
}

struct Patch: Decodable {
    let across: Double
    let top: Double
    let wide: Double
    let high: Double

    var rectangle: CGRect { CGRect(x: across, y: top, width: wide, height: high) }
}

struct Caret: Decodable {
    let across: Double
    let top: Double
    let wide: Double
    let high: Double
    let colour: DrawingColour

    var rectangle: CGRect { CGRect(x: across, y: top, width: wide, height: high) }
}

struct Shadow: Decodable {
    let across: Double
    let down: Double
    let colour: DrawingColour
}

struct PlacedText: Decodable {
    let selectionColour: DrawingColour
    let lines: [TextLine]
    let selection: [Patch]
    let caret: Caret?
    let shadow: Shadow?

    private enum Keys: String, CodingKey {
        case selectionColour = "selection-colour", lines, selection, caret, shadow
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: Keys.self)
        selectionColour = try fields.decode(DrawingColour.self, forKey: .selectionColour)
        lines = try fields.decode([TextLine].self, forKey: .lines)
        selection = try fields.decode([Patch].self, forKey: .selection)
        caret = try fields.decodeIfPresent(Caret.self, forKey: .caret)
        shadow = try fields.decodeIfPresent(Shadow.self, forKey: .shadow)
    }
}

struct GradientStop: Decodable {
    let at: Double
    let colour: DrawingColour
}

struct Gradient: Decodable {
    let radial: Bool
    let acrossStart: Double
    let downStart: Double
    let acrossEnd: Double
    let downEnd: Double
    let radius: Double
    let stops: [GradientStop]

    private enum Keys: String, CodingKey {
        case gradient, acrossStart = "across-start", downStart = "down-start"
        case acrossEnd = "across-end", downEnd = "down-end", radius, stops
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: Keys.self)
        radial = try fields.decode(String.self, forKey: .gradient) == "radial"
        acrossStart = try fields.decode(Double.self, forKey: .acrossStart)
        downStart = try fields.decode(Double.self, forKey: .downStart)
        acrossEnd = try fields.decode(Double.self, forKey: .acrossEnd)
        downEnd = try fields.decode(Double.self, forKey: .downEnd)
        radius = try fields.decode(Double.self, forKey: .radius)
        stops = try fields.decode([GradientStop].self, forKey: .stops)
    }
}

enum PathStep: Decodable {
    case moveTo(CGPoint)
    case lineTo(CGPoint)
    case quadraticTo(CGPoint, control: CGPoint)
    case cubicTo(CGPoint, first: CGPoint, second: CGPoint)
    case ellipseAt(CGPoint, radii: CGSize)
    case arcTo(CGPoint, radii: CGSize, begins: Double, turns: Double, closes: Bool)
    case close

    private enum Keys: String, CodingKey {
        case step, across, down
        case controlAcross = "control-across", controlDown = "control-down"
        case secondAcross = "second-across", secondDown = "second-down"
        case radiusAcross = "radius-across", radiusDown = "radius-down"
        case begins, turns, closes
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: Keys.self)
        func point(_ across: Keys, _ down: Keys) throws -> CGPoint {
            CGPoint(x: try fields.decode(Double.self, forKey: across), y: try fields.decode(Double.self, forKey: down))
        }
        func radii() throws -> CGSize {
            CGSize(width: try fields.decode(Double.self, forKey: .radiusAcross),
                   height: try fields.decode(Double.self, forKey: .radiusDown))
        }
        switch try fields.decode(String.self, forKey: .step) {
        case "move-to": self = .moveTo(try point(.across, .down))
        case "line-to": self = .lineTo(try point(.across, .down))
        case "quadratic-to": self = .quadraticTo(try point(.across, .down), control: try point(.controlAcross, .controlDown))
        case "cubic-to":
            self = .cubicTo(try point(.across, .down), first: try point(.controlAcross, .controlDown),
                            second: try point(.secondAcross, .secondDown))
        case "ellipse-at": self = .ellipseAt(try point(.across, .down), radii: try radii())
        case "arc-to":
            self = .arcTo(try point(.across, .down), radii: try radii(),
                          begins: try fields.decode(Double.self, forKey: .begins),
                          turns: try fields.decode(Double.self, forKey: .turns),
                          closes: try fields.decode(Bool.self, forKey: .closes))
        case "close": self = .close
        case let unknown:
            throw DecodingError.dataCorruptedError(forKey: .step, in: fields, debugDescription: "no step is a \(unknown)")
        }
    }
}

struct DrawingColour: Decodable, Equatable {
    let red: Double
    let green: Double
    let blue: Double
    let alpha: Double

    var cgColor: CGColor {
        CGColor(srgbRed: red / 255, green: green / 255, blue: blue / 255, alpha: alpha)
    }

    init(red: Double, green: Double, blue: Double, alpha: Double) {
        self.red = red
        self.green = green
        self.blue = blue
        self.alpha = alpha
    }

    init(from decoder: Decoder) throws {
        let spelled = try decoder.singleValueContainer().decode(String.self)
        guard let parsed = DrawingColour(css: spelled) else {
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath,
                                                    debugDescription: "\(spelled) is not a colour"))
        }
        self = parsed
    }

    init?(css: String) {
        if css.hasPrefix("#"), css.count == 7, let value = UInt32(css.dropFirst(), radix: 16) {
            self.init(red: Double(value >> 16 & 0xFF), green: Double(value >> 8 & 0xFF),
                      blue: Double(value & 0xFF), alpha: 1)
            return
        }
        guard css.hasPrefix("rgba("), css.hasSuffix(")") else { return nil }
        let parts = css.dropFirst(5).dropLast().split(separator: ",").compactMap { Double($0) }
        guard parts.count == 4 else { return nil }
        self.init(red: parts[0], green: parts[1], blue: parts[2], alpha: parts[3])
    }
}
