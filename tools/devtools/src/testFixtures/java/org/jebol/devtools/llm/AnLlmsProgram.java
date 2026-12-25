package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

public final class AnLlmsProgram implements AutoCloseable {

    public static final String NEWEST_WITH_HANDSHAKE = "2025-11-25";
    public static final String WITHOUT_HANDSHAKE = "2026-07-28";

    private static final int LONGEST_WAIT = 120;
    private static final String PROTOCOL = "io.modelcontextprotocol/";

    private final OutputStream asking;
    private final Closeable whatEndsAsking;
    private final BufferedReader answers;
    private final Map<Integer, CompletableFuture<Message>> awaited = new ConcurrentHashMap<>();
    private final List<Message> unasked = new CopyOnWriteArrayList<>();
    private final BlockingQueue<Message> toldUnasked = new LinkedBlockingQueue<>();
    private final CompletableFuture<String> notAMessage = new CompletableFuture<>();
    private final CompletableFuture<Void> over = new CompletableFuture<>();
    private Optional<String> versionInEachRequest = Optional.empty();
    private int asked;
    private boolean hasEndedAsking;

    public AnLlmsProgram(OutputStream asking, InputStream answering) {
        this(asking, answering, asking);
    }

    public AnLlmsProgram(OutputStream asking, InputStream answering, Closeable whatEndsAsking) {
        this.asking = asking;
        this.whatEndsAsking = whatEndsAsking;
        this.answers = new BufferedReader(new InputStreamReader(answering, StandardCharsets.UTF_8));
        Thread.ofPlatform().daemon().name("an-llms-program").start(this::hear);
    }

    private void hear() {
        try {
            for (String line = answers.readLine(); line != null; line = answers.readLine()) {
                hear(line);
            }
        } catch (IOException closed) {
            unasked.add(Message.empty().with("closed", closed.toString()));
        }
        awaited.values().forEach(each -> each.completeExceptionally(new IOException("the server ended")));
        over.complete(null);
    }

    private void hear(String line) {
        try {
            Message message = Message.read(line);
            message.number("id").ifPresentOrElse(id -> answerTo(id).complete(message), () -> {
                unasked.add(message);
                toldUnasked.add(message);
            });
        } catch (IllegalArgumentException unread) {
            notAMessage.complete(line);
        }
    }

    private CompletableFuture<Message> answerTo(int id) {
        return awaited.computeIfAbsent(id, unanswered -> new CompletableFuture<>());
    }

    public Message shakeHands(String version) {
        Message answer = ask("initialize", Message.empty()
                .with("protocolVersion", version)
                .with("capabilities", Message.empty())
                .with("clientInfo", describeSelf()));
        say("""
                {"jsonrpc":"2.0","method":"notifications/initialized"}""");
        return answer;
    }

    public AnLlmsProgram sayingItsVersionEachTime(String version) {
        versionInEachRequest = Optional.of(version);
        return this;
    }

    private static Message describeSelf() {
        return Message.empty().with("name", "test").with("version", "1");
    }

    public CompletableFuture<Message> send(String method, Message params) {
        asked++;
        Message sent = versionInEachRequest.map(version -> params.with("_meta", Message.empty()
                .with(PROTOCOL + "protocolVersion", version)
                .with(PROTOCOL + "clientCapabilities", Message.empty())
                .with(PROTOCOL + "clientInfo", describeSelf()))).orElse(params);
        say(Message.empty().with("jsonrpc", "2.0").with("id", asked).with("method", method)
                .with("params", sent).write());
        return answerTo(asked);
    }

    public int lastRequest() {
        return asked;
    }

    public void say(String line) {
        try {
            asking.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            asking.flush();
        } catch (IOException gone) {
            throw new UncheckedIOException(gone);
        }
    }

    public Message ask(String method, Message params) {
        Message answer = await(method, send(method, params));
        assertThat(answer.fields()).as(answer.write()).doesNotContainKey("error");
        return answer.part("result");
    }

    public Message refusalOf(String method, Message params) {
        Message answer = await(method, send(method, params));
        assertThat(answer.fields()).as(answer.write()).containsKey("error");
        return answer.part("error");
    }

    private Message await(String what, CompletableFuture<Message> answer) {
        try {
            return answer.get(LONGEST_WAIT, TimeUnit.SECONDS);
        } catch (TimeoutException unanswered) {
            throw new AssertionError(what + " was not answered in " + LONGEST_WAIT + " seconds; also said: "
                    + unasked.stream().map(Message::write).toList()
                    + (notAMessage.isDone() ? " and " + notAMessage.join() : ""), unanswered);
        } catch (InterruptedException | ExecutionException ended) {
            throw new IllegalStateException(ended);
        }
    }

    public String use(String tool, Message arguments) {
        Message result = askTool(tool, arguments);
        String said = readText(result);
        assertThat(result.isSet("isError")).as(tool + " said: " + said).isFalse();
        return said;
    }

    public String use(String tool) {
        return use(tool, Message.empty());
    }

    public String failureOf(String tool, Message arguments) {
        Message result = askTool(tool, arguments);
        String said = readText(result);
        assertThat(result.isSet("isError")).as(tool + " said: " + said).isTrue();
        return said;
    }

    private Message askTool(String tool, Message arguments) {
        return ask("tools/call", Message.empty().with("name", tool).with("arguments", arguments));
    }

    private static String readText(Message result) {
        return result.parts("content").stream()
                .map(each -> each.text("text").orElseThrow())
                .collect(Collectors.joining("\n"));
    }

    public Message awaitUnasked() {
        try {
            Message told = toldUnasked.poll(LONGEST_WAIT, TimeUnit.SECONDS);
            assertThat(told).as("what the server says without being asked").isNotNull();
            return told;
        } catch (InterruptedException ended) {
            throw new IllegalStateException(ended);
        }
    }

    public List<Message> everythingUnasked() {
        return unasked;
    }

    public void assertOnlyMessagesWereWritten() {
        assertThat(notAMessage.getNow("")).isEmpty();
    }

    @Override
    public void close() throws IOException {
        if (!hasEndedAsking) {
            hasEndedAsking = true;
            whatEndsAsking.close();
        }
    }

    public void awaitEnd() {
        over.orTimeout(LONGEST_WAIT, TimeUnit.SECONDS).join();
    }
}
