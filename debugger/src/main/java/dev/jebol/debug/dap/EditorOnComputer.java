package dev.jebol.debug.dap;

import dev.jebol.application.ScriptOutcome;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.SourceFiles;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class EditorOnComputer implements AutoCloseable {

    private final Debugger debugger;
    private final SourceFiles files;
    private final Runnable endApp;
    private final Consumer<String> say;
    private final CountDownLatch mayBegin = new CountDownLatch(1);
    private Optional<Connection> current = Optional.empty();
    private volatile Run run = new Run(OptionalInt.empty(), Optional.empty());

    public EditorOnComputer(Debugger debugger, SourceFiles files, Runnable endApp, Consumer<String> say) {
        this.debugger = debugger;
        this.files = files;
        this.endApp = endApp;
        this.say = say;
    }

    public void accept(ConnectedEditors.Line line) {
        close();
        try {
            begin(new Connection(line));
        } catch (IOException lost) {
            tellLost(lost);
        }
    }

    private void begin(Connection connection) {
        Run underway = replaceConnection(connection);
        underway.start().ifPresent(connection.sessions::tellRunBegan);
        underway.outcome().ifPresent(connection.sessions::tellRunEnded);
        connection.serving.setDaemon(true);
        connection.serving.start();
    }

    private synchronized Run replaceConnection(Connection connection) {
        current = Optional.of(connection);
        return run;
    }

    private record Run(OptionalInt start, Optional<ScriptOutcome> outcome) {
    }

    private synchronized Optional<SessionsInApp> become(Run changed) {
        run = changed;
        return sessions();
    }

    private synchronized Optional<SessionsInApp> sessions() {
        return current.map(connection -> connection.sessions);
    }

    private void tellLost(IOException lost) {
        say.accept("The debugger's connection was closed: " + lost.getMessage());
    }

    public void awaitSetUp(Duration longest) {
        try {
            mayBegin.await(longest.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    public void runBegan(int start) {
        become(new Run(OptionalInt.of(start), Optional.empty())).ifPresent(sessions -> sessions.tellRunBegan(start));
    }

    public void runPrinted(String text) {
        sessions().ifPresent(sessions -> sessions.tellRunPrinted(text));
    }

    public void runEnded(ScriptOutcome outcome) {
        become(new Run(run.start(), Optional.of(outcome))).ifPresent(sessions -> sessions.tellRunEnded(outcome));
    }

    private synchronized Optional<Connection> letGo() {
        Optional<Connection> letGo = current;
        current = Optional.empty();
        return letGo;
    }

    @Override
    public void close() {
        letGo().ifPresent(Connection::end);
    }

    private final class Connection {

        private final ConnectedEditors.Line line;
        private final MessageStream messages;
        private final SessionsInApp sessions;
        private final Thread serving = new Thread(this::serve, "jebol-debugged-from-computer");

        private Connection(ConnectedEditors.Line line) throws IOException {
            this.line = line;
            this.messages = new MessageStream(line.arriving(), line.leaving());
            this.sessions = new SessionsInApp(messages, debugger, files, endApp);
        }

        private void serve() {
            try (line) {
                for (Optional<Message> next = messages.read(); next.isPresent(); next = messages.read()) {
                    take(next.get());
                }
            } catch (IOException theComputerHasGone) {
            } finally {
                sessions.end();
            }
        }

        private void take(Message message) {
            if (message.text("command").equals(LineToApp.MAY_BEGIN.text("command"))) {
                mayBegin.countDown();
                return;
            }
            sessions.take(message);
        }

        private void end() {
            try {
                line.close();
                serving.join();
            } catch (IOException unclosed) {
                tellLost(unclosed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
