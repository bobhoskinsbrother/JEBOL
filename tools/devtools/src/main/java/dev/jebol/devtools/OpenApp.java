package dev.jebol.devtools;

import dev.jebol.debug.dap.Message;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public record OpenApp(int port, long process, String place, String address) {

    private static final String NOTE = "build/jebol/run/open.json";

    public static Path noteIn(Path app) {
        return app.resolve(NOTE);
    }

    public static Optional<OpenApp> findIn(Path app) {
        Path note = noteIn(app);
        try {
            return Files.isRegularFile(note)
                    ? read(Message.read(Files.readString(note))).filter(OpenApp::isRunning)
                    : Optional.empty();
        } catch (IOException | IllegalArgumentException unread) {
            return Optional.empty();
        }
    }

    private static Optional<OpenApp> read(Message noted) {
        return noted.number("port").isEmpty() || noted.number("process").isEmpty()
                ? Optional.empty()
                : Optional.of(new OpenApp(noted.number("port").getAsInt(), noted.number("process").getAsInt(),
                        noted.text("place").orElse(""), noted.text("address").orElse("")));
    }

    private boolean isRunning() {
        return ProcessHandle.of(process).filter(ProcessHandle::isAlive).isPresent();
    }
}
