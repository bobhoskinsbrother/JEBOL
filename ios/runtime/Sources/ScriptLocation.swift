import CoreLocation
import Foundation
import OSLog
@_implementationOnly import JebolEngine

struct LocationAsked: Equatable {
    let fine: Bool
    let always: Bool

    init?(precision: String, use: String) {
        guard ["fine", "coarse"].contains(precision), ["always", "in-use"].contains(use) else { return nil }
        fine = precision == "fine"
        always = use == "always"
    }
}

final class ScriptLocation {
    static let shared = ScriptLocation()
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "location")

    private var reading: Set<LocationSession> = []
    private var watching: [Int: LocationSession] = [:]

    static func spell(_ location: CLLocation, fine: Bool) -> String {
        let altitude = location.verticalAccuracy < 0 ? "none" : "\(location.altitude)"
        let time = Int64((location.timestamp.timeIntervalSince1970 * 1000).rounded())
        return "\(location.coordinate.latitude) \(location.coordinate.longitude) "
            + "\(max(location.horizontalAccuracy, 0)) \(altitude) \(time) \(fine ? "fine" : "coarse")"
    }

    func install() {
        _ = NativeRuntime.shared.observe { message in
            if message.kind == JEBOL_BRIDGE_FINISHED { self.stopEveryWatch() }
        }
    }

    func read(_ question: String, reply: @escaping (HostAnswer) -> Void) {
        let lines = question.components(separatedBy: "\n")
        guard lines.count == 3, let asked = LocationAsked(precision: lines[0], use: lines[1]),
              let timeout = Int(lines[2]) else {
            return reply(.refused("a request for a position needs its precision, use and timeout"))
        }
        let session = LocationSession(asked: asked)
        reading.insert(session)
        var answered = false
        let finish: (HostAnswer) -> Void = { answer in
            guard !answered else { return }
            answered = true
            session.stop()
            self.reading.remove(session)
            reply(answer)
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(timeout)) { finish(.timedOut) }
        session.start(once: true, moved: { finish(.given(Self.spell($0, fine: session.isFine))) }, lost: finish)
    }

    func watch(_ question: String, reply: @escaping (HostAnswer) -> Void) {
        let lines = question.components(separatedBy: "\n")
        guard lines.count == 3, let number = Int(lines[0]),
              let asked = LocationAsked(precision: lines[1], use: lines[2]) else {
            return reply(.refused("a watch needs its number, precision and use"))
        }
        let session = LocationSession(asked: asked)
        watching[number] = session
        var started = false
        session.start(once: false, moved: { location in
            if !started { started = true; reply(.given("")) }
            self.fire(JEBOL_FIRING_LOCATION_MOVED, "\(number) " + Self.spell(location, fine: session.isFine))
        }, lost: { answer in
            self.watching.removeValue(forKey: number)
            session.stop()
            guard started else { return reply(answer) }
            if case .refused(let reason) = answer { self.fire(JEBOL_FIRING_LOCATION_LOST, "\(number) \(reason)") }
            else { self.fire(JEBOL_FIRING_LOCATION_LOST, "\(number) the user took location away") }
        }, authorised: {
            if !started { started = true; reply(.given("")) }
        })
    }

    func stop(_ question: String) {
        guard let number = Int(question) else { return }
        watching.removeValue(forKey: number)?.stop()
    }

    private func stopEveryWatch() {
        watching.values.forEach { $0.stop() }
        watching = [:]
    }

    private func fire(_ kind: jebol_firing_kind, _ text: String) {
        if !NativeRuntime.shared.fire(kind, name: text) {
            Self.log.error("the runtime refused a location firing")
        }
    }
}

final class LocationSession: NSObject, CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    private let asked: LocationAsked
    private var once = true
    private var moved: (CLLocation) -> Void = { _ in }
    private var lost: (HostAnswer) -> Void = { _ in }
    private var authorised: () -> Void = { }
    private var running = false

    private let declared: [String: Any]

    init(asked: LocationAsked, declared: [String: Any] = Bundle.main.infoDictionary ?? [:]) {
        self.asked = asked
        self.declared = declared
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = asked.fine ? kCLLocationAccuracyBest : kCLLocationAccuracyReduced
    }

    var isFine: Bool { asked.fine && manager.accuracyAuthorization == .fullAccuracy }

    static func undeclaredUse(_ asked: LocationAsked, in declared: [String: Any]) -> String? {
        guard declared["NSLocationWhenInUseUsageDescription"] is String else {
            return "the app does not declare location, so iOS would not ask for it"
        }
        let modes = declared["UIBackgroundModes"] as? [String] ?? []
        if asked.always && (!(declared["NSLocationAlwaysAndWhenInUseUsageDescription"] is String)
                            || !modes.contains("location")) {
            return "the app does not declare location always, so iOS gives it no location in the background"
        }
        return nil
    }

    func start(once: Bool, moved: @escaping (CLLocation) -> Void, lost: @escaping (HostAnswer) -> Void,
               authorised: @escaping () -> Void = { }) {
        self.once = once
        self.moved = moved
        self.lost = lost
        self.authorised = authorised
        if let undeclared = Self.undeclaredUse(asked, in: declared) {
            return lost(.refused(undeclared))
        }
        guard CLLocationManager.locationServicesEnabled() else { return lost(.refused("location is off")) }
        switch manager.authorizationStatus {
        case .notDetermined:
            if asked.always { manager.requestAlwaysAuthorization() } else { manager.requestWhenInUseAuthorization() }
        default:
            begin()
        }
    }

    func stop() {
        running = false
        manager.stopUpdatingLocation()
        manager.stopMonitoringSignificantLocationChanges()
        manager.delegate = nil
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        if manager.authorizationStatus != .notDetermined { begin() }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard running, let newest = locations.last else { return }
        moved(newest)
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        guard running else { return }
        if let failure = error as? CLError, failure.code == .locationUnknown { return }
        if let failure = error as? CLError, failure.code == .denied { return lost(.nothing) }
        lost(.refused(error.localizedDescription))
    }

    private func begin() {
        guard !running else { return }
        switch manager.authorizationStatus {
        case .denied, .restricted:
            return lost(.nothing)
        case .authorizedWhenInUse where asked.always:
            return lost(.nothing)
        case .notDetermined:
            return
        default:
            break
        }
        running = true
        if once {
            manager.requestLocation()
            return
        }
        authorised()
        if asked.always {
            manager.allowsBackgroundLocationUpdates = true
            manager.showsBackgroundLocationIndicator = true
        }
        if asked.always && !asked.fine {
            manager.startMonitoringSignificantLocationChanges()
        } else {
            manager.startUpdatingLocation()
        }
    }
}
