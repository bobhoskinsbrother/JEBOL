package dev.jebol.debug.dap;

import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.PlatformUnderTest;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.SourceFiles;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

final class APage implements EditorsLine {

    private final BlockingQueue<String> printed = new LinkedBlockingQueue<>();
    private final BlockingQueue<Runnable> work = new LinkedBlockingQueue<>();
    private final RunElsewhere elsewhere;
    private final SessionsInApp sessions;
    private final Interpreter interpreter = Interpreter.createOn(PlatformUnderTest.current().ports(),
            this::print, Bounds.standard().withoutTimeLimit());
    private final Thread hearing = new Thread(this::hear);
    private final Thread running;
    private final int start;

    APage(RunElsewhere elsewhere, SourceFiles files, String file) {
        this.elsewhere = elsewhere;
        this.start = elsewhere.newestStart();
        Debugger debugger = new Debugger(files);
        this.sessions = new SessionsInApp(said -> elsewhere.hear(this, said), debugger, files,
                () -> printed.add("told to end"));
        String script = files.read(file).orElseThrow();
        this.running = new Thread(() -> {
            debugger.watch(interpreter);
            sessions.tellRunEnded(interpreter.runScript(script, file));
            printed.add("over");
        });
        hearing.start();
    }

    private void print(String text) {
        printed.add(text);
        sessions.tellRunPrinted(text);
    }

    private void hear() {
        try {
            while (true) {
                work.take().run();
            }
        } catch (InterruptedException closed) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void send(String message) {
        work.add(() -> sessions.take(message));
    }

    APage open() {
        elsewhere.opened(this, start);
        work.add(running::start);
        return this;
    }

    void loseLine() {
        send(Message.empty().with("type", "request").with("seq", 0).with("command", "disconnect").write());
    }

    void vanish() {
        elsewhere.closed(this);
        close();
    }

    void crash() {
        elsewhere.lost(this);
        close();
    }

    void close() {
        hearing.interrupt();
        interpreter.close();
    }

    String nextPrinted() throws InterruptedException {
        String next = printed.take().strip();
        return next.isEmpty() ? nextPrinted() : next;
    }
}
