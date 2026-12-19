import CoreMIDI
import Foundation
import OSLog
@_implementationOnly import JebolEngine

final class ScriptMidi {
    static let shared = ScriptMidi()
    static let longestArrival = 1024
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "midi")

    private var client = MIDIClientRef()
    private var connections: [Int32: MidiConnection] = [:]

    static func sources() -> [MIDIEndpointRef] {
        (0..<MIDIGetNumberOfSources()).map { MIDIGetSource($0) }
    }

    static func destinations() -> [MIDIEndpointRef] {
        (0..<MIDIGetNumberOfDestinations()).map { MIDIGetDestination($0) }
    }

    static func name(_ endpoint: MIDIEndpointRef) -> String {
        var name: Unmanaged<CFString>?
        guard MIDIObjectGetStringProperty(endpoint, kMIDIPropertyDisplayName, &name) == noErr,
              let name else { return "MIDI \(endpoint)" }
        return name.takeRetainedValue() as String
    }

    static func list(sources: [String], destinations: [String]) -> String {
        (sources.map { "in\t\(clean($0))" } + destinations.map { "out\t\(clean($0))" }).joined(separator: "\n")
    }

    static func hexadecimal(_ octets: [UInt8]) -> String {
        octets.map { String(format: "%02x", $0) }.joined()
    }

    static func octets(_ hexadecimal: String) -> [UInt8]? {
        let digits = Array(hexadecimal.utf8)
        guard digits.count % 2 == 0 else { return nil }
        return stride(from: 0, to: digits.count, by: 2).map { at in
            UInt8(String(decoding: digits[at..<at + 2], as: UTF8.self), radix: 16)
        }.reduce(into: [UInt8]?([])) { built, octet in
            guard let octet else { built = nil; return }
            built?.append(octet)
        }
    }

    static func arrivals(connection: Int32, octets: [UInt8]) -> [String] {
        stride(from: 0, to: octets.count, by: longestArrival).map { at in
            "\(connection) \(hexadecimal(Array(octets[at..<min(at + longestArrival, octets.count)])))"
        }
    }

    private static func clean(_ name: String) -> String {
        name.replacingOccurrences(of: "\t", with: " ").replacingOccurrences(of: "\n", with: " ")
    }

    func install() {
        _ = NativeRuntime.shared.observe { message in
            if message.kind == JEBOL_BRIDGE_FINISHED { self.closeEveryConnection() }
        }
    }

    func list(reply: @escaping (HostAnswer) -> Void) {
        reply(.given(Self.list(sources: Self.sources().map(Self.name),
                               destinations: Self.destinations().map(Self.name))))
    }

    func open(_ question: String, reply: @escaping (HostAnswer) -> Void) {
        let fields = question.components(separatedBy: "\n").compactMap { Int($0) }
        guard fields.count == 3, let number = Int32(exactly: fields[0]) else {
            return reply(.refused("a MIDI connection is opened by its number, input and output"))
        }
        let sources = Self.sources()
        let destinations = Self.destinations()
        let input = fields[1], output = fields[2]
        guard input <= sources.count, output <= destinations.count else {
            return reply(.refused("that MIDI port is gone"))
        }
        guard ensureClient() else { return reply(.refused("CoreMIDI would not make a client")) }
        do {
            connections[number] = try MidiConnection(
                number: number, client: client,
                source: input > 0 ? sources[input - 1] : nil,
                destination: output > 0 ? destinations[output - 1] : nil)
            reply(.given(""))
        } catch {
            reply(.refused(error.localizedDescription))
        }
    }

    func send(_ question: String, reply: @escaping (HostAnswer) -> Void) {
        let fields = question.components(separatedBy: "\n")
        guard fields.count == 2, let number = Int32(fields[0]), let octets = Self.octets(fields[1]) else {
            return reply(.refused("a MIDI message is sent by its connection and its octets"))
        }
        guard let connection = connections[number] else { return reply(.refused("that MIDI connection is closed")) }
        let status = connection.send(octets)
        reply(status == noErr ? .given("") : .refused("CoreMIDI could not send: \(status)"))
    }

    func close(_ question: String) {
        guard let number = Int32(question) else { return }
        connections.removeValue(forKey: number)?.close()
    }

    private func ensureClient() -> Bool {
        if client != 0 { return true }
        let status = MIDIClientCreateWithBlock("JEBOL" as CFString, &client) { _ in }
        if status != noErr { Self.log.error("MIDIClientCreate failed: \(status)") }
        return status == noErr
    }

    private func closeEveryConnection() {
        connections.values.forEach { $0.close() }
        connections = [:]
    }
}

struct MidiFailure: LocalizedError {
    let status: OSStatus
    var errorDescription: String? { "CoreMIDI refused: \(status)" }
}

final class MidiConnection {
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "midi")

    private let number: Int32
    private var inputPort = MIDIPortRef()
    private var outputPort = MIDIPortRef()
    private let source: MIDIEndpointRef?
    private let destination: MIDIEndpointRef?

    init(number: Int32, client: MIDIClientRef, source: MIDIEndpointRef?, destination: MIDIEndpointRef?) throws {
        self.number = number
        self.source = source
        self.destination = destination
        if let source {
            try check(MIDIInputPortCreateWithBlock(client, "JEBOL in \(number)" as CFString, &inputPort) {
                [number] packets, _ in
                MidiConnection.hear(number: number, packets: packets)
            })
            try check(MIDIPortConnectSource(inputPort, source, nil))
        }
        if destination != nil {
            try check(MIDIOutputPortCreate(client, "JEBOL out \(number)" as CFString, &outputPort))
        }
    }

    func send(_ octets: [UInt8]) -> OSStatus {
        guard let destination else { return OSStatus(kMIDIInvalidPort) }
        let size = MemoryLayout<MIDIPacketList>.size + octets.count
        let buffer = UnsafeMutableRawPointer.allocate(byteCount: size, alignment: MemoryLayout<MIDIPacketList>.alignment)
        defer { buffer.deallocate() }
        let list = buffer.bindMemory(to: MIDIPacketList.self, capacity: 1)
        var packet = MIDIPacketListInit(list)
        packet = MIDIPacketListAdd(list, size, packet, 0, octets.count, octets)
        return MIDISend(outputPort, destination, list)
    }

    func close() {
        if let source, inputPort != 0 { MIDIPortDisconnectSource(inputPort, source) }
        if inputPort != 0 { MIDIPortDispose(inputPort) }
        if outputPort != 0 { MIDIPortDispose(outputPort) }
        inputPort = 0
        outputPort = 0
    }

    private static func hear(number: Int32, packets: UnsafePointer<MIDIPacketList>) {
        var octets: [UInt8] = []
        let dataOffset = MemoryLayout<MIDIPacket>.offset(of: \MIDIPacket.data) ?? 10
        for packet in packets.unsafeSequence() {
            let data = UnsafeRawPointer(packet).advanced(by: dataOffset)
            octets.append(contentsOf: UnsafeRawBufferPointer(start: data, count: Int(packet.pointee.length)))
        }
        for arrival in ScriptMidi.arrivals(connection: number, octets: octets)
            where !NativeRuntime.shared.fire(JEBOL_FIRING_MIDI_ARRIVED, name: arrival) {
            log.error("the runtime refused a MIDI arrival")
        }
    }

    private func check(_ status: OSStatus) throws {
        if status != noErr { throw MidiFailure(status: status) }
    }
}
