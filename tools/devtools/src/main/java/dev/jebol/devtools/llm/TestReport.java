package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.llm.AppUser.Doing;
import dev.jebol.devtools.llm.AppUser.How;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public final class TestReport {

    static final String HOW_TO_GIVE_MORE_TIME = "Give wait more seconds, or name a file or a test to run fewer.";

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
    private final Duration longest;
    private Optional<String> timeRanOut = Optional.empty();
    private boolean isLeftAtStop;
    private long milliseconds;

    TestReport(Duration longest) {
        this.longest = longest;
    }

    void add(String place, TestOutcome outcome, Optional<SourceLine> step) {
        told.add(new Told(place, outcome, step));
    }

    void addUnfinished(String place, Doing doing, String standing) {
        List<String> left = doing.names().subList(doing.outcomes().size(), doing.names().size());
        List<String> places = left.stream().map(name -> place + " \"" + name + "\"").toList();
        if (doing.how() == How.OUT_OF_TIME) {
            noteTimeRanOut("in " + places.getFirst(), standing);
            notRun.addAll(places);
            return;
        }
        add(place, TestOutcome.failed(left.getFirst(), (doing.how() == How.APP_STOPPED
                ? "The app stopped in the middle of it. "
                : "The app ended in the middle of it. ") + standing), Optional.empty());
        notRun.addAll(places.subList(1, places.size()));
    }

    private void noteTimeRanOut(String where, String standing) {
        if (timeRanOut.isEmpty()) {
            timeRanOut = Optional.of(("The " + longest.toSeconds() + " seconds for the tests ran out " + where
                    + ". Those not run have neither passed nor failed. " + standing).strip());
        }
    }

    void leaveOut(String file) {
        notRun.add(AppTester.FOLDER + "/" + file);
    }

    void leaveOutForTime(String file) {
        noteTimeRanOut("before " + AppTester.FOLDER + "/" + file, "");
        leaveOut(file);
    }

    boolean hasRunOutOfTime() {
        return timeRanOut.isPresent();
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
                .with("timeRanOut", timeRanOut)
                .with("tests", told.stream().map(Told::forProgram).toList())
                .with("notRun", List.copyOf(notRun)));
    }

    public String describe() {
        long passed = countPassed();
        List<String> parts = new ArrayList<>();
        parts.add(describeCounts() + ", in " + TestOutcome.describeTime(milliseconds));
        timeRanOut.ifPresent(parts::add);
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
