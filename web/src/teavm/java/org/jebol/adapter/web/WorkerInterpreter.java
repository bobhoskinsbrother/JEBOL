package org.jebol.adapter.web;

import org.teavm.jso.JSExport;

public class WorkerInterpreter {

    private static WorkerSession session;

    public static void main(String[] args) {
        session = new WorkerSession();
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
