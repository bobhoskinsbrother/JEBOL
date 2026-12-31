package dev.jebol.devtools.llm;

import dev.jebol.devtools.llm.AppUser.Doing;
import dev.jebol.devtools.llm.AppUser.How;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

final class AppTester {

    enum WhenAppStops {
        LEAVE_IT_THERE,
        GO_ON_TO_NEXT_FILE
    }

    record Asked(Optional<String> file, Optional<String> name, Duration longest) {
    }

    static final String FOLDER = "tests";

    private static final String SCRIPT_ENDING = ".reb";
    private static final int MOST_WINDOWS_SHOWN = 3;

    private final Path folder;
    private final WhenAppStops whenAppStops;
    private final Set<String> failedLastTime = new HashSet<>();

    AppTester(Path folder, WhenAppStops whenAppStops) {
        this.folder = folder;
        this.whenAppStops = whenAppStops;
    }

    TestReport test(AppInHand app, Asked asked) {
        List<String> files = listFiles(asked.file());
        long began = System.nanoTime();
        TestReport report = new TestReport(asked.longest());
        for (String file : files) {
            Duration left = asked.longest().minusNanos(System.nanoTime() - began);
            if (report.isLeftAtStop()) {
                report.leaveOut(file);
            } else if (!left.isPositive()) {
                report.leaveOutForTime(file);
            } else {
                testFile(app, file, asked.name(), left, report);
            }
        }
        if (report.isEmpty()) {
            throw new ToolFailed("there is no test named " + asked.name().orElse("") + " in " + String.join(", ", files));
        }
        report.tookUntilNow(began);
        return report;
    }

    private List<String> listFiles(Optional<String> only) {
        List<String> all = new ArrayList<>();
        Path tests = folder.resolve(FOLDER);
        if (Files.isDirectory(tests)) {
            try (Stream<Path> inside = Files.list(tests)) {
                inside.map(each -> each.getFileName().toString()).filter(name -> name.endsWith(SCRIPT_ENDING))
                        .sorted().forEach(all::add);
            } catch (IOException unlisted) {
                throw new ToolFailed(tests + " cannot be read: " + unlisted.getMessage());
            }
        }
        if (all.isEmpty()) {
            throw new ToolFailed("the app has no tests. They are scripts in its folder " + FOLDER + ", such as " + FOLDER
                    + "/first.reb:\n\nRebol []\ntest \"a note is added\" [\n    fill entry \"Ada\"\n"
                    + "    click \"Say hello\"\n    expect [sees \"Hello, Ada\"]\n]");
        }
        if (only.isEmpty()) {
            all.sort(Comparator.comparing(name -> !failedLastTime.contains(name)));
            return all;
        }
        String named = Path.of(only.get()).getFileName().toString();
        return all.stream().filter(name -> name.equals(named) || name.equals(named + SCRIPT_ENDING)).findFirst()
                .map(List::of).orElseThrow(() -> new ToolFailed("there is no " + FOLDER + "/" + named + ". There is "
                        + String.join(", ", all)));
    }

    private void testFile(AppInHand app, String file, Optional<String> onlyNamed, Duration longest, TestReport report) {
        StepLines lines = new StepLines(readFile(file));
        String place = FOLDER + "/" + file;
        failedLastTime.remove(file);
        app.startAfresh();
        List<String> names;
        try {
            names = app.whileHeld(user -> user.takeTests(lines.text(), onlyNamed));
        } catch (ToolFailed untaken) {
            failedLastTime.add(file);
            report.add(place, TestOutcome.failed("", untaken.getMessage()), Optional.empty());
            return;
        }
        Doing doing = app.user().followUntilDone(names, longest);
        List<TestOutcome> outcomes = doing.how() == How.DONE ? withWindows(app, doing.outcomes()) : doing.outcomes();
        outcomes.forEach(each -> report.add(place, each, lines.findStepOfTest(each.name(), each.step())));
        if (doing.how() != How.DONE) {
            report.addUnfinished(place, doing, app.describe(List.of()));
            if (doing.how() == How.APP_STOPPED && whenAppStops == WhenAppStops.LEAVE_IT_THERE) {
                report.leaveAtStop();
            }
        }
        if (doing.how() != How.DONE || !outcomes.stream().allMatch(TestOutcome::hasPassed)) {
            failedLastTime.add(file);
        }
    }

    private static List<TestOutcome> withWindows(AppInHand app, List<TestOutcome> outcomes) {
        if (outcomes.stream().allMatch(TestOutcome::hasPassed) || !app.isGoingOn()) {
            return outcomes;
        }
        return app.whileHeld(user -> {
            List<TestOutcome> seen = new ArrayList<>(outcomes);
            int shown = 0;
            for (int at = 0; at < seen.size() && shown < MOST_WINDOWS_SHOWN; at++) {
                if (!seen.get(at).hasPassed()) {
                    seen.set(at, seen.get(at).seeing(user.describeWindowsAtFailure(at)));
                    shown++;
                }
            }
            return seen;
        });
    }

    private String readFile(String file) {
        try {
            return Files.readString(folder.resolve(FOLDER).resolve(file));
        } catch (IOException unreadable) {
            throw new ToolFailed(FOLDER + "/" + file + " cannot be read: " + unreadable.getMessage());
        }
    }
}
