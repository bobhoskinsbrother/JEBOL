package org.jebol.debug.dap;

import org.jebol.debug.Debugger;
import org.jebol.debug.SourceFiles;
import org.jebol.domain.value.Lists;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public final class ConnectedEditors implements AutoCloseable {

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

        default void forgetFollower(RunFollower follower) {
        }

        default boolean endsWithItsEditors() {
            return false;
        }
    }

    private final Debugger debugger;
    private final SourceFiles files;
    private final Optional<RunElsewhere> elsewhere;
    private final RunningApp app;
    private final Consumer<String> say;
    private final List<Connection> connected = new ArrayList<>();
    private boolean isClosed;

    public ConnectedEditors(Debugger debugger, SourceFiles files, RunningApp app, Consumer<String> say) {
        this(debugger, files, Optional.empty(), app, say);
    }

    public ConnectedEditors(Debugger debugger, SourceFiles files, RunElsewhere elsewhere, RunningApp app,
                            Consumer<String> say) {
        this(debugger, files, Optional.of(elsewhere), app, say);
    }

    private ConnectedEditors(Debugger debugger, SourceFiles files, Optional<RunElsewhere> elsewhere, RunningApp app,
                             Consumer<String> say) {
        this.elsewhere = elsewhere;
        this.debugger = debugger;
        this.files = files;
        this.app = app;
        this.say = say;
    }

    public void accept(Line line) {
        try {
            begin(new Connection(line));
        } catch (IOException lost) {
            tellLost(lost);
        }
    }

    private void tellLost(IOException lost) {
        say.accept("The debugger's connection was closed: " + lost.getMessage());
    }

    private synchronized void begin(Connection connection) throws IOException {
        if (isClosed) {
            connection.line.close();
            return;
        }
        connected.add(connection);
        connection.serving.start();
    }

    private synchronized boolean leavesNobody(Connection leaving) {
        connected.remove(leaving);
        return connected.isEmpty();
    }

    private synchronized List<Connection> listOthersThan(Connection asking) {
        return connected.stream().filter(each -> each != asking).collect(Lists.snapshot());
    }

    @Override
    public synchronized void close() {
        isClosed = true;
        connected.forEach(connection -> connection.session.tellOver());
    }

    private final class Connection implements DebuggedApp {

        private final Line line;
        private final MessageStream messages;
        private final DapSession session;
        private final Thread serving = new Thread(this::serve, "jebol-debugged-by-editor");

        private Connection(Line line) throws IOException {
            this.line = line;
            messages = new MessageStream(line.arriving(), line.leaving());
            session = new DapSession(messages, debugger, files, this, elsewhere, Optional.empty());
            serving.setDaemon(true);
        }

        private void serve() {
            try (line) {
                session.serve(messages);
            } catch (IOException lost) {
                tellLost(lost);
            } finally {
                if (leavesNobody(this) && app.endsWithItsEditors()) {
                    app.end();
                }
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
        public void forgetFollower(RunFollower follower) {
            app.forgetFollower(follower);
        }

        @Override
        public void tellOthers(String by, String text) {
            listOthersThan(this).forEach(other -> other.session.tellOfWork(by, text));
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
            return false;
        }
    }
}
