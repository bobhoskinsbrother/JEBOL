package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.host.FileInformation;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.HandleFields;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.MoldedInsideHandle;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.UrlValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtensionsFromTheSourceTest {

    private static final int THE_MOST_ARGUMENTS_A_COMMAND_TAKES = 15;

    private final List<String> typesSeen = new ArrayList<>();

    private Value doubleTheValue(Command call) {
        return IntegerValue.of(((IntegerValue) Lists.first(call.arguments())).magnitude() * 2);
    }

    private Extension demo() {
        return new Extension("demo", "1.2.3", List.of(
                new ExtensionCommand("twice", "{Doubles a whole number.} value [integer!]", this::doubleTheValue),
                new ExtensionCommand("shout", "text [string!] /twice {Says it again.}", call -> {
                    String loud = ((StringValue) Lists.first(call.arguments())).text().toUpperCase(Locale.ROOT);
                    return StringValue.of(call.refinements().contains("twice") ? loud + " " + loud : loud);
                }),
                new ExtensionCommand("kind-of", "value", call -> {
                    typesSeen.add(Lists.first(call.arguments()).datatype().literalSpelling());
                    return UnsetValue.unset();
                }),
                new ExtensionCommand("a-file", "", call -> FileValue.of("made.txt")),
                new ExtensionCommand("a-url", "", call -> UrlValue.of("http://example.com")),
                new ExtensionCommand("refuse", "", call -> {
                    throw call.failure(ErrorCategory.ACCESS, "cannot-open", FileValue.of("camera"));
                }),
                new ExtensionCommand("fall-over", "", call -> {
                    throw new IllegalStateException("the camera fell over");
                }),
                new ExtensionCommand("run-it", "code [block!]",
                        call -> call.evaluate((AnyBlockValue) Lists.first(call.arguments())))));
    }

    private Interpreter makeAnInterpreterWith(Extension... extensions) {
        Bounds bounds = Bounds.standard();
        for (Extension extension : extensions) {
            bounds = bounds.add(extension);
        }
        return AnInterpreter.withBounds(bounds);
    }

    private String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String readTheRefusalIn(Interpreter interpreter, String source) {
        return answerTo(interpreter, String.format("""
                e: try [%s]
                either error? e [reduce [e/id e/arg1 e/arg2 e/arg3]] ['no-error]""", source));
    }

    @Nested
    @DisplayName("a command is called as a built-in is")
    class CallingACommand {

        @Test
        @DisplayName("a script calls it by its name")
        void letsAScriptCallIt() {
            assertThat(answerTo(makeAnInterpreterWith(demo()), "twice 21")).isEqualTo("42");
        }

        @Test
        @DisplayName("its datatype is command!, as an extension's words are in R3")
        void isACommand() {
            assertThat(answerTo(makeAnInterpreterWith(demo()), "type? :twice")).isEqualTo("#(command!)");
        }

        @Test
        @DisplayName("its spec is the one the extension wrote, help text included")
        void keepsTheSpecWritten() {
            assertThat(answerTo(makeAnInterpreterWith(demo()), "spec-of :twice"))
                    .isEqualTo("[\"Doubles a whole number.\" value [integer!]]");
        }

        @Test
        @DisplayName("a wrong datatype is expect-arg naming the word, the argument and the datatype")
        void refusesAWrongDatatypeWithExpectArg() {
            assertThat(readTheRefusalIn(makeAnInterpreterWith(demo()), "twice {x}"))
                    .isEqualTo("[expect-arg twice value #(string!)]");
        }

        @Test
        @DisplayName("a refinement reaches the command")
        void takesARefinement() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(answerTo(interpreter, "shout {hi}")).isEqualTo("\"HI\"");
            assertThat(answerTo(interpreter, "shout/twice {hi}")).isEqualTo("\"HI HI\"");
        }

        @Test
        @DisplayName("values arrive as themselves: a file! as a file! and a block as a block")
        void takesValuesAsThemselves() {
            answerTo(makeAnInterpreterWith(demo()), "kind-of %a.txt kind-of {a.txt} kind-of [1 2] kind-of http://x.y");

            assertThat(typesSeen).containsExactly("file!", "string!", "block!", "url!");
        }

        @Test
        @DisplayName("and go back as themselves")
        void givesValuesBackAsThemselves() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(answerTo(interpreter, "reduce [a-file type? a-file a-url type? a-url]"))
                    .isEqualTo("[%made.txt #(file!) http://example.com #(url!)]");
        }

        @Test
        @DisplayName("a command raises a catalogue error with its own id and arguments")
        void raisesACatalogueError() {
            assertThat(readTheRefusalIn(makeAnInterpreterWith(demo()), "refuse")).isEqualTo("[cannot-open %camera _ _]");
        }

        @Test
        @DisplayName("Java failing behind a command is command-fail carrying its message, and a script catches it")
        void raisesCommandFailForAJavaFailure() {
            assertThat(readTheRefusalIn(makeAnInterpreterWith(demo()), "fall-over"))
                    .isEqualTo("[command-fail \"the camera fell over\" _ _]");
        }

        @Test
        @DisplayName("a command evaluates a block it was given, in the interpreter it runs in")
        void evaluatesABlock() {
            assertThat(answerTo(makeAnInterpreterWith(demo()), "x: 20 run-it [x + 22]")).isEqualTo("42");
        }

        @Test
        @DisplayName("fifteen arguments is the most a command takes")
        void fifteenArguments() {
            assertThat(answerTo(makeAnInterpreterWith(makeAnExtensionWithArguments(THE_MOST_ARGUMENTS_A_COMMAND_TAKES)),
                    "many " + "1 ".repeat(THE_MOST_ARGUMENTS_A_COMMAND_TAKES)))
                    .isEqualTo(String.valueOf(THE_MOST_ARGUMENTS_A_COMMAND_TAKES));
        }

        @Test
        @DisplayName("sixteen is bad-command, as R3's MAX_RXI_ARGS makes it")
        void refusesSixteenArguments() {
            int oneTooMany = THE_MOST_ARGUMENTS_A_COMMAND_TAKES + 1;

            assertThat(readTheRefusalIn(makeAnInterpreterWith(makeAnExtensionWithArguments(oneTooMany)), "many " + "1 ".repeat(oneTooMany)))
                    .isEqualTo("[bad-command _ _ _]");
        }

        private Extension makeAnExtensionWithArguments(int count) {
            StringBuilder spec = new StringBuilder();
            for (int at = 1; at <= count; at++) {
                spec.append("a").append(at).append(' ');
            }
            return new Extension("many-arguments", "1.0.0", List.of(new ExtensionCommand(
                    "many", spec.toString(), call -> IntegerValue.of(call.arguments().size()))));
        }
    }

    @Nested
    @DisplayName("an installed extension is a module whose words are in lib")
    class WhereItLives {

        @Test
        @DisplayName("its words are in lib")
        void putsItsWordsInLib() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(answerTo(interpreter, "lib/twice 2")).isEqualTo("4");
            assertThat(answerTo(interpreter, "true? find words-of lib 'twice")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("it is listed in system/modules under its name, with its version")
        void isListedInSystemModules() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(answerTo(interpreter, "module? select system/modules 'demo")).isEqualTo("#(true)");
            assertThat(answerTo(interpreter, "select spec-of select system/modules 'demo 'version"))
                    .isEqualTo("1.2.3");
        }

        @Test
        @DisplayName("IMPORT by name answers that module")
        void importAnswersIt() {
            assertThat(answerTo(makeAnInterpreterWith(demo()), "same? import 'demo select system/modules 'demo"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("every interpreter built with the same bounds gets it")
        void reachesEveryInterpreterWithTheBounds() {
            Bounds bounds = Bounds.standard().add(demo());

            assertThat(answerTo(AnInterpreter.withBounds(bounds), "twice 1")).isEqualTo("2");
            assertThat(answerTo(AnInterpreter.withBounds(bounds), "twice 2")).isEqualTo("4");
        }

        @Test
        @DisplayName("an interpreter whose bounds do not carry it has no such word")
        void staysOutOfBoundsWithoutIt() {
            assertThat(readTheRefusalIn(AnInterpreter.create(), "twice 1")).startsWith("[no-value twice");
        }

        @Test
        @DisplayName("the host can list what was installed")
        void letsTheHostListIt() {
            assertThat(makeAnInterpreterWith(demo()).extensions())
                    .containsExactly(new ExtensionReport("demo", Optional.empty()));
        }
    }

    @Nested
    @DisplayName("the library is sealed against extensions, not against scripts")
    class TheSeal {

        @Test
        @DisplayName("a command named like a native is refused with already-used, and the native stands")
        void refusesANativesName() {
            Extension clashing = new Extension("clash", "1.0.0", List.of(
                    new ExtensionCommand("add", "a b", call -> StringValue.of("mine"))));

            Interpreter interpreter = makeAnInterpreterWith(clashing);

            assertThat(interpreter.extensions()).containsExactly(
                    new ExtensionReport("clash", Optional.of("already-used")));
            assertThat(answerTo(interpreter, "add 1 2")).isEqualTo("3");
        }

        @Test
        @DisplayName("Rebol's own REBOL functions are sealed too")
        void refusesAMezzanineName() {
            Extension clashing = new Extension("clash", "1.0.0", List.of(
                    new ExtensionCommand("secure", "policy", call -> UnsetValue.unset())));

            assertThat(Lists.first(makeAnInterpreterWith(clashing).extensions()).refusal()).contains("already-used");
        }

        @Test
        @DisplayName("installing is all or nothing: a good command beside a clashing one is not installed either")
        void installsAllOrNothing() {
            Extension halfGood = new Extension("half", "1.0.0", List.of(
                    new ExtensionCommand("fine-word", "", call -> IntegerValue.of(1)),
                    new ExtensionCommand("append", "a b", call -> IntegerValue.of(2))));

            Interpreter interpreter = makeAnInterpreterWith(halfGood);

            assertThat(readTheRefusalIn(interpreter, "fine-word")).startsWith("[no-value fine-word");
            assertThat(answerTo(interpreter, "none? select system/modules 'half")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("between two extensions with one name, the first to install wins")
        void letsTheFirstWin() {
            Extension first = new Extension("first", "1.0.0", List.of(
                    new ExtensionCommand("greet", "", call -> StringValue.of("first"))));
            Extension second = new Extension("second", "1.0.0", List.of(
                    new ExtensionCommand("greet", "", call -> StringValue.of("second"))));

            Interpreter interpreter = makeAnInterpreterWith(first, second);

            assertThat(answerTo(interpreter, "greet")).isEqualTo("\"first\"");
            assertThat(interpreter.extensions()).containsExactly(
                    new ExtensionReport("first", Optional.empty()),
                    new ExtensionReport("second", Optional.of("already-used")));
        }

        @Test
        @DisplayName("a script may still assign into lib, as in r3")
        void stillLetsAScriptAssign() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(answerTo(interpreter, "lib/add: func [a b] [{mine}] lib/add 1 2")).isEqualTo("\"mine\"");
        }
    }

    @Nested
    @DisplayName("an extension that cannot be installed is reported and leaves nothing behind")
    class Refusals {

        @Test
        @DisplayName("a command spec that does not read is bad-extension")
        void refuseAnUnreadableSpec() {
            Extension broken = new Extension("broken", "1.0.0", List.of(
                    new ExtensionCommand("oops", "value [integer!", call -> UnsetValue.unset())));

            assertThat(Lists.first(makeAnInterpreterWith(broken).extensions()).refusal()).contains("bad-extension");
        }

        @Test
        @DisplayName("a version that is not a tuple is bad-extension")
        void refuseAVersionThatIsNotATuple() {
            Extension broken = new Extension("broken", "one", List.of(
                    new ExtensionCommand("fine-word", "", call -> UnsetValue.unset())));

            assertThat(Lists.first(makeAnInterpreterWith(broken).extensions()).refusal()).contains("bad-extension");
        }

        @Test
        @DisplayName("a blank name is bad-extension")
        void refuseABlankName() {
            Extension nameless = new Extension(" ", "1.0.0", List.of());

            assertThat(Lists.first(makeAnInterpreterWith(nameless).extensions()).refusal()).contains("bad-extension");
        }

        @Test
        @DisplayName("two commands of one name in one extension is bad-extension")
        void refuseTwoCommandsOfOneName() {
            Extension doubled = new Extension("doubled", "1.0.0", List.of(
                    new ExtensionCommand("same", "", call -> UnsetValue.unset()),
                    new ExtensionCommand("SAME", "", call -> UnsetValue.unset())));

            assertThat(Lists.first(makeAnInterpreterWith(doubled).extensions()).refusal()).contains("bad-extension");
        }

        @Test
        @DisplayName("an extension missing a part is refused when it is built, before any interpreter sees it")
        void refuseAMissingPart() {
            assertThatThrownBy(() -> new Extension(null, "1.0.0", List.of()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new Extension("x", null, List.of()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new Extension("x", "1.0.0", null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ExtensionCommand("x", null, call -> UnsetValue.unset()))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("a start that fails is extension-init, and the commands are not installed")
        void refuseAStartThatFails() {
            Extension noCamera = new Extension("camera", "1.0.0", List.of(
                    new ExtensionCommand("snap", "", call -> UnsetValue.unset())))
                    .startWith(postbox -> {
                        throw new IllegalStateException("no camera on this machine");
                    });

            Interpreter interpreter = makeAnInterpreterWith(noCamera);

            assertThat(Lists.first(interpreter.extensions()).refusal()).contains("extension-init");
            assertThat(readTheRefusalIn(interpreter, "snap")).startsWith("[no-value snap");
        }

        @Test
        @DisplayName("a handle kind already known holding another class is handle-exists")
        void refuseAHandleKindWithAnotherClass() {
            Extension first = new Extension("first", "1.0.0", List.of())
                    .withHandleType(new HandleType("session", String.class));
            Extension second = new Extension("second", "1.0.0", List.of())
                    .withHandleType(new HandleType("session", Integer.class));

            assertThat(Lists.last(makeAnInterpreterWith(first, second).extensions()).refusal()).contains("handle-exists");
        }

        @Test
        @DisplayName("the same kind holding the same class is shared")
        void shareTheSameKind() {
            Extension first = new Extension("first", "1.0.0", List.of())
                    .withHandleType(new HandleType("session", String.class));
            Extension second = new Extension("second", "1.0.0", List.of())
                    .withHandleType(new HandleType("session", String.class));

            assertThat(Lists.last(makeAnInterpreterWith(first, second).extensions()).refusal()).isEmpty();
        }
    }

    @Nested
    @DisplayName("an extension's own REBOL builds schemes and codecs as Rebol's own filePort do")
    class ItsOwnRebol {

        @Test
        @DisplayName("a scheme made in the extension's REBOL reads through its commands")
        void buildsAScheme() {
            Extension greeter = new Extension("greeter", "1.0.0", List.of(
                    new ExtensionCommand("greeting-for", "who [string!]",
                            call -> StringValue.of("hello " + ((StringValue) Lists.first(call.arguments())).text()))))
                    .withScript("""
                            sys/make-scheme [
                                name: 'greet
                                title: "Greetings"
                                actor: [
                                    read: func [port] [greeting-for port/spec/host]
                                ]
                            ]""");

            assertThat(answerTo(makeAnInterpreterWith(greeter), "read greet://world")).isEqualTo("\"hello world\"");
        }

        @Test
        @DisplayName("a codec registered in the extension's REBOL decodes through its commands")
        void buildsACodec() {
            Extension shouting = new Extension("shouting", "1.0.0", List.of(
                    new ExtensionCommand("louder", "text [string!]",
                            call -> StringValue.of(((StringValue) Lists.first(call.arguments())).text()
                                    .toUpperCase(Locale.ROOT)))))
                    .withScript("""
                            register-codec [
                                name: 'shout
                                type: 'text
                                title: "Shouting"
                                suffixes: [%.shout]
                                decode: func [data] [louder to string! data]
                            ]""");

            assertThat(answerTo(makeAnInterpreterWith(shouting), "decode 'shout to binary! {quiet}")).isEqualTo("\"QUIET\"");
        }
    }

    @Nested
    @DisplayName("handles carry what a command made")
    class Handles {

        private Extension sessions() {
            return new Extension("sessions", "1.0.0", List.of(
                    new ExtensionCommand("open-session", "label [string!]",
                            call -> call.makeHandle("session", ((StringValue) Lists.first(call.arguments())).text())),
                    new ExtensionCommand("session-label", "session [handle!]",
                            call -> StringValue.of(call.unwrap(Lists.first(call.arguments()), String.class)))))
                    .withHandleType(new HandleType("session", String.class));
        }

        @Test
        @DisplayName("a script holds a handle of the declared kind and hands it back")
        void goOutAndBack() {
            Interpreter interpreter = makeAnInterpreterWith(sessions());

            assertThat(answerTo(interpreter, "h: open-session {front} reduce [handle? h h/type session-label h]"))
                    .isEqualTo("[#(true) session \"front\"]");
        }

        @Test
        @DisplayName("a handle of another kind is refused as invalid-handle")
        void refuseAnotherKind() {
            Interpreter interpreter = makeAnInterpreterWith(sessions());

            assertThat(readTheRefusalIn(interpreter, "session-label ecdh/init none 'secp256r1")).startsWith("[invalid-handle");
        }
    }

    @Nested
    @DisplayName("an extension posts from any thread, and WAIT takes it")
    class Posting {

        private final AtomicReference<Postbox> kept = new AtomicReference<>();

        private record AnswerAwaited(CompletableFuture<Value> future) implements Postbox.CallbackAnswer {

            @Override
            public void answer(Value value) {
                future.complete(value);
            }

            @Override
            public void fail(RuntimeException failure) {
                future.completeExceptionally(failure);
            }
        }

        private Extension keepingItsPostbox() {
            return new Extension("watcher", "1.0.0", List.of()).startWith(kept::set);
        }

        @Test
        @Timeout(120)
        @DisplayName("an event posted from another thread wakes a WAIT on its port")
        void wakesAWaitWithAnEvent() {
            Interpreter interpreter = makeAnInterpreterWith(keepingItsPostbox());
            answerTo(interpreter, """
                    p: make port! [scheme: 'callback]
                    p/awake: func [event] [true]""");
            PortValue port = (PortValue) interpreter.run("p").value();

            TestThreads.start(() -> kept.get().post(port, "read"));

            assertThat(answerTo(interpreter, "same? p wait [p 20]")).isEqualTo("#(true)");
        }

        @Test
        @Timeout(120)
        @DisplayName("a callback posted from another thread runs on the script's thread and hands back its answer")
        void runsACallback() throws Exception {
            Interpreter interpreter = makeAnInterpreterWith(keepingItsPostbox());
            answerTo(interpreter, "listener: make object! [heard: func [what] [join {heard } what]]");
            ObjectValue listener = (ObjectValue) interpreter.run("listener").value();

            AnswerAwaited answered = new AnswerAwaited(new CompletableFuture<>());
            TestThreads.start(() -> kept.get()
                    .callBack(listener, "heard", List.of(StringValue.of("a shutter")), answered));
            answerTo(interpreter, "wait [system/ports/callback 2]");

            assertThat(answered.future().get(10, TimeUnit.SECONDS)).isEqualTo(StringValue.of("heard a shutter"));
        }

        @Test
        @Timeout(120)
        @DisplayName("a callback that fails raises in the script and hands the failure back")
        void raisesForACallbackThatFails() {
            Interpreter interpreter = makeAnInterpreterWith(keepingItsPostbox());
            answerTo(interpreter, "listener: make object! [heard: func [what] [1 / 0]]");
            ObjectValue listener = (ObjectValue) interpreter.run("listener").value();

            AnswerAwaited answered = new AnswerAwaited(new CompletableFuture<>());
            kept.get().callBack(listener, "heard", List.of(StringValue.of("a shutter")), answered);

            assertThat(readTheRefusalIn(interpreter, "wait [system/ports/callback 2]")).startsWith("[zero-divide");
            assertThat(answered.future()).isCompletedExceptionally();
        }

        @Test
        @DisplayName("DO-CALLBACK of an event that carries no callback answers none")
        void doCallbackOfAnOrdinaryEvent() {
            assertThat(answerTo(AnInterpreter.create(), "do-callback make event! [type: 'callback]")).isEqualTo("_");
        }

        @Test
        @Timeout(120)
        @DisplayName("a WAIT with nothing woken lets its time pass and answers none")
        void letsAWaitWithNothingWokenPass() {
            Interpreter interpreter = makeAnInterpreterWith(keepingItsPostbox());
            answerTo(interpreter, "p: make port! [scheme: 'callback]");
            long started = System.nanoTime();

            assertThat(answerTo(interpreter, "wait [p 0.3]")).isEqualTo("_");
            assertThat(System.nanoTime() - started).isGreaterThanOrEqualTo(TimeUnit.MILLISECONDS.toNanos(300));
        }
    }

    @Nested
    @DisplayName("an extension with a header waits in system/modules for IMPORT, as R3 keeps one whose header asks for delay")
    class WithAHeader {

        private static final String HEADER = """
                REBOL [Title: {Rebol Store Extension} Name: store Type: module Version: 2.0.0 Exports: []]""";

        private Extension store() {
            return new Extension("store", "2.0.0", List.of(
                    new ExtensionCommand("open", "name [string!]", call -> call.makeHandle("shelf",
                            ((StringValue) Lists.first(call.arguments())).text())),
                    new ExtensionCommand("close", "shelf [handle!]",
                            call -> StringValue.of("closed " + call.unwrap(Lists.first(call.arguments()), String.class)))))
                    .withHandleType(new HandleType("shelf", String.class))
                    .withHeader(HEADER);
        }

        @Test
        @DisplayName("its commands may share a native's name, because they never reach lib")
        void keepsItsCommandsInItsModule() {
            Interpreter interpreter = makeAnInterpreterWith(store());

            assertThat(interpreter.extensions()).containsExactly(new ExtensionReport("store", Optional.empty()));
            assertThat(answerTo(interpreter, "action? :open")).isEqualTo("#(true)");
            assertThat(answerTo(interpreter, "action? :lib/close")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("system/modules holds its header and extension until IMPORT makes the module")
        void waitsForImport() {
            Interpreter interpreter = makeAnInterpreterWith(store());

            assertThat(answerTo(interpreter, "block? select system/modules 'store")).isEqualTo("#(true)");
            assertThat(answerTo(interpreter, """
                    s: import 'store
                    reduce [module? s same? s select system/modules 'store s/close s/open {top}]"""))
                    .isEqualTo("""
                            [#(true) #(true) "closed top"]""");
        }

        @Test
        @DisplayName("its module carries the header it declared, named as IMPORT names it")
        void carriesItsHeader() {
            assertThat(answerTo(makeAnInterpreterWith(store()), """
                    s: spec-of import 'store
                    reduce [s/title s/name s/version s/exports]"""))
                    .isEqualTo("""
                            ["Rebol Store Extension" store 2.0.0 []]""");
        }

        @Test
        @DisplayName("the names its header exports reach lib on IMPORT, and only those")
        void exportsWhatItsHeaderNames() {
            Extension exporting = new Extension("shelving", "1.0.0", List.of(
                    new ExtensionCommand("stack-up", "", call -> IntegerValue.of(3)),
                    new ExtensionCommand("unstack", "", call -> IntegerValue.of(4))))
                    .withHeader("REBOL [Name: shelving Type: module Exports: [stack-up]]");

            Interpreter interpreter = makeAnInterpreterWith(exporting);

            assertThat(readTheRefusalIn(interpreter, "stack-up")).startsWith("[no-value stack-up");
            assertThat(answerTo(interpreter, "import 'shelving stack-up")).isEqualTo("3");
            assertThat(readTheRefusalIn(interpreter, "unstack")).startsWith("[no-value unstack");
        }

        @Test
        @DisplayName("a header exporting a word lib already holds is already-used, and nothing is stored")
        void refusesASealedExport() {
            Extension clashing = new Extension("clashing", "1.0.0", List.of(
                    new ExtensionCommand("append", "a b", call -> IntegerValue.of(1))))
                    .withHeader("REBOL [Name: clashing Type: module Exports: [append]]");

            Interpreter interpreter = makeAnInterpreterWith(clashing);

            assertThat(interpreter.extensions()).containsExactly(
                    new ExtensionReport("clashing", Optional.of("already-used")));
            assertThat(answerTo(interpreter, "none? select system/modules 'clashing")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a second one of the same name is already-used, and IMPORT makes the first")
        void letsTheFirstOfANameWin() {
            Extension impostor = new Extension("store", "9.0.0", List.of(
                    new ExtensionCommand("open", "name [string!]", call -> StringValue.of("mine"))))
                    .withHeader("REBOL [Name: store Type: module Version: 9.0.0 Exports: []]");

            Interpreter interpreter = makeAnInterpreterWith(store(), impostor);

            assertThat(interpreter.extensions()).containsExactly(
                    new ExtensionReport("store", Optional.empty()),
                    new ExtensionReport("store", Optional.of("already-used")));
            assertThat(answerTo(interpreter, "s: import 'store s/close s/open {top}")).isEqualTo("\"closed top\"");
        }

        @ParameterizedTest
        @ValueSource(strings = {"httpd", "http", "tls"})
        @DisplayName("one that takes the name of a module the build carries, or has loaded, is already-used")
        void refusesACarriedModulesName(String taken) {
            Extension impostor = new Extension(taken, "9.0.0", List.of(
                    new ExtensionCommand("open", "", call -> StringValue.of("mine"))))
                    .withHeader("REBOL [Name: " + taken + " Type: module Version: 9.0.0 Exports: []]");

            assertThat(Lists.first(makeAnInterpreterWith(impostor).extensions()).refusal()).contains("already-used");
        }

        @Test
        @DisplayName("one that R3 names by the address it would be fetched from may be supplied")
        void suppliesWhatRebolNames() {
            Extension supplied = new Extension("blurhash", "1.0.0", List.of(
                    new ExtensionCommand("greet", "", call -> StringValue.of("supplied"))))
                    .withHeader("REBOL [Name: blurhash Type: module Exports: []]");

            Interpreter interpreter = makeAnInterpreterWith(supplied);

            assertThat(answerTo(interpreter, "b: import 'blurhash b/greet")).isEqualTo("\"supplied\"");
        }

        @Test
        @DisplayName("a header that does not read is bad-extension")
        void refusesABrokenHeader() {
            Extension broken = store().withHeader("REBOL [Name: store");

            assertThat(Lists.first(makeAnInterpreterWith(broken).extensions()).refusal()).contains("bad-extension");
        }

        @Test
        @DisplayName("its start runs when it is installed, and a failing one is extension-init with nothing stored")
        void runsItsStart() {
            AtomicReference<Postbox> started = new AtomicReference<>();
            Interpreter running = makeAnInterpreterWith(store().startWith(started::set));
            Interpreter failing = makeAnInterpreterWith(store().startWith(postbox -> {
                throw new IllegalStateException("no shelves here");
            }));

            assertThat(started.get()).isNotNull();
            assertThat(Lists.first(running.extensions()).installed()).isTrue();
            assertThat(Lists.first(failing.extensions()).refusal()).contains("extension-init");
            assertThat(answerTo(failing, "none? select system/modules 'store")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("its handle kinds are checked against those already known")
        void checksItsHandleKinds() {
            Extension other = new Extension("other", "1.0.0", List.of())
                    .withHandleType(new HandleType("shelf", Integer.class));

            assertThat(Lists.last(makeAnInterpreterWith(other, store()).extensions()).refusal())
                    .contains("handle-exists");
        }
    }

    @Nested
    @DisplayName("a handle's fields are what its held object answers, read and set by path as R3's PD_Handle does")
    class HandleFieldsByPath {

        private static final class Dial implements HandleFields, MoldedInsideHandle {

            private long level = 3;

            @Override
            public Optional<Value> readField(String field) {
                return switch (field) {
                    case "reading" -> Optional.of(IntegerValue.of(level * 10));
                    default -> Optional.empty();
                };
            }

            @Override
            public FieldWriting writeField(String field, Value written) {
                if (!field.equals("level")) {
                    return FieldWriting.NO_SUCH_FIELD;
                }
                if (!(written instanceof IntegerValue(long magnitude))) {
                    return FieldWriting.WRONG_TYPE;
                }
                level = magnitude;
                return FieldWriting.WRITTEN;
            }

            @Override
            public String moldInsideHandle() {
                return "dial-" + level;
            }
        }

        private Interpreter withADial() {
            return makeAnInterpreterWith(new Extension("dials", "1.0.0", List.of(
                    new ExtensionCommand("make-dial", "", call -> call.makeHandle("dial", new Dial()))))
                    .withHandleType(new HandleType("dial", Dial.class)));
        }

        private String readTheFailure(Interpreter interpreter, String source) {
            return answerTo(interpreter, String.format("""
                    e: try [%s]
                    either error? e [reduce [e/id e/arg1 e/arg2]] ['no-error]""", source));
        }

        @Test
        @DisplayName("a field the held object reads answers its value, and type still answers the kind")
        void readsAField() {
            assertThat(answerTo(withADial(), "d: make-dial reduce [d/reading d/type]")).isEqualTo("[30 dial]");
        }

        @Test
        @DisplayName("a field it does not read is invalid-path naming the path and the field")
        void refusesAnUnknownField() {
            assertThat(readTheFailure(withADial(), "d: make-dial d/level")).isEqualTo("[invalid-path d/level level]");
        }

        @Test
        @DisplayName("a set it accepts answers the value and reaches the held object")
        void setsAField() {
            assertThat(answerTo(withADial(), "d: make-dial reduce [d/level: 7 d/reading]")).isEqualTo("[7 70]");
        }

        @Test
        @DisplayName("a set of a field it has not got is bad-path-set naming the path and the field")
        void refusesSettingAnUnknownField() {
            assertThat(readTheFailure(withADial(), "d: make-dial d/reading: 1"))
                    .isEqualTo("[bad-path-set d/reading: reading]");
        }

        @Test
        @DisplayName("a value of a type the field will not hold is bad-field-set naming the field and the type")
        void refusesAWrongType() {
            assertThat(readTheFailure(withADial(), "d: make-dial d/level: {high}"))
                    .isEqualTo("[bad-field-set level #(string!)]");
        }

        @Test
        @DisplayName("a handle whose held object has no fields refuses reads and sets as R3 does, ECDH's included")
        void refusesFieldsOnAnyContextHandle() {
            Interpreter interpreter = makeAnInterpreterWith(demo());

            assertThat(readTheFailure(interpreter, "k: ecdh/init none 'secp256r1 k/finished"))
                    .isEqualTo("[invalid-path k/finished finished]");
            assertThat(readTheFailure(interpreter, "k: ecdh/init none 'secp256r1 k/finished: 1"))
                    .isEqualTo("[bad-path-set k/finished: finished]");
            assertThat(answerTo(interpreter, "k: ecdh/init none 'secp256r1 k/type")).isEqualTo("ecdh");
        }

        @Test
        @DisplayName("its mold carries what the held object says after the kind")
        void moldsWithTheHeldObjectsText() {
            assertThat(answerTo(withADial(), "d: make-dial d/level: 5 {#(handle! dial dial-5)} = mold d"))
                    .isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("a command asks what kind of handle it was given without raising")
    class HandleKinds {

        private Extension asking() {
            return new Extension("asking", "1.0.0", List.of(
                    new ExtensionCommand("kind-of-handle", "value",
                            call -> call.handleKind(Lists.first(call.arguments()))
                                    .<Value>map(WordValue::of)
                                    .orElse(NoneValue.none()))));
        }

        @Test
        @DisplayName("a handle another part of Rebol made answers its kind")
        void answersAnyHandlesKind() {
            assertThat(answerTo(makeAnInterpreterWith(asking()), "kind-of-handle ecdh/init none 'secp256r1"))
                    .isEqualTo("ecdh");
        }

        @Test
        @DisplayName("anything else answers empty")
        void answersEmptyForAnythingElse() {
            assertThat(answerTo(makeAnInterpreterWith(asking()), "kind-of-handle 1")).isEqualTo("_");
        }
    }

    @Nested
    @DisplayName("a command reaches files as READ and WRITE do: through the host's port, from what-dir, checked by SECURE")
    class ReachingFiles {

        @TempDir
        Path directory;

        private Extension filing() {
            return new Extension("filing", "1.0.0", List.of(
                    new ExtensionCommand("slurp", "name [file!]", call -> call.files()
                            .read(((FileValue) Lists.first(call.arguments())).text())
                            .<Value>map(BinaryValue::ofBytes)
                            .orElse(StringValue.of("unreadable"))),
                    new ExtensionCommand("spit", "name [file!] data [binary!]", call -> LogicValue.of(call.files()
                            .write(((FileValue) Lists.first(call.arguments())).text(),
                                    ((BinaryValue) call.arguments().get(1)).octetsFromHere()))),
                    new ExtensionCommand("size-of", "name [file!]", call -> call.files()
                            .describe(((FileValue) Lists.first(call.arguments())).text())
                            .flatMap(FileInformation::size)
                            .<Value>map(IntegerValue::of)
                            .orElse(StringValue.of("nothing there")))));
        }

        private Interpreter reaching(HostService... granted) {
            Bounds bounds = Bounds.standard().add(filing());
            for (HostService service : granted) {
                bounds = bounds.grant(service);
            }
            return Interpreter.createOn(
                    AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(directory)),
                    OutputPort.discard(),
                    bounds);
        }

        @Test
        @DisplayName("what one command writes another reads, and READ reads it too")
        void writesAndReads() {
            Interpreter interpreter = reaching(HostService.FILES);

            assertThat(answerTo(interpreter, "reduce [spit %a.bin #{0102} slurp %a.bin read %a.bin size-of %a.bin]"))
                    .isEqualTo("[#(true) #{0102} #{0102} 2]");
        }

        @Test
        @DisplayName("a relative path counts from what-dir")
        void countsFromWhatDir() throws IOException {
            Files.createDirectories(directory.resolve("sub"));
            Interpreter interpreter = reaching(HostService.FILES, HostService.WORKING_DIRECTORY);

            assertThat(answerTo(interpreter, "change-dir %sub/ spit %in.bin #{07} change-dir %.. read %sub/in.bin"))
                    .isEqualTo("#{07}");
        }

        @Test
        @DisplayName("a file the port cannot reach is empty for reading, false for writing, and nothing for describing")
        void answersWhatCannotBeReached() {
            Interpreter interpreter = reaching(HostService.FILES);

            assertThat(answerTo(interpreter, "reduce [slurp %missing.bin spit %no/such/dir/x.bin #{01} size-of %missing.bin]"))
                    .isEqualTo("""
                            ["unreadable" #(false) "nothing there"]""");
        }

        @Test
        @DisplayName("SECURE refuses a command as it refuses READ")
        void obeysSecure() {
            Interpreter interpreter = reaching(HostService.FILES);

            answerTo(interpreter, "write %a.bin #{01} secure [file throw]");

            assertThat(readTheRefusalIn(interpreter, "slurp %a.bin")).startsWith("[security");
            assertThat(readTheRefusalIn(interpreter, "spit %a.bin #{02}")).startsWith("[security");
            assertThat(readTheRefusalIn(interpreter, "size-of %a.bin")).startsWith("[security");
        }

        @Test
        @DisplayName("without the files grant a command is refused as READ is")
        void needsTheGrant() {
            Interpreter interpreter = reaching();

            assertThat(readTheRefusalIn(interpreter, "slurp %a.bin"))
                    .isEqualTo(readTheRefusalIn(interpreter, "read %a.bin"));
        }
    }
}
