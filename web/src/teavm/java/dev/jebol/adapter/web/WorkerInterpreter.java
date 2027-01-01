package dev.jebol.adapter.web;

import org.teavm.jso.JSExport;

import java.util.List;
import java.util.function.Predicate;

public class WorkerInterpreter {

    private static WorkerSession session;

    public static void main(String[] args) {
        BrowserZone.becomeDefault();
        List<String> given = List.of(args);
        session = new WorkerSession(
                SiteExtensions.fromArguments(given.stream().filter(Predicate.not(PageDebugger::isForDebugger)).toList()),
                PageDebugger.fromArguments(given));
        session.serve();
    }

    @JSExport
    public static void runScript(String source) {
        session.handOver(source);
    }

    @JSExport
    public static void runApp(String source, String name, String colour, String look) {
        session.handOverApp(source, name, colour, look);
    }

    @JSExport
    public static void hearEditor(String message) {
        session.hearEditor(message);
    }

    @JSExport
    public static void runFiring(String kind, String name, String script) {
        session.runFiring(kind, name, script);
    }
}
