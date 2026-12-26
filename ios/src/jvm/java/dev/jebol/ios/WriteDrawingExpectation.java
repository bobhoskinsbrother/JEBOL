package dev.jebol.ios;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.adapter.host.DrawingJson;
import dev.jebol.adapter.host.PropertiesMachine;
import dev.jebol.adapter.host.WakeablePause;
import dev.jebol.application.DefaultFont;
import dev.jebol.application.Interpreter;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class WriteDrawingExpectation {

    static final int WIDE = 320;
    static final int HIGH = 240;

    private WriteDrawingExpectation() {
    }

    public static void main(String[] arguments) throws IOException {
        byte[] script = Files.readAllBytes(Path.of(arguments[0]));
        String painted = paint(new String(script, StandardCharsets.UTF_8));
        Files.createDirectories(Path.of(arguments[1]).getParent());
        Files.writeString(Path.of(arguments[1]),
                asArray("jebol_drawing_script", script)
                        + asArray("jebol_drawing_expected", painted.getBytes(StandardCharsets.UTF_8))
                        + "static const int jebol_drawing_wide = " + WIDE + ";\n"
                        + "static const int jebol_drawing_high = " + HIGH + ";\n");
    }

    private static String paint(String script) {
        RecordingViewer viewer = new RecordingViewer();
        OneSurfaceScreen screen = OneSurfaceScreen.showTo(viewer, new WindowHistory(), new ClasspathFiles());
        screen.measure(WIDE, HIGH);
        HostPorts ports = HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new PropertiesMachine())
                .withDigests(new JvmDigests())
                .withPause(new WakeablePause())
                .withScreen(screen);
        Interpreter interpreter = Interpreter.createOn(ports, ignored -> { }, BridgeRun.bounds());
        String conclusion = interpreter.display(interpreter.run(script));
        if (viewer.paintings.isEmpty()) {
            throw new IllegalStateException("the drawing painted nothing on the JVM: " + conclusion);
        }
        return DrawingJson.write(viewer.paintings.getLast(), WIDE, HIGH);
    }

    private static String asArray(String name, byte[] bytes) {
        StringBuilder written = new StringBuilder("static const unsigned char " + name + "[] = {");
        for (int at = 0; at < bytes.length; at++) {
            written.append(at % 24 == 0 ? "\n    " : " ").append(bytes[at] & 0xFF).append(',');
        }
        return written.append("\n};\n").toString();
    }

    private static final class RecordingViewer implements OneSurfaceScreen.Viewer {

        private final List<List<DrawingCommand>> paintings = new ArrayList<>();

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public void paint(List<DrawingCommand> painting) {
            paintings.add(painting);
        }

        @Override
        public TextMeasurement textMeasurement(DefaultFont carried) {
            return carried.measurement();
        }
    }
}
