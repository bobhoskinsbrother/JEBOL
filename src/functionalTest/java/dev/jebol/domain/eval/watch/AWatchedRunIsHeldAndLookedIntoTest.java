package dev.jebol.domain.eval.watch;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Conclusion;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class AWatchedRunIsHeldAndLookedIntoTest {

    @TempDir
    private Path folder;

    private final WatcherOfTheTest watcher = new WatcherOfTheTest();
    private Interpreter interpreter;

    @BeforeEach
    void watchARun() {
        interpreter = createIn(Bounds.standard());
        interpreter.watchWith(watcher);
    }

    private Interpreter createIn(Bounds bounds) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(folder)),
                OutputPort.discard(),
                AnInterpreter.stretchForThePlatform(bounds)
                        .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));
    }

    private static final class WatcherOfTheTest implements RunWatcher {

        private final List<String> linesReached = new ArrayList<>();
        private int stopsAtLine = -1;
        private boolean stopsAtErrors;
        private Consumer<PausedRun> whileHeld = run -> { };
        private final List<Boolean> caught = new ArrayList<>();
        private final List<Boolean> waited = new ArrayList<>();
        private boolean stopsWaiting;

        void holdWhileWaiting(Consumer<PausedRun> looking) {
            stopsWaiting = true;
            whileHeld = looking;
        }

        void holdAt(int line, Consumer<PausedRun> looking) {
            stopsAtLine = line;
            whileHeld = looking;
        }

        void holdAtErrors(Consumer<PausedRun> looking) {
            stopsAtErrors = true;
            whileHeld = looking;
        }

        @Override
        public boolean stopsBefore(RunPoint point) {
            String here = lastPartOf(point.file()) + ":" + point.line() + "/" + point.countCallsOpen();
            if (linesReached.isEmpty() || !here.equals(linesReached.get(linesReached.size() - 1))) {
                linesReached.add(here);
            }
            if (point.line() == stopsAtLine) {
                stopsAtLine = -1;
                return true;
            }
            return false;
        }

        @Override
        public boolean stopsWhileWaiting(boolean isAtRest) {
            waited.add(isAtRest);
            return stopsWaiting && waited.size() == 1;
        }

        @Override
        public boolean stopsAtError(ErrorValue raised, boolean isCaught) {
            caught.add(isCaught);
            return stopsAtErrors;
        }

        @Override
        public void hold(PausedRun run) {
            whileHeld.accept(run);
        }

        @Override
        public void endHold() {
        }
    }

    private static String lastPartOf(String file) {
        return file.substring(file.lastIndexOf('/') + 1);
    }

    private void write(String name, String source) {
        try {
            Files.write(folder.resolve(name), source.getBytes(StandardCharsets.UTF_8));
        } catch (IOException unwritable) {
            throw new IllegalStateException(unwritable);
        }
    }

    private ScriptOutcome runMain(String source) {
        write("main.reb", source);
        return interpreter.run("do %main.reb");
    }

    private static List<String> namesAndPlaces(PausedRun run) {
        List<String> described = new ArrayList<>();
        run.calls().forEach(call ->
                described.add(call.name() + " " + lastPartOf(call.file()) + ":" + call.line()));
        return described;
    }

    private static List<String> described(List<NamedValue> words) {
        List<String> described = new ArrayList<>();
        words.forEach(word -> described.add(word.name() + "=" + Molder.mold(word.value())));
        return described;
    }

    private static String answerTo(Evaluation evaluation) {
        return switch (evaluation) {
            case Evaluation.Gave gave -> Molder.mold(gave.value());
            case Evaluation.Refused refused -> "error " + refused.error().errorId();
            case Evaluation.Halted halted -> "halted";
        };
    }

    @Test
    @DisplayName("each line is told as it is reached, a function's as they are called")
    void linesAreToldAsTheyAreReached() {
        runMain("""
                REBOL []
                double: func [n] [
                    n * 2
                ]
                double 1
                if true [
                    double 2
                ]
                """);

        assertThat(watcher.linesReached).containsExactly(
                "main.reb:2/0", "main.reb:5/0", "main.reb:3/1", "main.reb:6/0", "main.reb:7/0", "main.reb:3/1");
    }

    @Test
    @DisplayName("a script's text run by the host is told by the file the host says it is from, and by none without")
    void textFromTheHostHasTheFileItNames() {
        String text = """
                a: 1

                b: 2
                """;

        interpreter.run(text);
        assertThat(watcher.linesReached).isEmpty();

        assertThat(interpreter.runScript(text, "/main.reb").value()).isEqualTo(IntegerValue.of(2));
        assertThat(watcher.linesReached).containsExactly("main.reb:1/0", "main.reb:3/0");
    }

    @Test
    @DisplayName("a header of any length does not move the lines")
    void aHeaderDoesNotMoveTheLines() {
        runMain("""
                ; before the header

                REBOL [
                    title: "main"
                    notes: {two
                    lines}
                ]

                a: 1
                """);

        assertThat(watcher.linesReached).containsExactly("main.reb:9/0");
    }

    @Test
    @DisplayName("an imported file has its own lines, and so has one run with DO")
    void otherFilesHaveTheirOwnLines() {
        write("part.reb", """
                REBOL [type: module name: part exports: [twice]]

                twice: func [n] [
                    n + n
                ]
                """);
        write("more.reb", """
                REBOL []
                b: twice 4
                """);
        ScriptOutcome outcome = runMain("""
                REBOL []
                import %part.reb
                do %more.reb
                b
                """);

        assertThat(Molder.mold(outcome.value())).isEqualTo("8");
        assertThat(watcher.linesReached).containsExactly(
                "main.reb:2/0", "part.reb:3/0", "main.reb:3/0", "more.reb:2/0", "part.reb:4/1", "main.reb:4/0");
    }

    @Test
    @DisplayName("a file read as text and run from that has its own lines, and one that was changed first has none")
    void aFileReadAsTextHasItsOwnLines() {
        write("more.reb", """
                a: "é"
                REBOL []

                b: 1
                """);
        runMain("""
                REBOL []
                do read/string %more.reb
                do to binary! read/string %more.reb
                do/next read/string %more.reb 'rest
                do load/all read/string %more.reb
                do append read/string %more.reb "c: 2"
                """);

        assertThat(watcher.linesReached).containsExactly(
                "main.reb:2/0", "more.reb:1/0", "more.reb:2/0", "more.reb:4/0",
                "main.reb:3/0", "more.reb:4/0",
                "main.reb:4/0", "more.reb:1/0",
                "main.reb:5/0", "more.reb:1/0", "more.reb:2/0", "more.reb:4/0",
                "main.reb:6/0");
    }

    @Test
    @DisplayName("a function copied, bound or put in an object keeps the lines it was written on")
    void aCopiedBodyKeepsItsLines() {
        runMain("""
                REBOL []
                a: func [n] [
                    n
                ]
                b: :a
                c: make :a []
                d: make object! [
                    e: does [
                        1
                    ]
                ]
                f: make d []
                c 1
                f/e
                """);

        assertThat(watcher.linesReached).containsSubsequence(
                "main.reb:13/0", "main.reb:3/1", "main.reb:14/0", "main.reb:9/1");
    }

    @Test
    @DisplayName("code made while running has no line and is gone through")
    void codeMadeWhileRunningIsGoneThrough() {
        ScriptOutcome outcome = runMain("""
                REBOL []
                a: copy []
                append a [1 + 1]
                do a
                do "2 + 2"
                """);

        assertThat(Molder.mold(outcome.value())).isEqualTo("4");
        assertThat(watcher.linesReached).containsExactly(
                "main.reb:2/0", "main.reb:3/0", "main.reb:4/0", "main.reb:5/0");
    }

    @Test
    @DisplayName("while it is held the script's functions are listed with their lines, newest first")
    void theOpenCallsAreListed() {
        List<String> calls = new ArrayList<>();
        watcher.holdAt(3, run -> calls.addAll(namesAndPlaces(run)));

        runMain("""
                REBOL []
                inner: func [n] [
                    n + 1
                ]
                outer: func [n] [
                    either n > 0 [
                        inner n
                    ][
                        0
                    ]
                ]
                a: outer 5
                """);

        assertThat(calls).containsExactly("inner main.reb:3", "outer main.reb:7", "main.reb main.reb:12");
    }

    @Test
    @DisplayName("a block that JEBOL's own function runs is on its line in the call it is written in")
    void aBlockRunByTheLibraryIsInItsCall() {
        List<String> calls = new ArrayList<>();
        watcher.holdAt(4, run -> calls.addAll(namesAndPlaces(run)));

        runMain("""
                REBOL []
                gather: func [n] [
                    collect [
                        keep n
                    ]
                ]
                gather 5
                """);

        assertThat(calls).containsExactly("gather main.reb:4", "main.reb main.reb:7");
    }

    @Test
    @DisplayName("a file that is importing another is listed below it")
    void theImportingFileIsListed() {
        write("part.reb", """
                REBOL [type: module name: part]


                a: 1
                """);
        List<String> calls = new ArrayList<>();
        watcher.holdAt(4, run -> calls.addAll(namesAndPlaces(run)));

        runMain("""
                REBOL []
                import %part.reb
                """);

        assertThat(calls).containsExactly("part.reb part.reb:4", "main.reb main.reb:2");
    }

    @Test
    @DisplayName("a call has its parameters, its locals and the words of the loop it is in")
    void aCallsWordsAreListed() {
        List<String> words = new ArrayList<>();
        List<String> scripts = new ArrayList<>();
        watcher.holdAt(6, run -> {
            words.addAll(described(run.calls().get(0).words(WordScope.CALL)));
            scripts.addAll(described(run.calls().get(0).words(WordScope.SCRIPT)));
        });

        runMain("""
                REBOL []
                total: 7
                add-all: func [items /twice /local sum] [
                    sum: 0
                    foreach item items [
                        sum: sum + item
                    ]
                    sum
                ]
                add-all [3 4]
                """);

        assertThat(words).containsExactly("item=3", "items=[3 4]", "twice=_", "sum=0");
        assertThat(scripts).contains("total=7").noneMatch(word -> word.startsWith("print="));
    }

    @Test
    @DisplayName("each call of a function that calls itself has its own words")
    void eachCallHasItsOwnWords() {
        List<String> words = new ArrayList<>();
        watcher.holdAt(4, run -> run.calls().forEach(call -> {
            words.addAll(described(call.words(WordScope.CALL)));
            words.add(answerTo(call.evaluate("n * 10")));
        }));

        runMain("""
                REBOL []
                down: func [n] [
                    if n = 0 [
                        return 0
                    ]
                    down n - 1
                ]
                down 2
                """);

        assertThat(words).startsWith("n=0", "0", "n=1", "10", "n=2", "20");
    }

    @Test
    @DisplayName("what is evaluated gives a library word a value for the script alone")
    void evaluatingLeavesTheLibraryAlone() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(2, run -> {
            PausedCall call = run.calls().get(0);
            answers.add(answerTo(call.evaluate("remove: 7")));
            answers.add(answerTo(call.evaluate("remove")));
            answers.add(answerTo(call.evaluate("numbers: [1 2] alter numbers 1 numbers")));
        });

        runMain("""
                REBOL []
                1 + 1
                """);

        assertThat(answers).containsExactly("7", "7", "[2]");
    }

    @Test
    @DisplayName("what is evaluated sees the call's words and can change them")
    void evaluatingUsesTheCallsWords() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(4, run -> {
            PausedCall call = run.calls().get(0);
            answers.add(answerTo(call.evaluate("n + limit")));
            answers.add(answerTo(call.evaluate("n: 40  limit: 2")));
            answers.add(answerTo(call.evaluate("made-here: n")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                limit: 100
                f: func [n] [
                    reduce [n limit]
                ]
                append f 1 made-here
                """);

        assertThat(answers).containsExactly("101", "2", "40");
        assertThat(Molder.mold(outcome.value())).isEqualTo("[40 2 40]");
    }

    @Test
    @DisplayName("a function called by what is evaluated runs as it always does")
    void evaluatingCanCallTheSameFunction() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(4, run -> {
            answers.add(answerTo(run.calls().get(1).evaluate("reduce [n  sum 3  n]")));
            answers.add(answerTo(run.calls().get(0).evaluate("reduce [n  sum 2  n]")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                sum: func [n] [
                    if n = 0 [
                        return 0
                    ]
                    n + sum n - 1
                ]
                sum 4
                """);

        assertThat(answers).containsExactly("[1 6 1]", "[0 3 0]");
        assertThat(Molder.mold(outcome.value())).isEqualTo("10");
    }

    @Test
    @DisplayName("an error in what is evaluated is given back and the run goes on")
    void anErrorInWhatIsEvaluatedIsGivenBack() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(2, run -> {
            PausedCall call = run.calls().get(0);
            answers.add(answerTo(call.evaluate("1 / 0")));
            answers.add(answerTo(call.evaluate("[")));
            answers.add(answerTo(call.evaluate("no-such-word")));
            answers.add(answerTo(call.evaluate("return 1")));
            answers.add(answerTo(call.evaluate("break")));
            answers.add(answerTo(call.evaluate("")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                a: 1
                a + 1
                """);

        assertThat(answers).containsExactly("error zero-divide", "error missing", "error no-value",
                "error return", "error break", "#(unset)");
        assertThat(Molder.mold(outcome.value())).isEqualTo("2");
    }

    @Test
    @DisplayName("what is evaluated is not itself held")
    void evaluatingIsNotHeld() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(6, run -> {
            watcher.stopsAtLine = 3;
            answers.add(answerTo(run.calls().get(0).evaluate("f 1")));
            watcher.stopsAtLine = -1;
        });

        runMain("""
                REBOL []
                f: func [n] [
                    n + 1
                ]

                f 5
                """);

        assertThat(answers).containsExactly("2");
    }

    @Test
    @DisplayName("a word is set where it is, and one that is protected is refused")
    void aWordIsSetUnlessItIsProtected() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(5, run -> {
            PausedCall call = run.calls().get(0);
            answers.add(answerTo(call.set(WordScope.CALL, "n", "2 * 21")));
            answers.add(answerTo(call.set(WordScope.SCRIPT, "kept", "1")));
            answers.add(answerTo(call.set(WordScope.CALL, "n", "1 / 0")));
            answers.add(answerTo(call.set(WordScope.CALL, "n", "")));
            answers.add(answerTo(call.set(WordScope.CALL, "kept", "1")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                kept: 5
                protect 'kept
                f: func [n] [
                    reduce [n kept]
                ]
                f 1
                """);

        assertThat(answers).containsExactly("42", "error locked-word", "error zero-divide", "error need-value",
                "error no-value");
        assertThat(Molder.mold(outcome.value())).isEqualTo("[42 5]");
    }

    @Test
    @DisplayName("a word of the same name in the call, its object and the script is listed and set in each")
    void aNameInEachScopeIsToldApart() {
        List<String> seen = new ArrayList<>();
        watcher.holdAt(6, run -> {
            PausedCall call = run.calls().get(0);
            for (WordScope scope : WordScope.values()) {
                described(call.words(scope)).stream().filter(word -> word.startsWith("n=")).forEach(seen::add);
                call.set(scope, "n", "n + 1 * 10");
            }
            seen.add(answerTo(call.evaluate("n")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                n: 1
                holder: make object! [
                    n: 2
                    f: func [n] [
                        reduce [n self/n]
                    ]
                    g: does [n]
                ]
                append holder/f 3 n
                """);

        assertThat(seen).containsExactly("n=3", "n=2", "n=1", "40");
        assertThat(Molder.mold(outcome.value())).isEqualTo("[40 410 410]");
    }

    @Test
    @DisplayName("of two loops with the same word, the inner one's is listed and set")
    void theInnerLoopsWordIsTheOneListed() {
        List<String> words = new ArrayList<>();
        watcher.holdAt(4, run -> {
            words.addAll(described(run.calls().get(0).words(WordScope.CALL)));
            words.add(answerTo(run.calls().get(0).set(WordScope.CALL, "i", "7")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                foreach i [1] [
                    foreach i [2] [
                        found: i
                    ]
                    reduce [i found]
                ]
                """);

        assertThat(words).containsExactly("i=2", "7");
        assertThat(Molder.mold(outcome.value())).isEqualTo("[1 7]");
    }

    @Test
    @DisplayName("a part of a value is set as a path in the script would set it")
    void aPartIsSetAsAPathWould() {
        List<String> answers = new ArrayList<>();
        watcher.holdAt(8, run -> {
            PausedCall call = run.calls().get(0);
            answers.add(answerTo(call.setPart(valueOf(call, "list"), IntegerValue.of(2), "add 20 2")));
            answers.add(answerTo(call.setPart(valueOf(call, "table"), StringValue.of("one"), "11")));
            answers.add(answerTo(call.setPart(valueOf(call, "table"), WordValue.of("two"), "22")));
            answers.add(answerTo(call.setPart(valueOf(call, "person"), WordValue.of("name"), "'ann")));
            answers.add(answerTo(call.setPart(valueOf(call, "locked"), IntegerValue.of(1), "0")));
            answers.add(answerTo(call.setPart(valueOf(call, "list"), IntegerValue.of(9), "0")));
            answers.add(answerTo(call.setPart(valueOf(call, "list"), IntegerValue.of(1), "1 / 0")));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                list: [1 2 3]
                table: make map! ["one" 1 two 2]
                person: make object! [name: 'bob]
                locked: [1]
                protect locked

                reduce [list table/("one") table/two person/name locked]
                """);

        assertThat(answers).containsExactly(
                "22", "11", "22", "ann", "error protected", "error invalid-path", "error zero-divide");
        assertThat(Molder.mold(outcome.value())).isEqualTo("[[1 22 3] 11 22 ann [1]]");
    }

    private static Value valueOf(PausedCall call, String word) {
        return ((Evaluation.Gave) call.evaluate(word)).value();
    }

    @Test
    @DisplayName("an error holds the run before anything is unwound")
    void anErrorHoldsTheRunBeforeItUnwinds() {
        List<String> seen = new ArrayList<>();
        watcher.holdAtErrors(run -> {
            seen.add(run.error().orElseThrow().errorId());
            seen.addAll(namesAndPlaces(run));
            seen.addAll(described(run.calls().get(0).words(WordScope.CALL)));
        });

        ScriptOutcome outcome = runMain("""
                REBOL []
                divide-by: func [n] [
                    10 / n
                ]
                divide-by 0
                """);

        assertThat(seen).containsExactly("zero-divide", "divide-by main.reb:3", "main.reb main.reb:5", "n=0");
        assertThat(outcome.errorId()).contains("zero-divide");
    }

    @Test
    @DisplayName("an error that TRY or ATTEMPT would catch is told apart, and each is told once")
    void aCaughtErrorIsToldApart() {
        runMain("""
                REBOL []
                try [1 / 0]
                attempt [
                    f: func [] [2 / 0]
                    f
                ]
                try/with [3 / 0] func [error] [0]
                4 / 0
                """);

        assertThat(watcher.caught).containsExactly(true, true, true, false);
    }

    @Test
    @DisplayName("time spent held does not count towards the script's limit")
    void timeHeldIsNotCounted() {
        Interpreter limited = createIn(Bounds.standard().withTimeLimit(Duration.ofSeconds(2)));
        limited.watchWith(watcher);
        long limit = limited.bounds().timeLimit().toNanos();
        List<String> answers = new ArrayList<>();
        watcher.holdAt(2, run -> {
            long until = System.nanoTime() + limit;
            while (System.nanoTime() < until) {
                answers.clear();
                answers.add(answerTo(run.calls().get(0).evaluate("loop 1000 [1 + 1]")));
            }
        });
        interpreter = limited;

        ScriptOutcome outcome = runMain("""
                REBOL []
                a: 0
                loop 20000 [a: a + 1]
                a
                """);

        assertThat(answers).containsExactly("2");
        assertThat(Molder.mold(outcome.value())).isEqualTo("20000");
    }

    @Test
    @DisplayName("a run cancelled while it is held ends where it stands")
    void aHeldRunCanBeCancelled() {
        watcher.holdAt(3, run -> interpreter.cancel());

        ScriptOutcome outcome = runMain("""
                REBOL []
                a: 1
                a: 2
                """);

        assertThat(outcome.conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(Molder.mold(interpreter.run("a").value())).isEqualTo("1");
    }

    @Test
    @DisplayName("QUIT in what is evaluated ends the script as its own QUIT does")
    void quittingWhileHeldEndsTheScript() {
        watcher.holdAt(3, run -> run.calls().get(0).evaluate("quit/return 3"));

        ScriptOutcome outcome = runMain("""
                REBOL []
                a: 1
                a: 2
                """);

        assertThat(Molder.mold(outcome.value())).isEqualTo("3");
        assertThat(Molder.mold(interpreter.run("a").value())).isEqualTo("1");
    }

    @Test
    @DisplayName("a function without a name is a call of its own unless it is the block just given")
    void functionsWithoutNamesAreListed() {
        List<String> calls = new ArrayList<>();
        watcher.holdAt(3, run -> calls.addAll(namesAndPlaces(run)));

        runMain("""
                REBOL []
                sort/compare [2 1] func [a b] [
                    a < b
                ]
                handler: does [
                    1
                ]
                """);

        assertThat(calls).containsExactly("function main.reb:3", "main.reb main.reb:2");
    }

    @Test
    @DisplayName("the script's calls are counted as they are listed")
    void callsAreCountedAsListed() {
        List<String> counted = new ArrayList<>();
        watcher.holdAt(3, run -> counted.add(run.calls().size() + " listed"));

        runMain("""
                REBOL []
                gather: func [n] [collect [
                    keep n
                ]]
                nested: closure [n] [
                    either n = 0 [gather 1] [nested n - 1]
                ]
                nested 3
                """);

        assertThat(counted).containsExactly("6 listed");
        assertThat(watcher.linesReached).contains("main.reb:3/5");
    }

    private String traceOf(int call, String... evaluated) {
        StringBuilder shown = new StringBuilder();
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(folder)),
                shown::append,
                AnInterpreter.stretchForThePlatform(Bounds.standard())
                        .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY));
        interpreter.watchWith(watcher);
        watcher.holdAt(4, run -> {
            for (String source : evaluated) {
                run.calls().get(call).evaluate(source);
            }
        });
        runMain("""
                REBOL []
                f: func [n] [
                    n + 1
                    n * 2
                ]
                a: f 3
                a
                """);
        int endOfBanner = shown.indexOf("\n") + 1;
        return shown.substring(endOfBanner);
    }

    @Test
    @DisplayName("TRACE turned on while the run is held shows the script from the call it was asked in")
    void traceIsTurnedOnInTheCallAskedIn() {
        assertThat(traceOf(0, "trace on")).isEqualTo("""
                 4: n : 3
                 5: * : op! [value1 value2]
                 6: 2
                   --> *
                   <-- * == 6
                <-- f == 6
                """);
        assertThat(traceOf(1, "trace on")).isEqualTo("""
                    4: n : 3
                    5: * : op! [value1 value2]
                    6: 2
                      --> *
                      <-- * == 6
                   <-- f == 6
                 9: a : 6
                <-- catch == 6
                """);
        assertThat(traceOf(1, "trace 1")).isEqualTo("""
                 9: a : 6
                <-- catch == 6
                """);
    }

    @Test
    @DisplayName("what is evaluated while the run is held is not traced, and leaves tracing as it was")
    void whatIsEvaluatedIsNotTraced() {
        String traced = traceOf(0, "trace on");

        assertThat(traceOf(0, "trace on", "f 1", "n")).isEqualTo(traced);
        assertThat(traceOf(0, "trace on", "f 1", "trace off")).isEmpty();
    }

    @Test
    @DisplayName("a run is held where it waits, and what it is asked for there does not count as waiting")
    void aRunIsHeldWhereItWaits() {
        List<String> found = new ArrayList<>();
        watcher.holdWhileWaiting(run -> {
            found.addAll(namesAndPlaces(run));
            found.add(answerTo(run.calls().get(0).evaluate("wait 0.02 n + 1")));
        });

        runMain("""
                REBOL []
                rest: func [n] [
                    wait 0.01
                    n
                ]
                rest 5
                """);

        assertThat(found).containsExactly("rest main.reb:3", "main.reb main.reb:6", "6");
        assertThat(watcher.waited).containsExactly(false);
    }

    @Test
    @DisplayName("a wait for something to happen is told apart from one for a time")
    void anEndlessWaitIsToldApart() {
        watcher.holdWhileWaiting(run -> interpreter.escape());

        runMain("""
                REBOL []
                wait none
                """);

        assertThat(watcher.waited).containsExactly(true);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "loop 3 [wait 0.01]",
            "rest: does [wait 0.01] loop 3 [rest]",
            "loop 3 [do compose [wait (0.01)]]"})
    @DisplayName("a script that comes back to a wait for a time is at rest from the second time on")
    void isAtRestWhenItComesBackToATimedWait(String looping) {
        runMain("REBOL []\n" + looping);

        assertThat(watcher.waited).containsExactly(false, true, true);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "wait 0.01 wait 0.01 wait 0.01",
            "rest: does [wait 0.01] rest rest rest",
            "rest: func [n] [wait n]\nrest 0.01\nrest 0.01\nrest 0.01"})
    @DisplayName("one that waits for a time in three places is not at rest, though a function of its own does the waiting")
    void isNotAtRestInADifferentPlaceEachTime(String waiting) {
        runMain("REBOL []\n" + waiting);

        assertThat(watcher.waited).containsExactly(false, false, false);
    }

    @ParameterizedTest(name = "{1}, with {0} windows")
    @CsvSource({
            "1, wait 1,                    true",
            "1, wait 0:05:00,              true",
            "1, wait 0.99,                 false",
            "1, wait/only 1,               false",
            "1, rest: does [wait 2] rest,  true",
            "0, wait 1,                    false"})
    @DisplayName("a script with a window open that waits for a second or longer waits for its user, so it is at rest at once")
    void isAtRestInALongWaitWithAWindow(int windows, String waiting, boolean isAtRest) {
        watcher.holdWhileWaiting(run -> interpreter.escape());

        runMain("REBOL []\nsystem/view/screen-gob: make gob! []\nloop " + windows
                + " [append system/view/screen-gob make gob! [size: 10x10]]\n" + waiting);

        assertThat(watcher.waited).containsExactly(isAtRest);
    }

    private static final String A_SLOW_SCHEME = """
            REBOL []
            sys/make-scheme [
                name: 'slow
                title: "Comes in three parts"
                actor: [read: func [port] [loop 3 [wait 0.01] "all of it"]]
            ]
            """;

    @Test
    @DisplayName("a script that reads from a port is not at rest, however many times the port waits for the next part")
    void isNotAtRestWhileAPortIsRead() {
        ScriptOutcome outcome = runMain(A_SLOW_SCHEME + "read slow://long");

        assertThat(Molder.form(outcome.value())).isEqualTo("all of it");
        assertThat(watcher.waited).containsExactly(false, false, false);
    }

    @Test
    @DisplayName("a script whose loop reads from a port is at rest in its own wait alone")
    void isAtRestInItsOwnWaitAndNotInThePorts() {
        runMain(A_SLOW_SCHEME + "loop 2 [read slow://long wait 0.01]");

        assertThat(watcher.waited).containsExactly(false, false, false, false, false, false, false, true);
    }

    @Test
    @DisplayName("a module of the build's own that is loaded while the script runs has no lines, as the library has none")
    void aBundledModuleHasNoLines() {
        ScriptOutcome outcome = runMain("""
                REBOL []
                import 'to-ascii
                to-ascii "a"
                """);

        assertThat(Molder.form(outcome.value())).isEqualTo("a");
        assertThat(watcher.linesReached).containsExactly("main.reb:2/0", "main.reb:3/0");
    }

    @Test
    @DisplayName("without a watcher nothing keeps its lines")
    void withoutAWatcherNothingIsKept() {
        Interpreter alone = createIn(Bounds.standard());
        write("main.reb", """
                REBOL []
                f: func [n] [n]
                """);

        alone.run("do %main.reb");
        alone.watchWith(watcher);
        alone.run("f 1");

        assertThat(watcher.linesReached).isEmpty();
    }
}
