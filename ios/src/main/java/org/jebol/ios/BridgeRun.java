package org.jebol.ios;

import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.OneSurfaceScreen;
import org.jebol.application.ScriptOutcome;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

final class BridgeRun {

    private static final Duration HEADLESS_TIME_LIMIT = Duration.ofSeconds(25);

    private BridgeRun() {
    }

    static void run(HostPorts host) {
        Path root = Path.of(NativeBridge.root());
        Optional<CarriedFolder> carried = CarriedFolder.given();
        BridgeFirings firings = new BridgeFirings(root,
                (heard, background) -> startHeadless(host, root, carried, heard, background));
        NativeBridge.ready();
        for (int length; (length = NativeBridge.nextLength()) != -1;) {
            if (length == -2) {
                NativeInterruptions.collectIfRequested();
            } else if (length == NativeBridge.FIRINGS_ARRIVED) {
                firings.hear();
            } else {
                runNext(host, root, carried, firings, length);
            }
        }
    }

    static Bounds bounds() {
        return Bounds.forApp()
                .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY).grant(HostService.CLOCK)
                .grant(HostService.WINDOWS).grant(HostService.NAVIGATION).grant(HostService.NETWORK)
                .grant(HostService.CERTIFICATES).grant(HostService.SCHEDULED_JOB).grant(HostService.ALARM)
                .grant(HostService.FOREGROUND_SERVICE).grant(HostService.CLIPBOARD)
                .grant(HostService.NOTIFICATIONS).grant(HostService.LOCATION).grant(HostService.LOCATION_ALWAYS)
                .grant(HostService.CAMERA).grant(HostService.MIDI);
    }

    private static HeadlessRun startHeadless(HostPorts host, Path root, Optional<CarriedFolder> carried,
            BridgeFirings firings, BackgroundPort background) {
        RunResources resources = new RunResources(host, root, carried, firings);
        Interpreter interpreter = Interpreter.createOn(resources.attachTo(host, background), System.out::print,
                bounds().withTimeLimit(HEADLESS_TIME_LIMIT));
        carried.ifPresent(app -> interpreter.declareApp(app.declared()));
        resources.pause().whenEscaping(interpreter::escape);
        return new HeadlessRun(resources, interpreter);
    }

    private static void runNext(HostPorts host, Path root, Optional<CarriedFolder> carried, BridgeFirings firings,
            int length) {
        String conclusion = "FAILED";
        firings.registerRunningApp();
        try (RunResources resources = new RunResources(host, root, carried, firings)) {
            try {
                String resumePlace = NativeBridge.resumePlace();
                String source = NativeBridge.source(length);
                OneSurfaceScreen screen = BridgeViewer.showOn(host.carriedFiles(), resumePlace);
                HostPorts ports = resources.attachTo(host, firings.background()).withScreen(screen);
                Optional<RunDebugger> debugger = RunDebugger.forThisRun(carried, resources.pause());
                Bounds bounds = debugger.map(watching -> bounds().add(watching.breakpointWord())).orElseGet(BridgeRun::bounds);
                OutputPort printing = debugger.isPresent() ? debugger.get()::print : NativeBridge::print;
                try (Interpreter interpreter = Interpreter.createOn(ports, printing, bounds)) {
                    carried.ifPresent(app -> interpreter.declareApp(app.declared()));
                    resources.pause().whenEscaping(interpreter::escape);
                    ScriptOutcome outcome = debugger.isPresent()
                            ? debugger.get().run(interpreter, source)
                            : interpreter.run(source);
                    conclusion = outcome.conclusion().name();
                    NativeBridge.result(interpreter.display(outcome));
                }
            } catch (Throwable failure) {
                conclusion = NativeBridge.shouldStop() ? "CANCELLED" : "FAILED";
                NativeBridge.error(failure.getClass().getName() + ": " + failure.getMessage());
            }
        } finally {
            firings.unregisterRunningApp();
            NativeBridge.finish(conclusion);
        }
    }
}
