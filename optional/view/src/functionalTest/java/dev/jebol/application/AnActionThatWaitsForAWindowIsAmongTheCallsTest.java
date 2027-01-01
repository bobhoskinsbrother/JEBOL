package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.eval.watch.PausedRun;
import dev.jebol.domain.eval.watch.RunPoint;
import dev.jebol.domain.eval.watch.RunWatcher;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.value.ErrorValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnActionThatWaitsForAWindowIsAmongTheCallsTest {

    @TempDir
    Path folder;

    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(new AlwaysThere(), new WindowHistory(), new ClasspathFiles());

    private static final class AlwaysThere implements OneSurfaceScreen.Viewer {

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
    }

    private final class PressesTheButtonOfEachWindow implements RunWatcher {

        private final int line;
        private final List<String> calls = new ArrayList<>();
        private boolean isWindowNew;

        private PressesTheButtonOfEachWindow(int line) {
            this.line = line;
        }

        private void windowOpened() {
            isWindowNew = true;
        }

        @Override
        public boolean stopsWhileWaiting(boolean isAtRest) {
            if (isWindowNew) {
                isWindowNew = false;
                press('\t');
                press(' ');
            }
            return false;
        }

        @Override
        public boolean stopsBefore(RunPoint point) {
            return calls.isEmpty() && point.line() == line;
        }

        @Override
        public boolean stopsAtError(ErrorValue raised, boolean isCaught) {
            return false;
        }

        @Override
        public void hold(PausedRun run) {
            run.calls().forEach(call -> calls.add(call.name() + ":" + call.line()));
        }

        @Override
        public void endHold() {
        }
    }

    private void press(char key) {
        screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(key, HeldKeys.NONE));
    }

    private List<String> listCallsAt(int line, String source) throws IOException {
        Files.write(folder.resolve("main.reb"), source.getBytes(StandardCharsets.UTF_8));
        PressesTheButtonOfEachWindow watcher = new PressesTheButtonOfEachWindow(line);
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen).withFiles(FileSystemPort.rootFileSystem(folder)),
                text -> watcher.windowOpened(),
                Bounds.standard().grant(HostService.WINDOWS).grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY).withTimeLimit(Duration.ofSeconds(20)));
        interpreter.watchWith(watcher);
        interpreter.run("do %main.reb");
        return watcher.calls;
    }

    @Test
    @DisplayName("an action that opened a window and waits for it is listed below the action of that window")
    void listsTheActionThatWaits() throws IOException {
        assertThat(listCallsAt(6, """
                REBOL []
                ask: func [] [
                    view/no-wait [
                        button "Yes" do [
                            answer: true
                            halt
                        ]
                    ]
                    print "open"
                    do-events
                ]
                view/no-wait [
                    button "Ask" do [
                        answer: none
                        ask
                    ]
                ]
                print "open"
                do-events
                """)).containsExactly("main.reb:6", "ask:10", "main.reb:15", "main.reb:19");
    }
}
