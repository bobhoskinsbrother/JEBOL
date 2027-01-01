package dev.jebol.dev;

import dev.jebol.adapter.cli.AppRunner;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.dap.DapSession;
import dev.jebol.debug.dap.DapSession.Printed;
import dev.jebol.debug.dap.DebuggedApp;
import dev.jebol.debug.dap.Launch;
import dev.jebol.debug.dap.MessageStream;
import dev.jebol.debug.dap.PrintedText;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class LaunchedApp implements DebuggedApp, AutoCloseable {

    private record Prepared(DevCommand command, DevServer server, AppRunner runner, DevSession runs) {
    }

    private final Debugger debugger;
    private final MessageStream messages;
    private final DapSession session;
    private final PrintStream out;
    private final PrintStream errors;
    private volatile Optional<Prepared> prepared = Optional.empty();

    LaunchedApp(InputStream arriving, OutputStream leaving) {
        FilesOnThisMachine files = new FilesOnThisMachine(this::findServed);
        debugger = new Debugger(files);
        messages = new MessageStream(arriving, leaving);
        session = new DapSession(messages, debugger, files, this);
        out = PrintedText.showTo(text -> session.print(Printed.BY_SCRIPT, text));
        errors = PrintedText.showTo(text -> session.print(Printed.AS_ERROR, text));
    }

    void serveEditor() throws IOException {
        session.serve(messages);
    }

    PrintStream out() {
        return out;
    }

    private Optional<Path> findServed(String url) {
        return prepared.flatMap(app -> app.server().findFile(url, app.command().folder()));
    }

    @Override
    public void launch(Launch asked) {
        Path folder = Path.of(asked.folder().orElse("")).toAbsolutePath().normalize();
        if (!Files.isDirectory(folder)) {
            throw new IllegalArgumentException("there is no folder " + folder);
        }
        List<String> written = new ArrayList<>(asked.switches());
        written.add(folder.resolve(asked.program()).toString());
        written.addAll(asked.arguments());
        DevCommand command = DevCommand.readFrom(written);
        if (!command.runsHere() || command.debugPort().isPresent()) {
            throw new IllegalArgumentException("an editor starts only an app that runs on this machine's desktop");
        }
        prepared = Optional.of(prepare(command, folder));
    }

    private Prepared prepare(DevCommand command, Path startedIn) {
        try {
            DevServer server = DevTools.startServer(command);
            AppRunner runner = AppRunner.withoutTerminal(
                    command.forJebol(), server.filesUsedHere(), startedIn, out, errors);
            runner.watchRuns(debugger.breakpointWord(), debugger::watch);
            DevSession runs = DevTools.openSession(command, server, runner,
                    text -> session.print(Printed.BY_JEBOL, text + "\n"), DevSession.WhenAppEnds.END_TOO);
            return new Prepared(command, server, runner, runs);
        } catch (IOException notServed) {
            throw new IllegalArgumentException(notServed.getMessage(), notServed);
        }
    }

    @Override
    public void attach() {
        throw new IllegalArgumentException(
                "nothing is running here yet: use launch, or start the app with " + DevCommand.DEBUG_PORT_SWITCH);
    }

    @Override
    public void begin() {
        prepared.ifPresent(app -> Thread.ofPlatform().daemon().name("jebol-app").start(
                () -> session.tellEnded(new ReportedRun(
                        app.runs()::run, fault -> session.print(Printed.AS_ERROR, fault)).runToEnd())));
    }

    @Override
    public void startAgain() {
        prepared.map(Prepared::runs).ifPresent(DevSession::startAgain);
    }

    @Override
    public void end() {
        prepared.map(Prepared::runs).ifPresent(DevSession::stop);
    }

    @Override
    public boolean endsWithItsEditor() {
        return true;
    }

    @Override
    public void close() throws IOException {
        if (prepared.isPresent()) {
            prepared.get().runner().close();
            prepared.get().server().close();
        }
    }
}
