package dev.jebol.debug.dap;

import com.sun.net.httpserver.HttpServer;
import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.JavascriptExecutor;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@ExtendWith(TheSuitesPageBrowsers.class)
class TheEditorsFilesStartTheDebuggerEndToEndTest {

    private static final Path JAVA_HOME = Path.of(System.getProperty("java.home"));
    private static final String JAVA = JAVA_HOME.resolve("bin").resolve("java").toString();
    private static final String DEV_JAR = System.getProperty("jebol.devJar");
    private static final Path EDITORS = Path.of(System.getProperty("jebol.editors"));
    private static final List<String> SCRIPT_ENDINGS = List.of(".reb", ".r3", ".r");

    private static final String RUN_THE_EXTENSION_IN_VS_CODE = """
            const [source, settings, configuration] = [arguments[0], JSON.parse(arguments[1]), JSON.parse(arguments[2])];
            const finish = arguments[3];
            const registered = {}, commands = [];
            class DebugAdapterExecutable { constructor(command, args) { Object.assign(this, { command, args }); } }
            class DebugAdapterServer { constructor(port, host) { Object.assign(this, { port, host }); } }
            class EvaluatableExpression { constructor(range) { this.range = range; } }
            const vscode = {
              DebugAdapterExecutable, DebugAdapterServer, EvaluatableExpression,
              workspace: { getConfiguration: section => ({ get: name => settings[section + '.' + name] }) },
              debug: {
                registerDebugAdapterDescriptorFactory: (type, given) => { registered[type + ' adapters'] = given; },
                registerDebugConfigurationProvider: (type, given) => { registered[type + ' configurations'] = given; }
              },
              languages: {
                registerEvaluatableExpressionProvider: (language, given) => { registered[language] = given; }
              }
            };
            const extension = {};
            const processes = {
              execFile: (command, args, options, done) => {
                commands.push({command, args});
                done(null, '4732\\n');
              }
            };
            new Function('require', 'exports', source)(name => name === 'vscode' ? vscode : processes, extension);
            extension.activate({ subscriptions: [] });
            const resolved = registered['jebol configurations'].resolveDebugConfiguration(undefined, configuration);
            const line = 'print user/line-count';
            const asVsCodeFindsWords = { getWordRangeAtPosition: (at, pattern) =>
              [...line.matchAll(new RegExp(pattern, 'g'))]
                .find(found => found.index <= at && at <= found.index + found[0].length)?.[0] };
            try {
              Promise.resolve(registered['jebol adapters'].createDebugAdapterDescriptor({ configuration: resolved }))
                .then(adapter => finish(JSON.stringify({
                  configuration: resolved,
                  adapter,
                  commands,
                  pointedAt: registered['rebol'].provideEvaluatableExpression(asVsCodeFindsWords, 14).range
              })), refused => finish(JSON.stringify({ refused: refused.message })));
            } catch (refused) {
              finish(JSON.stringify({ refused: refused.message }));
            }
            """;

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private String script;
    private Process started;

    TheEditorsFilesStartTheDebuggerEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void writeScript() throws IOException {
        script = Files.writeString(directory.resolve("main.reb"), """
                Rebol []
                a: 1
                b: 2
                """).toString();
    }

    @AfterEach
    void stop() throws InterruptedException {
        if (started != null) {
            started.destroyForcibly().waitFor();
        }
    }

    private static Message read(String... file) throws IOException {
        Path path = EDITORS;
        for (String each : file) {
            path = path.resolve(each);
        }
        return Message.read(Files.readString(path));
    }

    private Message fillIn(Message configuration) {
        String written = configuration.write();
        for (String folder : List.of("${workspaceFolder}", "${fileDirname}")) {
            written = written.replace(folder, directory.toString().replace('\\', '/'));
        }
        return Message.read(written.replace("${file}", script.replace('\\', '/')));
    }

    private void debugWith(List<String> command, Message configuration) throws Exception {
        started = new ProcessBuilder(command).directory(directory.toFile()).start();
        AnEditor editor = new AnEditor(started.getInputStream(), started.getOutputStream());
        editor.initialize();
        editor.ask(configuration.text("request").orElseThrow(), fillIn(configuration));
        editor.awaitEvent("initialized");
        assertThat(editor.setBreakpoints(script, 3)).isEqualTo("3");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        assertThat(editor.evaluate("a")).isEqualTo("1");
        editor.leave(true);
        assertThat(started.waitFor()).isZero();
    }

    private static List<String> withJarHere(Stream<String> command) {
        return command.map(part -> part.endsWith("jebol-dev.jar") ? DEV_JAR : part)
                .map(part -> part.equals("java") ? JAVA : part).toList();
    }

    @Test
    @DisplayName("the command and the launches of IntelliJ's template debug a script, and an app's folder")
    void intellijsTemplateStartsIt() throws Exception {
        Message template = read("intellij-debugger", "template.json");
        String command = template.part("launch").text("default").orElseThrow().replace("\"", "");

        debugWith(withJarHere(Stream.of(command.split(" "))), read("intellij-debugger", "launch.json"));
        debugWith(withJarHere(Stream.of(command.split(" "))), read("intellij-debugger", "launch.the-app.json"));

        assertThat(template.parts("fileTypeMappings").getFirst().part("fileType").texts("patterns"))
                .containsExactlyElementsOf(SCRIPT_ENDINGS.stream().map(ending -> "*" + ending).toList());
    }

    @Test
    @DisplayName("VS Code's extension starts the debugger for the script in the editor, or connects to a running app")
    void vsCodesExtensionStartsIt() throws Exception {
        Message manifest = read("vscode-jebol", "package.json").part("contributes");
        Message settings = Message.empty().with("jebol.devTools", DEV_JAR).with("jebol.java", JAVA);

        Message without = runExtension(settings, Message.empty());
        debugWith(Stream.concat(without.part("adapter").text("command").stream(),
                without.part("adapter").texts("args").stream()).toList(), without.part("configuration"));
        assertThat(without.text("pointedAt")).contains("user/line-count");

        Message attached = runExtension(settings,
                Message.empty().with("type", "jebol").with("request", "attach").with("port", 4711)).part("adapter");
        assertThat(attached.text("host")).contains("127.0.0.1");
        assertThat(attached.number("port")).hasValue(4711);

        String appFolder = directory.resolve("my app").toString();
        Message fromService = runExtension(settings.with("jebol.workbenchTools", "jebol-devtools.jar"),
                Message.empty().with("type", "jebol").with("request", "attach").with("cwd", appFolder));
        assertThat(fromService.part("adapter").number("port")).hasValue(4732);
        assertThat(fromService.part("adapter").text("host")).contains("127.0.0.1");
        assertThat(fromService.parts("commands")).singleElement().satisfies(command -> {
            assertThat(command.text("command")).contains(JAVA);
            assertThat(command.texts("args")).containsExactly("-jar", "jebol-devtools.jar", "get-debug-port", appFolder);
        });

        assertThat(runExtension(Message.empty(), Message.empty()).text("refused").orElseThrow())
                .contains("jebol.devTools");
        assertThat(manifest.parts("languages").getFirst().texts("extensions"))
                .containsExactlyElementsOf(SCRIPT_ENDINGS);
    }

    private Message runExtension(Message settings, Message configuration) throws IOException {
        HttpServer blank = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        blank.createContext("/", exchange -> {
            byte[] page = "<!doctype html><title>blank</title>".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        blank.start();
        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(
                browsers, "chrome", "http://127.0.0.1:" + blank.getAddress().getPort()).opensThePage()) {
            return Message.read((String) ((JavascriptExecutor) operator.browser()).executeAsyncScript(
                    RUN_THE_EXTENSION_IN_VS_CODE,
                    Files.readString(EDITORS.resolve("vscode-jebol").resolve("extension.js")),
                    settings.write(), configuration.write()));
        } finally {
            blank.stop(0);
        }
    }
}
