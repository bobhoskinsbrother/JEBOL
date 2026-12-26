package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.llm.AppUser.Doing;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public final class TestReport {

    private record Told(String place, TestOutcome outcome, Optional<SourceLine> step) {

        Message forProgram() {
            Message each = Message.empty().with("file", place).with("name", outcome.name())
                    .with("passed", outcome.hasPassed()).with("milliseconds", outcome.milliseconds());
            return outcome.hasPassed() ? each
                    : each.with("line", step.map(SourceLine::number)).with("why", outcome.why());
        }

        String describeFailure() {
            return "FAILED " + describeName() + ", " + outcome.describeTime()
                    + step.map(line -> "\n  " + line.describe()).orElse("")
                    + "\n  " + outcome.why().replace("\n", "\n  ")
                    + (outcome.windows().isEmpty() ? "" : "\n" + outcome.windows().stripTrailing());
        }

        private String describeName() {
            return outcome.name().isEmpty() ? place : place + " \"" + outcome.name() + "\"";
        }

        String describePass() {
            return "passed " + describeName() + ", " + outcome.describeTime();
        }
    }

    private final List<Told> told = new ArrayList<>();
    private final List<String> notRun = new ArrayList<>();
    private boolean isLeftAtStop;
    private long milliseconds;

    void add(String place, TestOutcome outcome, Optional<SourceLine> step) {
        told.add(new Told(place, outcome, step));
    }

    void addUnfinished(String place, Doing doing, String standing) {
        List<String> left = doing.names().subList(doing.outcomes().size(), doing.names().size());
        add(place, TestOutcome.failed(left.getFirst(), switch (doing.how()) {
            case APP_STOPPED -> "The app stopped in the middle of it. ";
            case APP_ENDED -> "The app ended in the middle of it. ";
            default -> "There was no time left to finish it. ";
        } + standing), Optional.empty());
        left.stream().skip(1).forEach(name -> notRun.add(place + " \"" + name + "\""));
    }

    void leaveOut(String file) {
        notRun.add(AppTester.FOLDER + "/" + file);
    }

    void leaveAtStop() {
        isLeftAtStop = true;
    }

    boolean isLeftAtStop() {
        return isLeftAtStop;
    }

    boolean isEmpty() {
        return told.isEmpty() && notRun.isEmpty();
    }

    void tookUntilNow(long began) {
        milliseconds = (System.nanoTime() - began) / 1_000_000;
    }

    public boolean hasPassed() {
        return notRun.isEmpty() && told.stream().allMatch(each -> each.outcome().hasPassed());
    }

    private long countPassed() {
        return told.stream().filter(each -> each.outcome().hasPassed()).count();
    }

    String describeCounts() {
        long passed = countPassed();
        return passed + " passed, " + (told.size() - passed) + " failed"
                + (notRun.isEmpty() ? "" : ", " + notRun.size() + " not run");
    }

    String write() {
        return new IndentedJson().write(Message.empty()
                .with("passed", countPassed())
                .with("failed", told.size() - countPassed())
                .with("milliseconds", milliseconds)
                .with("tests", told.stream().map(Told::forProgram).toList())
                .with("notRun", List.copyOf(notRun)));
    }

    public String describe() {
        long passed = countPassed();
        List<String> parts = new ArrayList<>();
        parts.add(describeCounts() + ", in " + TestOutcome.describeTime(milliseconds));
        told.stream().filter(each -> !each.outcome().hasPassed()).map(Told::describeFailure).forEach(parts::add);
        if (passed > 0) {
            parts.add(told.stream().filter(each -> each.outcome().hasPassed()).map(Told::describePass)
                    .collect(Collectors.joining("\n")));
        }
        if (!notRun.isEmpty()) {
            parts.add("not run: " + String.join(", ", notRun) + ".");
        }
        if (isLeftAtStop) {
            parts.add("The app is left where it stopped: look and evaluate work inside it.");
        }
        return String.join("\n\n", parts);
    }
}
