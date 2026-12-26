package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptKeepsRunningAndIsRunLaterTest {

    private static final String REFUSED = "** script error: an argument that makes no sense here: ";

    private static final class ARecordingBackground implements BackgroundPort {

        private final List<String> told = new ArrayList<>();
        private final Map<String, Scheduled> set = new LinkedHashMap<>();
        private final Deque<Fired> fired = new ArrayDeque<>();
        private final Map<String, String> scriptsOfHeardFirings = new LinkedHashMap<>();
        private final List<String> finished = new ArrayList<>();
        private final boolean exactAlarmsAllowed;
        private BooleanSupplier whenFinished = () -> false;
        private boolean canStillFire;

        private ARecordingBackground(boolean exactAlarmsAllowed) {
            this.exactAlarmsAllowed = exactAlarmsAllowed;
        }

        @Override
        public void keepRunning(String purpose) {
            told.add("keep running: " + purpose);
        }

        @Override
        public void stopKeepingRunning() {
            told.add("stop keeping running");
        }

        @Override
        public Scheduled schedule(Firing firing) {
            Scheduled scheduled = new Scheduled(firing,
                    firing.kind() == Firing.Kind.JOB || exactAlarmsAllowed);
            set.put(firing.name(), scheduled);
            told.add("schedule: " + firing);
            return scheduled;
        }

        @Override
        public boolean cancel(String name) {
            told.add("cancel: " + name);
            return set.remove(name) != null;
        }

        @Override
        public List<Scheduled> listScheduled() {
            return List.copyOf(set.values());
        }

        @Override
        public Optional<Fired> takeFired() {
            return Optional.ofNullable(fired.poll());
        }

        @Override
        public void finish(Fired done) {
            finished.add(done.name() + ", its script run: " + whenFinished.getAsBoolean());
        }

        @Override
        public boolean canStillFire() {
            return canStillFire;
        }

        @Override
        public Optional<String> scriptOf(Fired heard) {
            return Optional.ofNullable(scriptsOfHeardFirings.get(heard.name()))
                    .or(() -> BackgroundPort.super.scriptOf(heard));
        }
    }

    private static ARecordingBackground background() {
        return new ARecordingBackground(true);
    }

    private static Interpreter grantedOn(BackgroundPort background) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withBackground(background),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.FOREGROUND_SERVICE)
                        .grant(HostService.SCHEDULED_JOB)
                        .grant(HostService.ALARM));
    }

    private static String answerWith(BackgroundPort background, String source) {
        Interpreter interpreter = grantedOn(background);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String answerInFolder(Path folder, BackgroundPort background, String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withBackground(background)
                        .withFiles(FileSystemPort.rootFileSystem(folder)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY)
                        .grant(HostService.SCHEDULED_JOB).grant(HostService.ALARM));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String answerTo(String source) {
        return answerWith(background(), source);
    }

    @Nested
    @DisplayName("foreground-service")
    class ForegroundService {

        @Test
        @DisplayName("given a purpose, asks the platform to keep the script running, with that purpose")
        void keepsTheScriptRunning() {
            ARecordingBackground background = background();

            answerWith(background, "foreground-service {Syncing your notes}");

            assertThat(background.told).containsExactly("keep running: Syncing your notes");
        }

        @Test
        @DisplayName("given none, asks the platform to stop keeping it running")
        void stops() {
            ARecordingBackground background = background();

            answerWith(background, "foreground-service none");

            assertThat(background.told).containsExactly("stop keeping running");
        }
    }

    @Nested
    @DisplayName("scheduled-job")
    class ScheduledJob {

        @Test
        @DisplayName("asks the platform to run the named script every so often, and answers what was set")
        void schedulesAScript() {
            ARecordingBackground background = background();

            String answered = answerWith(background, "scheduled-job 'sync [every 15 minutes] %sync.reb");

            assertThat(answered).isEqualTo("[sync [every 15 minutes] %sync.reb]");
            assertThat(background.told).containsExactly(
                    "schedule: Firing[kind=JOB, name=sync, timing=Every[count=15, unit=MINUTES], script=sync.reb]");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "[every 30 s]           | [every 30 seconds]",
                "[every 1 mn]           | [every 1 minutes]",
                "[every 2 h]            | [every 2 hours]",
                "[every 1 day]          | [every 1 days]",
                "[every 3 weeks]        | [every 3 weeks]",
                "[every hour]           | [every 1 hours]",
        })
        @DisplayName("reads the scheduler's units, and writes them back in full")
        void readsTheSchedulersUnits(String timing, String setAs) {
            assertThat(answerTo("second scheduled-job 'sync " + timing + " %sync.reb")).isEqualTo(setAs);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "[at 07:00]                     | at",
                "[in 2 hours]                   | in",
                "[every 15 minutes not sat]     | not",
                "[every 2 months]               | months",
                "[every 15 minutes 3 times]     | 3",
        })
        @DisplayName("refuses a timing that not every platform can keep, naming what it refused")
        void refusesTimingsSomePlatformDrops(String timing, String refused) {
            assertThat(answerTo("scheduled-job 'sync " + timing + " %sync.reb"))
                    .isEqualTo(REFUSED + refused);
        }

        @Test
        @DisplayName("runs a script of the app's, named by file, never a block")
        void runsAFile() {
            assertThat(answerTo("scheduled-job 'sync [every 15 minutes] [print 1]"))
                    .startsWith("** script error: scheduled-job does not allow block! for its script argument");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"{sync^/Unit=other.service}", "{sync^M.reb}", "{sync^@.reb}", "{sync^-.reb}"})
        @DisplayName("refuses a script's name that would add a line to what the system keeps")
        void refusesControlCharactersInScriptName(String script) {
            ARecordingBackground background = background();

            assertThat(answerWith(background, "f: to file! " + script
                    + " e: try [scheduled-job 'sync [every 15 minutes] f] e/id")).isEqualTo("invalid-arg");
            assertThat(background.listScheduled()).isEmpty();
        }

        @Test
        @DisplayName("setting a name again replaces it, so a script that sets its jobs at every start keeps one of each")
        void settingAgainReplaces() {
            assertThat(answerTo("""
                    scheduled-job 'sync [every 15 minutes] %sync.reb
                    scheduled-job 'sync [every 1 hours] %sync.reb
                    scheduled""")).isEqualTo("[[sync [every 1 hours] %sync.reb]]");
        }
    }

    @Nested
    @DisplayName("alarm")
    class Alarm {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "[at 07:00]                 | [wake [at 7:00] %morning.reb]",
                "[at 1-Dec-2026/7:30]       | [wake [at 1-Dec-2026/7:30] %morning.reb]",
                "[in 2 hours]               | [wake [in 2 hours] %morning.reb]",
                "[every day at 08:30]       | [wake [every day at 8:30] %morning.reb]",
                "[every monday at 7:00]     | [wake [every monday at 7:00] %morning.reb]",
                "[every mon at 7:00]        | [wake [every monday at 7:00] %morning.reb]",
        })
        @DisplayName("asks the platform to run the named script at a time, and answers what was set")
        void setsAnAlarm(String timing, String setAs) {
            assertThat(answerTo("alarm 'wake " + timing + " %morning.reb")).isEqualTo(setAs);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "[every 15 minutes]             | 15",
                "[every day]                    | day",
                "[at 07:00 every day]           | every",
                "[every [sat sun] at 12:00]     | [sat sun]",
        })
        @DisplayName("refuses a timing that is not a time, naming what it refused")
        void refusesWhatIsNotATime(String timing, String refused) {
            assertThat(answerTo("alarm 'wake " + timing + " %morning.reb"))
                    .isEqualTo(REFUSED + refused);
        }

        @Test
        @DisplayName("an alarm the platform could only set inexactly says so")
        void saysWhenItIsInexact() {
            assertThat(answerWith(new ARecordingBackground(false), "alarm 'wake [at 07:00] %morning.reb"))
                    .isEqualTo("[wake [at 7:00] %morning.reb inexact]");
        }
    }

    @Nested
    @DisplayName("cancel and scheduled")
    class CancelAndScheduled {

        @Test
        @DisplayName("scheduled lists every job and alarm set, in the order they were set")
        void listsWhatIsSet() {
            assertThat(answerTo("""
                    scheduled-job 'sync [every 15 minutes] %sync.reb
                    alarm 'wake [at 07:00] %morning.reb
                    scheduled""")).isEqualTo("[[sync [every 15 minutes] %sync.reb] [wake [at 7:00] %morning.reb]]");
        }

        @Test
        @DisplayName("cancel removes one by name, and answers whether there was one")
        void cancelsByName() {
            assertThat(answerTo("""
                    scheduled-job 'sync [every 15 minutes] %sync.reb
                    reduce [cancel 'sync cancel 'sync scheduled]""")).isEqualTo("[#(true) #(false) []]");
        }
    }

    @Nested
    @DisplayName("why a script runs")
    class WhyAScriptRuns {

        @ParameterizedTest(name = "a {0} arrives as a {1} event")
        @CsvSource({"JOB, job", "ALARM, alarm"})
        @DisplayName("a firing arrives on system/ports/event, with its name in event/data")
        void aFiringIsAnEvent(Firing.Kind kind, String type) {
            ARecordingBackground background = background();
            background.fired.add(new Fired(kind, "sync"));

            assertThat(answerWith(background, """
                    heard: none
                    system/ports/event/awake: func [event] [heard: event true]
                    wait [system/ports/event 5]
                    reduce [to word! heard/type heard/data]""")).isEqualTo("[" + type + " sync]");
        }

        @Test
        @DisplayName("a firing that reaches the running app runs its script there, with the app's words")
        void aFiringRunsItsScriptInTheRunningApp(@TempDir Path folder) throws Exception {
            Files.write(folder.resolve("sync.reb"), "synced: synced + 1".getBytes(StandardCharsets.UTF_8));
            ARecordingBackground background = background();
            background.schedule(new Firing(Firing.Kind.JOB, "sync",
                    new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb"));
            background.fired.add(new Fired(Firing.Kind.JOB, "sync", false));

            assertThat(answerInFolder(folder, background, """
                    synced: 0
                    system/ports/event/awake: func [event] [true]
                    wait [system/ports/event 5]
                    synced""")).isEqualTo("1");
        }

        @ParameterizedTest(name = "a script that says {0}")
        @ValueSource(strings = {"write %ran.txt {once}", "write %ran.txt {once} do make error! {broken}"})
        @DisplayName("the background is told a firing is done once its script has ended, or failed")
        void theBackgroundIsToldAFiringIsDone(String script, @TempDir Path folder) throws Exception {
            Files.write(folder.resolve("sync.reb"), script.getBytes(StandardCharsets.UTF_8));
            ARecordingBackground background = background();
            background.schedule(new Firing(Firing.Kind.JOB, "sync",
                    new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb"));
            background.fired.add(new Fired(Firing.Kind.JOB, "sync", false));
            background.whenFinished = () -> Files.exists(folder.resolve("ran.txt"));

            answerInFolder(folder, background, """
                    system/ports/event/awake: func [event] [true]
                    wait [system/ports/event 5]""");

            assertThat(background.finished).containsExactly("sync, its script run: true");
        }

        @Test
        @DisplayName("a one-off alarm runs the script its background names for it, though hearing it took it off the schedule")
        void aOneOffAlarmRunsTheScriptItsBackgroundNames(@TempDir Path folder) throws Exception {
            Files.write(folder.resolve("wake.reb"), "woken: woken + 1".getBytes(StandardCharsets.UTF_8));
            ARecordingBackground background = background();
            background.scriptsOfHeardFirings.put("wake", "wake.reb");
            background.fired.add(new Fired(Firing.Kind.ALARM, "wake", false));

            assertThat(answerInFolder(folder, background, """
                    woken: 0
                    system/ports/event/awake: func [event] [true]
                    wait [system/ports/event 5]
                    woken""")).isEqualTo("1");
        }

        @Test
        @DisplayName("a firing that started the app does not run its script again, since it is the script running")
        void aFiringThatStartedTheAppIsNotRunAgain(@TempDir Path folder) throws Exception {
            Files.write(folder.resolve("sync.reb"), "synced: synced + 1".getBytes(StandardCharsets.UTF_8));
            ARecordingBackground background = background();
            background.schedule(new Firing(Firing.Kind.JOB, "sync",
                    new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb"));
            background.fired.add(new Fired(Firing.Kind.JOB, "sync", true));

            assertThat(answerInFolder(folder, background, """
                    synced: 0
                    system/ports/event/awake: func [event] [true]
                    wait [system/ports/event 5]
                    synced""")).isEqualTo("0");
        }

        @Test
        @DisplayName("with no screen, waiting on events with no time limit waits for a firing while one can come")
        void aServerWaitsForAFiring() {
            ARecordingBackground background = background();
            background.canStillFire = true;
            background.fired.add(new Fired(Firing.Kind.JOB, "sync"));

            assertThat(answerWith(background, """
                    heard: none
                    system/ports/event/awake: func [event] [heard: event true]
                    wait system/ports/event
                    heard/type""")).isEqualTo("job");
        }

        @Test
        @DisplayName("job and alarm are event types Rebol's catalogue lists")
        void theCatalogueListsThem() {
            assertThat(answerTo("reduce [index? find system/catalog/event-types 'job  index? find system/catalog/event-types 'alarm]"))
                    .isEqualTo("[50 51]");
        }
    }

    @Nested
    @DisplayName("without the service")
    class WithoutTheService {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "foreground-service {x}                           | foreground-service is not granted",
                "scheduled-job 'sync [every 15 minutes] %sync.reb | scheduled-job is not granted",
                "alarm 'wake [at 07:00] %morning.reb              | alarm is not granted",
        })
        @DisplayName("is refused as not granted when the bounds do not grant it")
        void refusedWhenNotGranted(String source, String refusal) {
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withBackground(background()),
                    OutputPort.discard(), Bounds.standard());

            assertThat(interpreter.display(interpreter.run(source))).contains(refusal);
        }

        @Test
        @DisplayName("is refused as no-service when granted but given no port, as on the web for an alarm")
        void refusedWithoutAPort() {
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts(), OutputPort.discard(),
                    Bounds.standard().grant(HostService.ALARM));

            ScriptOutcome outcome = interpreter.run("alarm 'wake [at 07:00] %morning.reb");

            assertThat(outcome.errorId()).contains("no-service");
        }
    }
}
