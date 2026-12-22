package org.jebol.adapter.web;

import org.teavm.jso.JSExport;

import java.util.List;

public class WorkerInterpreter {

    private static WorkerSession session;

    public static void main(String[] args) {
        session = new WorkerSession(SiteExtensions.fromArguments(List.of(args)));
        session.serve();
    }

    @JSExport
    public static void runScript(String source) {
        session.handOver(source);
    }

    @JSExport
    public static void runApp(String source, String colour, String look) {
        session.handOverApp(source, colour, look);
    }

    @JSExport
    public static void runFiring(String kind, String name, String script) {
        session.runFiring(kind, name, script);
    }
}
