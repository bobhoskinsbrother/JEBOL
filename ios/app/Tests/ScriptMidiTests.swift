import CoreMIDI
import XCTest
import JebolEngine
@testable import JebolRuntime

final class ScriptMidiTests: XCTestCase {
    func testThePortsAreListedInThenOutWithTheirNamesKeptOnOneLine() {
        XCTAssertEqual(ScriptMidi.list(sources: ["Piano"], destinations: ["Synth\tA", "Drums"]),
                       "in\tPiano\nout\tSynth A\nout\tDrums")
        XCTAssertEqual(ScriptMidi.list(sources: [], destinations: []), "")
    }

    func testOctetsAreSpeltInHexadecimalBothWays() {
        XCTAssertEqual(ScriptMidi.hexadecimal([0x90, 0x3C, 0x40, 0x00]), "903c4000")
        XCTAssertEqual(ScriptMidi.octets("903C4000"), [0x90, 0x3C, 0x40, 0x00])
        XCTAssertEqual(ScriptMidi.octets(""), [])
        XCTAssertNil(ScriptMidi.octets("903"))
        XCTAssertNil(ScriptMidi.octets("9g"))
    }

    func testALongArrivalIsSplitSoEachFiringFitsTheEngine() {
        let octets = [UInt8](repeating: 0xF0, count: ScriptMidi.longestArrival * 2 + 1)
        let arrivals = ScriptMidi.arrivals(connection: 7, octets: octets)
        XCTAssertEqual(arrivals.count, 3)
        XCTAssertEqual(arrivals[0].count, 2 + ScriptMidi.longestArrival * 2)
        XCTAssertEqual(arrivals[2], "7 f0")
        XCTAssertLessThanOrEqual(arrivals.map(\.utf8.count).max() ?? 0, 4096)
    }

    @MainActor
    func testAScriptPlaysToADestinationAndHearsASourceTheTestMade() throws {
        var client = MIDIClientRef()
        XCTAssertEqual(MIDIClientCreateWithBlock("JEBOL test" as CFString, &client) { _ in }, noErr)
        var source = MIDIEndpointRef()
        XCTAssertEqual(MIDISourceCreate(client, "JEBOL test source" as CFString, &source), noErr)
        var destination = MIDIEndpointRef()
        let played = expectation(description: "the script's note reaches the destination")
        var heard: [UInt8] = []
        XCTAssertEqual(MIDIDestinationCreateWithBlock(client, "JEBOL test destination" as CFString,
                                                      &destination) { packets, _ in
            for packet in packets.unsafeSequence() {
                let data = UnsafeRawPointer(packet)
                    .advanced(by: MemoryLayout<MIDIPacket>.offset(of: \MIDIPacket.data) ?? 10)
                heard.append(contentsOf: UnsafeRawBufferPointer(start: data, count: Int(packet.pointee.length)))
            }
            Self.send([0x80, 0x3C, 0x00], from: source)
            played.fulfill()
        }, noErr)
        defer {
            MIDIEndpointDispose(source)
            MIDIEndpointDispose(destination)
            MIDIClientDispose(client)
        }
        let result = try result(of: """
            ins: query midi:// 'devices-in outs: query midi:// 'devices-out
            p: open [scheme: 'midi device-in: index? find ins "JEBOL test source" \
            device-out: index? find outs "JEBOL test destination"]
            write p #{903C40}
            got: #{} until [wait 0.05 append got read p 3 <= length? got]
            close p
            got
            """, alsoAwaiting: [played])
        XCTAssertEqual(heard, [0x90, 0x3C, 0x40])
        XCTAssertEqual(result, "#{803C00}")
    }

    private static func send(_ octets: [UInt8], from source: MIDIEndpointRef) {
        let size = MemoryLayout<MIDIPacketList>.size + octets.count
        let buffer = UnsafeMutableRawPointer.allocate(byteCount: size, alignment: MemoryLayout<MIDIPacketList>.alignment)
        defer { buffer.deallocate() }
        let list = buffer.bindMemory(to: MIDIPacketList.self, capacity: 1)
        MIDIPacketListAdd(list, size, MIDIPacketListInit(list), 0, octets.count, octets)
        MIDIReceived(source, list)
    }

    @MainActor
    private func result(of source: String, alsoAwaiting others: [XCTestExpectation]) throws -> String {
        let runtime = NativeRuntime.shared
        let finished = expectation(description: "the script finishes")
        var run: UInt64 = 0
        var result = ""
        let token = runtime.observe { message in
            guard message.runID == run else { return }
            if message.kind == JEBOL_BRIDGE_RESULT || message.kind == JEBOL_BRIDGE_ERROR { result = message.text }
            if message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        run = try runtime.submit(source)
        wait(for: others + [finished], timeout: 20)
        return result
    }
}
