package org.jebol.debug.dap;

import java.io.IOException;
import java.util.Optional;

public final class LineToApp implements EditorsLine, AutoCloseable {

    static final Message MAY_BEGIN = Message.empty().with("type", "request").with("command", "mayBegin");

    private final ConnectedEditors.Line connection;
    private final MessageStream messages;
    private final RunElsewhere run;

    private LineToApp(ConnectedEditors.Line connection, RunElsewhere run) throws IOException {
        this.connection = connection;
        this.messages = new MessageStream(connection.arriving(), connection.leaving());
        this.run = run;
    }

    public static LineToApp open(ConnectedEditors.Line connection, RunElsewhere run) throws IOException {
        LineToApp line = new LineToApp(connection, run);
        run.connected(line);
        line.send(MAY_BEGIN.write());
        Thread hearing = new Thread(line::hearApp, "jebol-debugged-app");
        hearing.setDaemon(true);
        hearing.start();
        return line;
    }

    @Override
    public void send(String message) {
        messages.send(message);
    }

    private void hearApp() {
        try (connection) {
            for (Optional<Message> next = messages.read(); next.isPresent(); next = messages.read()) {
                run.hear(this, next.get());
            }
        } catch (IOException theAppHasGone) {
        } finally {
            run.closed(this);
        }
    }

    @Override
    public void close() throws IOException {
        connection.close();
    }
}
