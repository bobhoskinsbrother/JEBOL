package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.BackgroundPort;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.Scheduled;
import dev.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class AFiringReachesTheAppOrRunsItsScriptTest {

    private final Firings firings = new Firings();
    private final List<String> built = new ArrayList<>();

    private final class AKeptSchedule implements BackgroundPort {

        private final List<Scheduled> scheduled = new ArrayList<>();

        @Override
        public void keepRunning(String purpose) {
        }

        @Override
        public void stopKeepingRunning() {
        }

        @Override
        public Scheduled schedule(Firing firing) {
            Scheduled set = new Scheduled(firing, false);
            scheduled.add(set);
            return set;
        }

        @Override
        public boolean cancel(String name) {
            return scheduled.removeIf(each -> each.firing().name().equals(name));
        }

        @Override
        public List<Scheduled> listScheduled() {
            return List.copyOf(scheduled);
        }

        @Override
        public Optional<Fired> takeFired() {
            return firings.takeFired();
        }
    }

    private Supplier<Interpreter> headlessIn(Path folder, BackgroundPort background) {
        return () -> {
            built.add("headless");
            return Interpreter.createOn(
                    AnInterpreter.standardPorts().withBackground(background)
                            .withFiles(FileSystemPort.rootFileSystem(folder)),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY)
                            .grant(HostService.SCHEDULED_JOB).grant(HostService.ALARM));
        };
    }

    private static void write(Path file, String text) throws IOException {
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static AKeptSchedule scheduling(AKeptSchedule background, String name, String script) {
        background.schedule(new Firing(Firing.Kind.JOB, name, new Timing.Every(15, Timing.Unit.MINUTES), script));
        return background;
    }

    @Test
    @DisplayName("a firing while an app runs is handed to that app, and no interpreter is built for it")
    void aRunningAppHearsIt(@TempDir Path folder) {
        AKeptSchedule background = scheduling(new AKeptSchedule(), "sync", "sync.reb");
        firings.registerRunningApp();

        Optional<ScriptOutcome> ran = firings.dispatch(new Fired(Firing.Kind.JOB, "sync"), background,
                headlessIn(folder, background));

        assertThat(ran).isEmpty();
        assertThat(built).isEmpty();
        assertThat(firings.takeFired()).contains(new Fired(Firing.Kind.JOB, "sync", false));
    }

    @Test
    @DisplayName("a firing with no app running runs its script in an interpreter of its own, which hears that the firing started it")
    void withNoAppItsScriptRuns(@TempDir Path folder) throws Exception {
        write(folder.resolve("sync.reb"), """
                heard: none
                system/ports/event/awake: func [event] [heard: event true]
                wait [system/ports/event 5]
                write %ran.txt mold reduce [to word! heard/type heard/data]
                """);
        AKeptSchedule background = scheduling(new AKeptSchedule(), "sync", "/sync.reb");

        Optional<ScriptOutcome> ran = firings.dispatch(new Fired(Firing.Kind.JOB, "sync"), background,
                headlessIn(folder, background));

        assertThat(ran).isPresent();
        assertThat(built).containsExactly("headless");
        assertThat(read(folder.resolve("ran.txt"))).isEqualTo("[job sync]");
        assertThat(firings.takeFired()).isEmpty();
    }

    @Test
    @DisplayName("the interpreter a firing's script ran in is closed once the script ends")
    void itsInterpreterIsClosed(@TempDir Path folder) throws Exception {
        write(folder.resolve("sync.reb"), "write %ran.txt {once}");
        AKeptSchedule background = scheduling(new AKeptSchedule(), "sync", "sync.reb");
        AtomicReference<Interpreter> used = new AtomicReference<>();

        firings.dispatch(new Fired(Firing.Kind.JOB, "sync"), background, () -> {
            used.set(headlessIn(folder, background).get());
            return used.get();
        });

        assertThat(read(folder.resolve("ran.txt"))).isEqualTo("once");
        assertThat(used.get().isClosed()).isTrue();
    }

    @Test
    @DisplayName("a firing its own script never waited for is not left for the next app to hear")
    void anUnheardFiringIsNotLeftBehind(@TempDir Path folder) throws Exception {
        write(folder.resolve("sync.reb"), "write %ran.txt {without waiting}");
        AKeptSchedule background = scheduling(new AKeptSchedule(), "sync", "sync.reb");

        firings.dispatch(new Fired(Firing.Kind.JOB, "sync"), background, headlessIn(folder, background));

        assertThat(read(folder.resolve("ran.txt"))).isEqualTo("without waiting");
        assertThat(firings.takeFired()).isEmpty();
    }

    @Test
    @DisplayName("a firing whose script the schedule no longer names runs nothing")
    void aFiringWithNoScriptRunsNothing(@TempDir Path folder) {
        AKeptSchedule background = new AKeptSchedule();

        Optional<ScriptOutcome> ran = firings.dispatch(new Fired(Firing.Kind.ALARM, "gone"), background,
                headlessIn(folder, background));

        assertThat(ran).isEmpty();
        assertThat(built).isEmpty();
        assertThat(firings.takeFired()).isEmpty();
    }

    @Test
    @DisplayName("once every app has stopped, a firing runs its script again rather than waiting for an app")
    void afterTheAppStopsItRunsAgain(@TempDir Path folder) throws Exception {
        write(folder.resolve("sync.reb"), "write %ran.txt {once}");
        AKeptSchedule background = scheduling(new AKeptSchedule(), "sync", "sync.reb");
        firings.registerRunningApp();
        firings.registerRunningApp();
        firings.unregisterRunningApp();
        firings.unregisterRunningApp();

        Optional<ScriptOutcome> ran = firings.dispatch(new Fired(Firing.Kind.JOB, "sync"), background,
                headlessIn(folder, background));

        assertThat(ran).isPresent();
        assertThat(read(folder.resolve("ran.txt"))).isEqualTo("once");
    }
}
