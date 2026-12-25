package org.jebol.debug.dap;

import org.jebol.debug.Debugger;
import org.jebol.debug.SourceFiles;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Optional;
import java.util.function.Consumer;

public final class OneEditorAtATime implements AutoCloseable {

    public interface Line extends Closeable {

        InputStream arriving() throws IOException;

        OutputStream leaving() throws IOException;
    }

    public interface RunningApp {

        void startAgain();

        void end();

        default void begin() {
        }

        default RunningCopy checkFiles(RunFollower follower) {
            throw new IllegalArgumentException(DebuggedApp.NOT_WATCHED);
        }

        default boolean endsWithItsEditor() {
            return false;
        }
    }

    private final Debugger debugger;
    private final SourceFiles files;
    private final Optional<RunElsewhere> elsewhere;
    private final RunningApp app;
    private final Consumer<String> say;
    private Optional<Connection> current = Optional.empty();
    private boolean isClosed;

    public OneEditorAtATime(Debugger debugger, SourceFiles files, RunningApp app, Consumer<String> say) {
        this(debugger, files, Optional.empty(), app, say);
    }

    public OneEditorAtATime(Debugger debugger, SourceFiles files, RunElsewhere elsewhere, RunningApp app,
                            Consumer<String> say) {
        this(debugger, files, Optional.of(elsewhere), app, say);
    }

    private OneEditorAtATime(Debugger debugger, SourceFiles files, Optional<RunElsewhere> elsewhere, RunningApp app,
                             Consumer<String> say) {
        this.elsewhere = elsewhere;
        this.debugger = debugger;
        this.files = files;
        this.app = app;
        this.say = say;
    }

    public void accept(Line line) throws InterruptedException {
        try {
            Optional<Connection> before = current();
            if (before.isPresent() && !before.get().session.hasLeft()) {
                line.close();
                return;
            }
            if (before.isPresent()) {
                before.get().serving.join();
            }
            begin(new Connection(line));
        } catch (IOException lost) {
            tellLost(lost);
        }
    }

    private void tellLost(IOException lost) {
        say.accept("The debugger's connection was closed: " + lost.getMessage());
    }

    private synchronized Optional<Connection> current() {
        return current;
    }

    private synchronized void begin(Connection connection) throws IOException {
        if (isClosed) {
            connection.line.close();
            return;
        }
        current = Optional.of(connection);
        connection.serving.start();
    }

    private synchronized void forget(Connection connection) {
        if (current.equals(Optional.of(connection))) {
            current = Optional.empty();
        }
    }

    @Override
    public synchronized void close() {
        isClosed = true;
        current.ifPresent(connection -> connection.session.tellOver());
    }

    private final class Connection implements DebuggedApp {

        private final Line line;
        private final MessageStream messages;
        private final DapSession session;
        private final Thread serving = new Thread(this::serve, "jebol-debugged-by-editor");

        private Connection(Line line) throws IOException {
            this.line = line;
            messages = new MessageStream(line.arriving(), line.leaving());
            session = new DapSession(messages, debugger, files, this, elsewhere);
            serving.setDaemon(true);
        }

        private void serve() {
            try (line) {
                session.serve(messages);
            } catch (IOException lost) {
                tellLost(lost);
            } finally {
                forget(this);
            }
        }

        @Override
        public void launch(Launch asked) {
            throw new IllegalArgumentException("the app is running already: use attach");
        }

        @Override
        public void attach() {
        }

        @Override
        public void begin() {
            app.begin();
        }

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return app.checkFiles(follower);
        }

        @Override
        public void startAgain() {
            app.startAgain();
        }

        @Override
        public void end() {
            app.end();
        }

        @Override
        public boolean endsWithItsEditor() {
            return app.endsWithItsEditor();
        }
    }
}
