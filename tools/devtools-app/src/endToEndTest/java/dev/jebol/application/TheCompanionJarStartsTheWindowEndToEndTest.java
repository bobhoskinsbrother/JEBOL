package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(90)
class TheCompanionJarStartsTheWindowEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Pattern ADDRESS = Pattern.compile("http://[^ ]+");

    @TempDir
    Path scratch;

    private Path copyJar(String property, String name) throws IOException {
        return Files.copy(Path.of(System.getProperty(property)), scratch.resolve(name));
    }

    private ProcessBuilder startCompanion(String... arguments) throws IOException {
        Path temporary = Files.createDirectories(scratch.resolve("temporary"));
        List<String> command = new ArrayList<>(List.of(JAVA, "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=" + temporary, "-jar", copyJar("jebol.devtoolsAppJar", "jebol-devtools-app.jar").toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile()).redirectErrorStream(true);
        for (String home : List.of("HOME", "XDG_DATA_HOME", "APPDATA")) {
            starting.environment().put(home, Files.createDirectories(scratch.resolve("home")).toString());
        }
        return starting;
    }

    private static String readAddress(BufferedReader said) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            lines.add(line);
            Matcher address = ADDRESS.matcher(line);
            if (address.find()) {
                return address.group();
            }
        }
        throw new AssertionError("it ended without an address, having said " + lines);
    }

    private static ProcessHandle windowOf(Process companion) {
        return companion.children()
                .filter(child -> child.info().command().map(Path::of).map(Path::getFileName).map(Path::toString)
                        .filter(name -> name.startsWith("java")).isPresent())
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the companion serves one running app to an owner and an LLM on separate sockets")
    void sharesTheRunningApp() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = scratch.resolve("notes");
        Path log = scratch.resolve("service.log");
        Process create = new ProcessBuilder(JAVA, "-jar", tools.toString(), "new", app.toString(), "--desktop",
                "--title", "Notes", "--id", "dev.jebol.notes").redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertThat(create.waitFor()).as("%s", Files.readString(log)).isZero();
        Files.writeString(app.resolve("main.reb"), """
                Rebol [title: "Notes"]
                view/no-wait [add: button "Add" do [view/no-wait [label "Saved"]]]
                print "ready for clicks"
                forever [wait 0.1]
                """);
        Files.writeString(Files.createDirectories(app.resolve(".jebol")).resolve("ai.json"), """
                {"on":true,"allowed":["run","use","code"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        HttpClient http = HttpClient.newHttpClient();
        try {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            String connection = Files.readString(file);
            try (Client owner = new Client(http, connection, "owner");
                 Client llm = new Client(http, connection, "llm")) {
                String open = "open-app %" + app.toRealPath().toUri().getRawPath().replaceFirst("^/([A-Za-z]):/", "/$1/");
                assertThat(owner.ask(1, open)).isEqualTo("[1 succeeded]");
                assertThat(llm.ask(1, open)).isEqualTo("[1 succeeded]");
                assertThat(owner.receive("[llm-connected ")).contains("LLM");
                assertThat(llm.ask(2, "stop-service")).contains("failed", "owner");
                assertThat(llm.ask(3, "evaluate-code {corner: 10x10}")).contains("succeeded", "10x10");
                assertThat(llm.ask(4, "check-dialect draw {box corner 20x20}")).contains("box 10x10 20x20");
                assertThat(llm.ask(5, "run-script {1 + 1}")).contains("succeeded outcome", "2");
                assertThat(llm.ask(6, "describe-word {append}")).contains("APPEND series value");
                assertThat(owner.ask(2, """
                        run-app until-output "ready for clicks" timeout 30""")).contains("succeeded", "ready for clicks");
                assertThat(llm.ask(7, "list-windows")).contains("button name add");
                assertThat(llm.ask(8, """
                        perform-steps {click add expect [sees "Saved"]}""")).contains("succeeded windows", "Saved");
                assertThat(llm.ask(9, "repeat-steps")).contains("failed", "already");
                assertThat(owner.ask(3, "stop-app")).isEqualTo("[3 succeeded]");
                assertThat(llm.ask(10, "leave-app")).isEqualTo("[10 succeeded]");
                assertThat(owner.receive("[llm-disconnected ")).contains("LLM");
                assertThat(owner.ask(4, "stop-service")).isEqualTo("[4 succeeded]");
                assertThat(owner.receive("[service-stopped ")).contains("stop-service");
            }
            assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
            assertThat(service.exitValue()).isZero();
            assertThat(file).doesNotExist();
        } finally {
            http.shutdownNow();
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    private Path connectionFile(Process service) throws InterruptedException {
        Path home = scratch.resolve("home");
        if (System.getProperty("os.name").startsWith("Mac")) {
            home = home.resolve("Library/Application Support");
        }
        Path file = home.resolve("dev.jebol.devtools/service/connection.reb");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!Files.exists(file) && System.nanoTime() < deadline) {
            if (service.waitFor(50, TimeUnit.MILLISECONDS)) {
                break;
            }
        }
        return file;
    }

    private static final class Client implements WebSocket.Listener, AutoCloseable {
        private final WebSocket socket;
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private final StringBuilder partial = new StringBuilder();

        Client(HttpClient http, String connection, String role) {
            String port = field(connection, "port", "\\d+");
            String key = field(connection, role, "[0-9A-Fa-f]{64}");
            URI address = URI.create("ws://127.0.0.1:" + port + "/" + key);
            socket = http.newWebSocketBuilder().buildAsync(address, this).join();
        }

        private static String field(String connection, String name, String pattern) {
            Matcher field = Pattern.compile("""
                    %s\\s+[{"]?(%s)""".formatted(name, pattern)).matcher(connection);
            assertThat(field.find()).as(name).isTrue();
            return field.group(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket source, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                messages.add(partial.toString());
                partial.setLength(0);
            }
            return WebSocket.Listener.super.onText(source, data, last);
        }

        String ask(int number, String command) throws InterruptedException {
            socket.sendText("[" + number + " " + command + "]", true).join();
            return receive("[" + number + " ");
        }

        String receive(String prefix) throws InterruptedException {
            String message;
            do {
                message = messages.poll(35, TimeUnit.SECONDS);
                assertThat(message).as("waiting for %s", prefix).isNotNull();
            } while (!message.startsWith(prefix));
            return message;
        }

        @Override
        public void close() {
            socket.abort();
        }
    }

    @Test
    @DisplayName("with jebol-devtools.jar beside it, it starts the window's app, and ends with it, leaving no file behind")
    void startsTheWindowAndEndsWithIt() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8)) {
            String address = readAddress(said);

            HttpResponse<String> page = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(address)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(page.statusCode()).isEqualTo(200);

            windowOf(companion).destroy();
            companion.waitFor();
            try (Stream<Path> left = Files.list(scratch.resolve("temporary"))) {
                assertThat(left.map(Path::getFileName).map(Path::toString))
                        .noneMatch(name -> name.startsWith("jebol-devtools-app"));
            }
        } finally {
            companion.descendants().forEach(ProcessHandle::destroy);
            companion.destroy();
            companion.waitFor();
        }
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows ends a program outright, with no word to it first")
    @DisplayName("told to end, it ends the window's app first")
    void endsTheWindowWhenToldToEnd() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8)) {
            readAddress(said);
            ProcessHandle window = windowOf(companion);

            companion.destroy();
            companion.waitFor();

            assertThat(window.isAlive()).isFalse();
        } finally {
            companion.descendants().forEach(ProcessHandle::destroy);
            companion.destroy();
            companion.waitFor();
        }
    }

    @Test
    @DisplayName("without it, it says which jar must be beside it")
    void saysWhatIsMissing() throws Exception {
        Process alone = startCompanion().start();

        String said = new String(alone.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(alone.waitFor()).isEqualTo(1);
        assertThat(said).contains("runs with jebol-devtools.jar beside it").doesNotContain("Exception");
    }
}
