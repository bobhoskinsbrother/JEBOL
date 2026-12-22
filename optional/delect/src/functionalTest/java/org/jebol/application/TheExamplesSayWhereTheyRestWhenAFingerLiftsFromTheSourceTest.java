package org.jebol.application;

import org.jebol.adapter.host.ClasspathFiles;
import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.PointerFlag;
import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.host.TouchTarget;
import org.jebol.domain.host.WindowHistory;
import org.jebol.domain.render.DrawingCommand;
import org.jebol.domain.render.TextMeasurement;
import org.jebol.domain.value.PairValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TheExamplesSayWhereTheyRestWhenAFingerLiftsFromTheSourceTest {

    private static final int PHONE_WIDE = 384;
    private static final int PHONE_HIGH = 800;
    private static final int MARGIN = 6;
    private static final String EXAMPLE = "examples/r3-gui";
    private static final List<String> EXAMPLE_FILES = List.of("main.reb", "sliders.r", "survey.r");

    private static final class SomebodyLooking implements OneSurfaceScreen.Viewer {

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public TextMeasurement textMeasurement(DefaultFont carried) {
            return carried.measurement();
        }

        @Override
        public void paint(List<DrawingCommand> painting) {
        }

        @Override
        public TouchTarget touchTarget() {
            return TouchTarget.LAYOUT;
        }
    }

    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(new SomebodyLooking(), new WindowHistory(), new ClasspathFiles());

    private final class FingerOnceOpen implements OutputPort {

        private final ScreenEventType press;
        private final ScreenEventType lift;
        private final StringBuilder unfinished = new StringBuilder();
        private final List<String> lines = new ArrayList<>();
        private Interpreter interpreter;

        private FingerOnceOpen(ScreenEventType press, ScreenEventType lift) {
            this.press = press;
            this.lift = lift;
        }

        @Override
        public void write(String text) {
            unfinished.append(text);
            for (int end = unfinished.indexOf("\n"); end >= 0; end = unfinished.indexOf("\n")) {
                take(unfinished.substring(0, end));
                unfinished.delete(0, end + 1);
            }
        }

        private void take(String line) {
            lines.add(line);
            if (line.equals("open")) {
                dragUpTheMargin();
            }
            if (line.equals("lifted")) {
                interpreter.cancel();
            }
        }

        private void dragUpTheMargin() {
            touch(press, PHONE_HIGH / 2);
            for (int down = PHONE_HIGH / 2 - 60; down >= 60; down -= 60) {
                touch(ScreenEventType.MOVE, down);
            }
            touch(lift, 60);
        }

        private void touch(ScreenEventType kind, int down) {
            screen.report(kind, new ScreenEventDetail.Pointer(MARGIN, down, Set.of(PointerFlag.TOUCH)));
        }
    }

    enum Finger {
        DRAGGING(ScreenEventType.DOWN, ScreenEventType.UP),
        HELD_BEFORE_DRAGGING(ScreenEventType.ALT_DOWN, ScreenEventType.ALT_UP);

        private final ScreenEventType press;
        private final ScreenEventType lift;

        Finger(ScreenEventType press, ScreenEventType lift) {
            this.press = press;
            this.lift = lift;
        }
    }

    private static void copyCarriedExample(Path root) throws IOException {
        Path folder = Files.createDirectories(root.resolve(EXAMPLE));
        for (String file : EXAMPLE_FILES) {
            String carried = "/" + EXAMPLE + "/" + file;
            try (InputStream source = TheExamplesSayWhereTheyRestWhenAFingerLiftsFromTheSourceTest.class
                    .getResourceAsStream(carried)) {
                Files.copy(Objects.requireNonNull(source, carried), folder.resolve(file));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Finger.class)
    @DisplayName("once the finger lifts, the places printed are where the faces came to rest, and then lifted")
    void theFacesPlacesAreSaidOnceTheFingerLifts(Finger finger, @TempDir Path root) throws IOException {
        copyCarriedExample(root);
        FingerOnceOpen operator = new FingerOnceOpen(finger.press, finger.lift);
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withScreen(screen)
                        .withFiles(FileSystemPort.rootFileSystem(root)),
                operator,
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY)
                        .withTimeLimit(Duration.ofSeconds(30)));
        operator.interpreter = interpreter;
        screen.measure(PHONE_WIDE, PHONE_HIGH);

        interpreter.run("""
                change-dir %examples/r3-gui/
                do %main.reb""");

        assertThat(operator.lines).contains("lifted");
        List<String> beforeTheLift = operator.lines.subList(0, operator.lines.indexOf("lifted"));
        PairValue rest = (PairValue) interpreter.run("middle-on-screen the-field").value();
        String last = beforeTheLift.stream().filter(line -> line.startsWith("field-at ")).reduce((a, b) -> b)
                .orElseThrow();
        String first = beforeTheLift.stream().filter(line -> line.startsWith("field-at ")).findFirst().orElseThrow();
        assertThat(last).isNotEqualTo(first);
        assertThat(Double.parseDouble(last.substring(last.indexOf('x') + 1))).isEqualTo(rest.y());
    }
}
