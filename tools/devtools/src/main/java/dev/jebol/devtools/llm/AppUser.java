package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class AppUser {

    private static final String SCRIPT = "app-user.reb";
    private static final String USER = "system/options/app-user/";
    private static final String LIBRARY = "system/contexts/lib";
    private static final int TEXT_AT_ONCE = 4_000;
    private static final int PICTURE_AT_ONCE = 9_000;
    private static final int NEWEST_CALL = 1;
    private static final String STEPS = "steps";

    enum How {
        DONE,
        APP_STOPPED,
        APP_ENDED,
        OUT_OF_TIME
    }

    record Doing(List<String> names, List<TestOutcome> outcomes, How how) {
    }

    private final DebuggerLine line;
    private final Debuggee debuggee;

    AppUser(DebuggerLine line, Debuggee debuggee) {
        this.line = line;
        this.debuggee = debuggee;
    }

    void settleIn() {
        evaluate(LIBRARY + "/do " + LIBRARY + "/bind [" + readScript() + "\n] " + LIBRARY + " none");
    }

    private static String readScript() {
        try (InputStream script = AppUser.class.getResourceAsStream(SCRIPT)) {
            if (script == null) {
                throw new IllegalStateException("jebol-devtools carries no " + SCRIPT);
            }
            return new String(script.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static String quote(String text) {
        return Molder.mold(StringValue.of(text));
    }

    private Message evaluate(String source) {
        return line.ask("evaluate", Message.empty()
                .with("expression", source).with("frameId", NEWEST_CALL).with("context", "repl"));
    }

    String describeWindows() {
        return readText(USER + "describe-windows", TEXT_AT_ONCE);
    }

    String paintWindow(Optional<Integer> number) {
        return readText(USER + "picture-of " + number.map(String::valueOf).orElse("none"), PICTURE_AT_ONCE)
                .replaceAll("\\s", "");
    }

    private String readText(String source, int atOnce) {
        int length = readNumber(readValue(evaluate(USER + "say " + source)));
        StringBuilder read = new StringBuilder();
        for (int after = 0; after < length; after += atOnce) {
            read.append(readString(evaluate(USER + "say-part " + after + " " + atOnce)));
        }
        return read.toString();
    }

    private static Value readValue(Message answer) {
        return readBlock(answer.text("result").orElse("")).getFirst();
    }

    private static String readString(Message answer) {
        return ((StringValue) readValue(answer)).text();
    }

    private static List<Value> readBlock(String molded) {
        return Transcoder.transcode(molded).values().map(AnyBlockValue::remaining)
                .filter(values -> !values.isEmpty())
                .orElseThrow(() -> new ToolFailed("the app gave something that does not load: " + molded));
    }

    List<String> takeSteps(String steps) {
        evaluate(USER + "take-steps " + quote(steps));
        return List.of(STEPS);
    }

    List<String> takeTests(String tests, Optional<String> onlyNamed) {
        String names = evaluate(USER + "take-tests " + quote(tests) + " "
                + onlyNamed.map(AppUser::quote).orElse("none")).text("result").orElse("");
        return ((AnyBlockValue) readBlock(names).getFirst()).remaining().stream()
                .map(name -> ((StringValue) name).text()).toList();
    }

    Doing followUntilDone(List<String> names, Duration longest) {
        int run = debuggee.run();
        long until = System.nanoTime() + longest.toNanos();
        List<TestOutcome> outcomes = new ArrayList<>();
        while (outcomes.size() < names.size()) {
            CompletableFuture<Message> news = line.send("awaitValue", Message.empty()
                    .with("expression", USER + "news-after " + outcomes.size()));
            news.whenComplete((given, failed) -> debuggee.wake());
            boolean hasCome = debuggee.awaitAnswer(news, run, Duration.ofNanos(until - System.nanoTime()));
            if (!news.isDone()) {
                How how = hasCome ? describeWhy(run) : How.OUT_OF_TIME;
                if (how == How.APP_STOPPED) {
                    readOutcomesBeforeStop(outcomes);
                }
                return new Doing(names, outcomes, how);
            }
            Optional<Message> given = DebuggerLine.readIfGiven(news);
            if (given.isEmpty()) {
                return new Doing(names, outcomes, How.APP_ENDED);
            }
            outcomes.addAll(readOutcomes(readString(given.get())));
        }
        return new Doing(names, outcomes, How.DONE);
    }

    private void readOutcomesBeforeStop(List<TestOutcome> outcomes) {
        while (readValue(evaluate(USER + "news-after " + outcomes.size())) instanceof StringValue molded) {
            outcomes.addAll(readOutcomes(molded.text()));
        }
    }

    private How describeWhy(int run) {
        return debuggee.run() == run && debuggee.stop().isPresent() ? How.APP_STOPPED : How.APP_ENDED;
    }

    private static List<TestOutcome> readOutcomes(String molded) {
        return ((AnyBlockValue) readBlock(molded).getFirst()).remaining().stream()
                .map(each -> readOutcome(((AnyBlockValue) each).remaining())).toList();
    }

    private static TestOutcome readOutcome(List<Value> fields) {
        return new TestOutcome(((StringValue) fields.get(0)).text(), ((StringValue) fields.get(1)).text(),
                readNumber(fields.get(2)), readNumber(fields.get(3)), "");
    }

    private static int readNumber(Value value) {
        return Math.toIntExact(((IntegerValue) value).magnitude());
    }

    String describeWindowsAtFailure(int outcome) {
        return readText("pick " + USER + "seen " + (outcome + 1), TEXT_AT_ONCE);
    }
}
