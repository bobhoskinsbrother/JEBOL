package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.debug.dap.Wire;
import dev.jebol.devtools.Manual;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;
import static dev.jebol.devtools.llm.AnLlmsProgram.WITHOUT_HANDSHAKE;

@Timeout(60)
class TheToolServerSpeaksBothFormsTest {

    private static final Message NOTHING = Message.empty();

    private final CountDownLatch waitingBegan = new CountDownLatch(1);
    private final CountDownLatch waitingWasStopped = new CountDownLatch(1);
    private final CountDownLatch mayFinish = new CountDownLatch(1);
    private final CompletableFuture<Void> served = new CompletableFuture<>();
    private AnLlmsProgram program;
    private volatile Optional<String> whyGreetIsOff = Optional.empty();

    @BeforeEach
    void startServer() throws IOException {
        Tool greet = Tool.named("greet", "Greet someone", "Greets whoever is named.")
                .taking(Argument.text("name", "Who to greet"))
                .taking(Argument.wholeNumber("times", "How often").orLeftOut())
                .taking(Argument.oneOf("tone", "How", "warm", "cold").orLeftOut())
                .onlyReading()
                .unless(given -> whyGreetIsOff)
                .doing(given -> ("hello " + given.text("name").orElseThrow() + "\n")
                        .repeat(given.number("times").orElse(1)));
        Tool refuse = Tool.named("refuse", "Refuse", "Never does what it is asked.")
                .doing(given -> {
                    throw new ToolFailed("there is nothing to do");
                });
        Tool wait = Tool.named("wait", "Wait", "Waits until it may finish.").doing(this::waitUntilAllowed);
        Wire wire = Wire.connect();
        program = new AnLlmsProgram(wire.editors().getOutputStream(), wire.editors().getInputStream(),
                wire.editors()::shutdownOutput);
        ToolServer server = new ToolServer("3.22.5", "Reads as a guide.", List.of(greet, refuse, wait),
                Manual.carried());
        Thread.ofPlatform().daemon().start(() -> {
            try (Socket ours = wire.jebols()) {
                server.serve(ours.getInputStream(), ours.getOutputStream());
                served.complete(null);
            } catch (IOException | RuntimeException failed) {
                served.completeExceptionally(failed);
            }
        });
    }

    @AfterEach
    void stopServer() throws IOException {
        mayFinish.countDown();
        program.assertOnlyMessagesWereWritten();
        program.close();
        served.join();
    }

    private String waitUntilAllowed(Message given) {
        waitingBegan.countDown();
        try {
            mayFinish.await();
            return "finished";
        } catch (InterruptedException stopped) {
            waitingWasStopped.countDown();
            throw new ToolFailed("stopped");
        }
    }

    private static Message greeting(String name) {
        return Message.empty().with("name", name);
    }

    private static Message callOf(String tool, Message arguments) {
        return Message.empty().with("name", tool).with("arguments", arguments);
    }

    @ParameterizedTest
    @CsvSource({"2025-11-25, 2025-11-25", "2025-06-18, 2025-06-18", "2024-11-05, 2024-11-05",
        "2025-03-26, 2025-11-25", "1999-01-01, 2025-11-25", "2026-07-28, 2025-11-25"})
    @DisplayName("a handshake is answered with the version asked for, or the newest that has a handshake")
    void aHandshakeChoosesAVersion(String wanted, String given) {
        Message answer = program.shakeHands(wanted);

        assertThat(answer.text("protocolVersion")).contains(given);
        assertThat(answer.part("capabilities").fields()).containsOnlyKeys("tools", "resources");
        assertThat(answer.part("serverInfo").text("name")).contains("jebol");
        assertThat(answer.part("serverInfo").text("version")).contains("3.22.5");
        assertThat(answer.text("instructions")).contains("Reads as a guide.");
    }

    @Test
    @DisplayName("after a handshake the tools are listed and used, with nothing in the answers that came later")
    void usesToolsAfterAHandshake() {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);

        Message listed = program.ask("tools/list", NOTHING);

        assertThat(listed.fields()).containsOnlyKeys("tools");
        assertThat(listed.parts("tools")).extracting(each -> each.text("name").orElseThrow())
                .containsExactly("greet", "refuse", "wait");
        assertThat(program.use("greet", greeting("Ada"))).isEqualTo("hello Ada\n");
        assertThat(program.ask("tools/call", callOf("greet", greeting("Ada"))).fields())
                .doesNotContainKeys("resultType", "_meta");
    }

    @Test
    @DisplayName("a tool says what it takes, which of it is needed, and that it changes nothing")
    void aToolIsDescribed() {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);

        Message greet = program.ask("tools/list", NOTHING).parts("tools").getFirst();

        assertThat(greet.text("title")).contains("Greet someone");
        assertThat(greet.text("description")).contains("Greets whoever is named.");
        assertThat(greet.part("inputSchema")).extracting(Message::write).isEqualTo("""
                {"type":"object","properties":{\
                "name":{"type":"string","description":"Who to greet"},\
                "times":{"type":"integer","description":"How often"},\
                "tone":{"type":"string","description":"How","enum":["warm","cold"]}},\
                "required":["name"],"additionalProperties":false}""");
        assertThat(greet.part("annotations").isSet("readOnlyHint")).isTrue();
    }

    @Test
    @DisplayName("a program that says its version in each request needs no handshake")
    void eachRequestCanStandAlone() {
        program.sayingItsVersionEachTime(WITHOUT_HANDSHAKE);

        Message found = program.ask("server/discover", NOTHING);
        assertThat(found.texts("supportedVersions")).containsExactly(WITHOUT_HANDSHAKE);
        assertThat(found.text("instructions")).contains("Reads as a guide.");
        Message listed = program.ask("tools/list", NOTHING);
        assertThat(listed.parts("tools")).hasSize(3);
        assertThat(listed.number("ttlMs")).isPresent();
        assertThat(listed.text("cacheScope")).contains("public");
        Message used = program.ask("tools/call", callOf("greet", greeting("Ada")));
        assertThat(List.of(found, listed, used)).allSatisfy(result -> {
            assertThat(result.text("resultType")).contains("complete");
            assertThat(result.part("_meta").part("io.modelcontextprotocol/serverInfo").text("name"))
                    .contains("jebol");
        });
    }

    @ParameterizedTest
    @CsvSource({NEWEST_WITH_HANDSHAKE + ", -32002", WITHOUT_HANDSHAKE + ", -32602"})
    @DisplayName("the manual's pages are resources, in the order of its menu, and one that is not there is refused")
    void givesTheManual(String version, int notFound) {
        if (version.equals(WITHOUT_HANDSHAKE)) {
            program.sayingItsVersionEachTime(version);
        } else {
            program.shakeHands(version);
        }

        List<Message> pages = program.ask("resources/list", NOTHING).parts("resources");
        assertThat(pages).extracting(page -> page.text("uri").orElseThrow())
                .startsWith("jebol://manual/index", "jebol://manual/start/download", "jebol://manual/debugging/llm",
                        "jebol://manual/debugging/feedback")
                .contains("jebol://manual/language/dialects", "jebol://manual/start/running")
                .doesNotHaveDuplicates();
        assertThat(pages).allSatisfy(page -> {
            Message read = program.ask("resources/read", NOTHING.with("uri", page.text("uri").orElseThrow()))
                    .parts("contents").getFirst();
            assertThat(read.text("mimeType")).contains("text/markdown");
            assertThat(read.text("uri")).isEqualTo(page.text("uri"));
            assertThat(read.text("text").orElseThrow()).startsWith("# ").doesNotContain("</", "&lt;");
        });
        assertThat(program.ask("resources/templates/list", NOTHING).parts("resourceTemplates")).isEmpty();
        Message refused = program.refusalOf("resources/read", NOTHING.with("uri", "jebol://manual/nowhere"));
        assertThat(refused.number("code")).hasValue(notFound);
        assertThat(refused.part("data").text("uri")).contains("jebol://manual/nowhere");
    }

    @Test
    @DisplayName("a version the server does not have is refused with those it has")
    void anUnknownVersionIsRefused() {
        program.sayingItsVersionEachTime("2031-01-01");

        Message refused = program.refusalOf("tools/list", NOTHING);

        assertThat(refused.number("code")).hasValue(-32022);
        assertThat(refused.part("data").texts("supported")).contains(WITHOUT_HANDSHAKE);
        assertThat(refused.part("data").text("requested")).contains("2031-01-01");
    }

    @Test
    @DisplayName("a request that names no version before any handshake is refused, and a ping is answered")
    void aVersionIsNeeded() {
        assertThat(program.refusalOf("tools/list", NOTHING).number("code")).hasValue(-32602);
        assertThat(program.ask("ping", NOTHING).fields()).isEmpty();
    }

    @Test
    @DisplayName("a method, a tool and a line that are not there or cannot be read are errors of the protocol")
    void whatMakesNoSenseIsAnError() {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(program.refusalOf("prompts/list", NOTHING).number("code")).hasValue(-32601);
        Message noTool = program.refusalOf("tools/call", callOf("dance", NOTHING));
        assertThat(noTool.number("code")).hasValue(-32602);
        assertThat(noTool.text("message")).contains("there is no tool dance");
        program.say("not a message");
        program.say("[]");
        assertThat(program.ask("ping", NOTHING).fields()).isEmpty();
        assertThat(program.everythingUnasked()).hasSize(2)
                .allSatisfy(each -> assertThat(each.part("error").number("code")).hasValue(-32700));
    }

    @Test
    @DisplayName("a request keeps the id it was sent with, a text or a large number")
    void idsAreKept() {
        program.say("""
                {"jsonrpc":"2.0","id":"first","method":"ping"}""");
        program.say("""
                {"jsonrpc":"2.0","id":4102444800000,"method":"ping"}""");
        program.ask("ping", NOTHING);

        assertThat(program.everythingUnasked()).extracting(each -> each.fields().get("id"))
                .containsExactly("first", 4102444800000L);
    }

    @Test
    @DisplayName("a tool that fails says why in its answer, which is not an error of the protocol")
    void aFailedToolSaysWhy() {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(program.failureOf("refuse", NOTHING)).isEqualTo("there is nothing to do");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{} | greet needs name: Who to greet",
        "{\"name\":3} | name is text",
        "{\"name\":\"Ada\",\"times\":\"two\"} | times is a whole number",
        "{\"name\":\"Ada\",\"tone\":\"loud\"} | tone is one of warm, cold",
        "{\"name\":\"Ada\",\"nmae\":\"Bob\"} | greet does not take nmae. It takes name, times, tone",
    })
    @DisplayName("what a tool was given wrongly is told in its answer, so it can be asked again")
    void wrongArgumentsAreTold(String givenAndTold) {
        String[] both = givenAndTold.split(" \\| ");
        program.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(program.failureOf("greet", Message.read(both[0]))).isEqualTo(both[1]);
    }

    @Test
    @DisplayName("while one tool works the others are answered")
    void toolsWorkAtOnce() throws Exception {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);
        CompletableFuture<Message> waiting = program.send("tools/call", callOf("wait", NOTHING));
        waitingBegan.await();

        assertThat(program.use("greet", greeting("Ada"))).isEqualTo("hello Ada\n");
        assertThat(waiting).isNotDone();
        mayFinish.countDown();

        assertThat(waiting.join().part("result").parts("content").getFirst().text("text")).contains("finished");
    }

    @Test
    @DisplayName("a request that is cancelled stops its tool and is not answered")
    void aCancelledRequestStops() throws Exception {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);
        CompletableFuture<Message> waiting = program.send("tools/call", callOf("wait", NOTHING));
        waitingBegan.await();

        program.say(Message.empty().with("jsonrpc", "2.0").with("method", "notifications/cancelled")
                .with("params", Message.empty().with("requestId", program.lastRequest())).write());

        waitingWasStopped.await();
        program.close();
        program.awaitEnd();
        assertThat(waiting).isCompletedExceptionally();
    }

    @Test
    @DisplayName("closing the input stops the tools that are working and ends the server")
    void closingTheInputEndsTheServer() throws Exception {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);
        program.send("tools/call", callOf("wait", NOTHING));
        waitingBegan.await();

        program.close();

        waitingWasStopped.await();
        served.join();
    }

    @Test
    @DisplayName("a tool that is turned off is not listed and is refused with why, and the program is told that the list has changed")
    void aToolCanBeTurnedOff() {
        Message answer = program.shakeHands(NEWEST_WITH_HANDSHAKE);
        assertThat(answer.part("capabilities").part("tools").isSet("listChanged")).isTrue();
        assertThat(program.ask("tools/list", NOTHING).parts("tools")).hasSize(3);

        whyGreetIsOff = Optional.of("greeting is turned off");

        assertThat(program.failureOf("greet", greeting("Ada"))).isEqualTo("greeting is turned off");
        assertThat(program.everythingUnasked()).extracting(each -> each.text("method").orElseThrow())
                .containsExactly("notifications/tools/list_changed");
        assertThat(program.ask("tools/list", NOTHING).parts("tools"))
                .extracting(each -> each.text("name").orElseThrow()).containsExactly("refuse", "wait");
        assertThat(program.failureOf("refuse", NOTHING)).isEqualTo("there is nothing to do");
        assertThat(program.everythingUnasked()).hasSize(1);
    }

    @Test
    @DisplayName("a program that uses no tool is told of one that is turned on, since it may have none to use")
    void isToldWithoutAsking() {
        program.shakeHands(NEWEST_WITH_HANDSHAKE);
        whyGreetIsOff = Optional.of("greeting is turned off");
        assertThat(program.ask("tools/list", NOTHING).parts("tools")).hasSize(2);

        whyGreetIsOff = Optional.empty();

        assertThat(program.awaitUnasked().text("method")).contains("notifications/tools/list_changed");
        assertThat(program.ask("tools/list", NOTHING).parts("tools")).hasSize(3);
    }
}
