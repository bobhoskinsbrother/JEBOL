import AppKit
import ApplicationServices
import Foundation

let arguments = CommandLine.arguments
let processName = arguments[1]
let wanted = arguments[2]
let exactly = arguments[3] == "exactly"
let patience = Double(arguments[4])!
let changes = ["AXWindowCreated", "AXCreated", "AXLayoutChanged", "AXValueChanged", "AXTitleChanged",
               "AXUIElementDestroyed"]

func copy(_ element: AXUIElement, _ attribute: String) -> CFTypeRef? {
    var value: CFTypeRef?
    return AXUIElementCopyAttributeValue(element, attribute as CFString, &value) == .success ? value : nil
}

func text(_ element: AXUIElement, _ attribute: String) -> String? {
    guard let value = copy(element, attribute), CFGetTypeID(value) == CFStringGetTypeID() else { return nil }
    let read = value as! String
    return read.isEmpty ? nil : read
}

func actionNames(_ element: AXUIElement) -> [String] {
    var names: CFArray?
    guard AXUIElementCopyActionNames(element, &names) == .success, let found = names as? [String] else { return [] }
    return found
}

func isNamed(_ action: String) -> Bool {
    return action == wanted || action.hasPrefix("Name:" + wanted + "\n")
}

func pressWithin(_ element: AXUIElement, _ above: [AXUIElement], _ seen: inout [String]) -> String? {
    let said = ["AXTitle", "AXDescription", "AXValue"].compactMap { text(element, $0) }
    let actions = actionNames(element)
    let label = said.joined(separator: " ")
    let identifier = text(element, "AXIdentifier").map { " #" + $0 } ?? ""
    seen.append((actions.isEmpty ? label : label + " " + actions.joined(separator: ",")) + identifier)
    for action in actions where isNamed(action) {
        if AXUIElementPerformAction(element, action as CFString) == .success {
            return action
        }
    }
    if exactly ? said.contains(wanted) : label.contains(wanted) {
        for candidate in ([element] + above.reversed()) {
            if AXUIElementPerformAction(candidate, kAXPressAction as CFString) == .success {
                return label
            }
        }
    }
    var children = (copy(element, "AXChildren") as? [AXUIElement]) ?? []
    if let extras = copy(element, "AXExtrasMenuBar"), CFGetTypeID(extras) == AXUIElementGetTypeID() {
        children.append(extras as! AXUIElement)
    }
    for child in children {
        if let pressed = pressWithin(child, above + [element], &seen) {
            return pressed
        }
    }
    return nil
}

guard AXIsProcessTrusted() else {
    print("untrusted")
    exit(4)
}
guard let running = NSWorkspace.shared.runningApplications.first(where: {
    $0.executableURL?.lastPathComponent == processName
}) else {
    print(processName + " is not running")
    exit(5)
}
let application = AXUIElementCreateApplication(running.processIdentifier)
var observer: AXObserver?
AXObserverCreate(running.processIdentifier, { _, _, _, _ in }, &observer)
for change in changes {
    AXObserverAddNotification(observer!, application, change as CFString, nil)
}
CFRunLoopAddSource(CFRunLoopGetCurrent(), AXObserverGetRunLoopSource(observer!), .defaultMode)
FileManager.default.createFile(atPath: "watching", contents: nil)
if arguments[5] == "when-told" {
    let folder = open(".", O_EVTONLY)
    let told = DispatchSource.makeFileSystemObjectSource(fileDescriptor: folder, eventMask: [.write, .delete],
                                                         queue: .main)
    told.setEventHandler {
        if told.data.contains(.delete) {
            exit(6)
        }
        if FileManager.default.fileExists(atPath: "go") {
            CFRunLoopStop(CFRunLoopGetMain())
        }
    }
    told.resume()
    if !FileManager.default.fileExists(atPath: "go") {
        CFRunLoopRun()
    }
    told.cancel()
}
let giveUpAt = Date().addingTimeInterval(patience)
var seen: [String] = []
while true {
    seen = []
    if let pressed = pressWithin(application, [], &seen) {
        print("pressed " + pressed)
        exit(0)
    }
    let left = giveUpAt.timeIntervalSinceNow
    if left <= 0 {
        break
    }
    CFRunLoopRunInMode(.defaultMode, left, true)
}
print("absent: " + seen.joined(separator: " | "))
exit(3)
