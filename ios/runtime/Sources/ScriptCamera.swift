import AVFoundation
import Foundation
import OSLog
@_implementationOnly import JebolEngine

final class ScriptCamera {
    static let shared = ScriptCamera()
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "camera")

    private var filming: [Int32: CameraSession] = [:]

    static func devices() -> [AVCaptureDevice] {
        AVCaptureDevice.DiscoverySession(deviceTypes: [.builtInWideAngleCamera, .external],
                                         mediaType: .video, position: .unspecified).devices
    }

    static func list(_ devices: [AVCaptureDevice]) -> String {
        devices.enumerated().map { index, device in
            "\(index + 1)\t\(device.localizedName)\t\(facing(device.position))"
        }.joined(separator: "\n")
    }

    static func facing(_ position: AVCaptureDevice.Position) -> String {
        switch position {
        case .front: return "front"
        case .back: return "back"
        default: return "external"
        }
    }

    static func preset(wide: Int, high: Int) -> (AVCaptureSession.Preset, Int, Int) {
        let presets: [(AVCaptureSession.Preset, Int, Int)] = [
            (.vga640x480, 640, 480), (.hd1280x720, 1280, 720), (.hd1920x1080, 1920, 1080)]
        let wanted = (wide > 0 ? wide : 1280) * (high > 0 ? high : 720)
        return presets.min { abs($0.1 * $0.2 - wanted) < abs($1.1 * $1.2 - wanted) }!
    }

    static func redGreenBlueAlpha(fromBlueGreenRedAlpha pixels: UnsafePointer<UInt8>, wide: Int, high: Int,
                                  rowBytes: Int) -> [UInt8] {
        var converted = [UInt8](repeating: 0, count: wide * high * 4)
        for row in 0..<high {
            for column in 0..<wide {
                let from = row * rowBytes + column * 4
                let to = (row * wide + column) * 4
                converted[to] = pixels[from + 2]
                converted[to + 1] = pixels[from + 1]
                converted[to + 2] = pixels[from]
                converted[to + 3] = 255
            }
        }
        return converted
    }

    func install() {
        _ = NativeRuntime.shared.observe { message in
            if message.kind == JEBOL_BRIDGE_FINISHED { self.stopEveryStream() }
        }
    }

    func list(reply: @escaping (HostAnswer) -> Void) {
        reply(.given(Self.list(Self.devices())))
    }

    func open(_ question: String, declared: [String: Any] = Bundle.main.infoDictionary ?? [:],
              reply: @escaping (HostAnswer) -> Void) {
        let fields = question.components(separatedBy: "\n")
        guard fields.count == 5, let stream = Int32(fields[0]), let id = Int(fields[1]),
              let wide = Int(fields[2]), let high = Int(fields[3]), let rate = Double(fields[4]) else {
            return reply(.refused("a camera is opened by its stream, id, size and rate"))
        }
        guard declared["NSCameraUsageDescription"] is String else {
            return reply(.refused("the app does not declare camera, so iOS would end it for filming"))
        }
        let devices = Self.devices()
        guard id >= 1, id <= devices.count else { return reply(.refused("there is no camera \(id)")) }
        AVCaptureDevice.requestAccess(for: .video) { allowed in
            DispatchQueue.main.async {
                guard allowed else { return reply(.nothing) }
                do {
                    let session = try CameraSession(stream: stream, device: devices[id - 1],
                                                    preset: Self.preset(wide: wide, high: high), rate: rate)
                    self.filming[stream] = session
                    session.start()
                    reply(.given(session.mode))
                } catch {
                    reply(.refused(error.localizedDescription))
                }
            }
        }
    }

    func stop(_ question: String) {
        guard let stream = Int32(question) else { return }
        filming.removeValue(forKey: stream)?.stop()
    }

    private func stopEveryStream() {
        filming.values.forEach { $0.stop() }
        filming = [:]
    }
}

final class CameraSession: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "camera")

    private let stream: Int32
    private let session = AVCaptureSession()
    private let frames = DispatchQueue(label: "dev.jebol.camera.frames")
    private var interrupted: NSObjectProtocol?
    let mode: String

    init(stream: Int32, device: AVCaptureDevice, preset: (AVCaptureSession.Preset, Int, Int), rate: Double) throws {
        self.stream = stream
        session.beginConfiguration()
        if session.canSetSessionPreset(preset.0) { session.sessionPreset = preset.0 }
        let input = try AVCaptureDeviceInput(device: device)
        guard session.canAddInput(input) else { throw CocoaError(.featureUnsupported) }
        session.addInput(input)
        let output = AVCaptureVideoDataOutput()
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        output.alwaysDiscardsLateVideoFrames = true
        guard session.canAddOutput(output) else { throw CocoaError(.featureUnsupported) }
        session.addOutput(output)
        var given = 30.0
        if rate > 0, (try? device.lockForConfiguration()) != nil {
            device.activeVideoMinFrameDuration = CMTime(value: 1, timescale: CMTimeScale(rate.rounded()))
            device.unlockForConfiguration()
            given = rate
        }
        session.commitConfiguration()
        mode = "\(preset.1) \(preset.2) \(given)"
        super.init()
        output.setSampleBufferDelegate(self, queue: frames)
        interrupted = NotificationCenter.default.addObserver(forName: .AVCaptureSessionWasInterrupted,
                                                             object: session, queue: .main) { [weak self] _ in
            self?.lose("the camera was interrupted")
        }
    }

    func start() {
        frames.async { self.session.startRunning() }
    }

    func stop() {
        if let interrupted { NotificationCenter.default.removeObserver(interrupted) }
        interrupted = nil
        frames.async { self.session.stopRunning() }
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer,
                       from connection: AVCaptureConnection) {
        guard let image = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        CVPixelBufferLockBaseAddress(image, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(image, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(image) else { return }
        let wide = CVPixelBufferGetWidth(image)
        let high = CVPixelBufferGetHeight(image)
        let pixels = ScriptCamera.redGreenBlueAlpha(fromBlueGreenRedAlpha: base.assumingMemoryBound(to: UInt8.self),
                                                    wide: wide, high: high,
                                                    rowBytes: CVPixelBufferGetBytesPerRow(image))
        _ = pixels.withUnsafeBytes { bytes in
            jebol_engine_frame(stream, Int32(wide), Int32(high), bytes.baseAddress, bytes.count)
        }
    }

    private func lose(_ reason: String) {
        stop()
        if !NativeRuntime.shared.fire(JEBOL_FIRING_CAMERA_LOST, name: "\(stream) \(reason)") {
            Self.log.error("the runtime refused a camera's loss")
        }
    }
}
