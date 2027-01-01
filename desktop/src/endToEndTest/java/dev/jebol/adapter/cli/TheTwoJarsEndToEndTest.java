package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheTwoJarsEndToEndTest {

    private static final String CORE = "jebol.coreJar";
    private static final String FULL = "jebol.fullJar";
    private static final Path EXTENSIONS = Path.of("extensions");
    private static final List<String> EVERY_EXTENSION = List.of("blend2d", "blurhash", "brotli", "bzip2", "deflate",
            "easing", "mathpresso", "postgres", "sqlite", "vault", "zlib-ng", "zstd");

    @TempDir
    Path directory;

    private static Path jar(String property) {
        return Path.of(System.getProperty(property));
    }

    private Process start(Path jar, String source) throws IOException {
        return new ProcessBuilder(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", jar.toString(), "-qs", "--do", source))
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
    }

    private List<String> linesPrintedBy(Path jar, String source) throws Exception {
        Process running = start(jar, source);
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(printed).isZero();
        return printed.lines().toList();
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {CORE, FULL})
    @DisplayName("each jar holds JEBOL's licence and the notice of whose work is in it, once and as they are")
    void holdsItsLicences(String which) throws IOException {
        assertThat(entriesOf(jar(which))).containsOnlyOnce("META-INF/LICENSE").containsOnlyOnce("META-INF/NOTICE");
        try (JarFile opened = new JarFile(jar(which).toFile())) {
            for (String text : List.of("LICENSE", "NOTICE")) {
                try (InputStream held = opened.getInputStream(opened.getEntry("META-INF/" + text))) {
                    assertThat(held.readAllBytes()).as(text).isEqualTo(Files.readAllBytes(Path.of(text)));
                }
            }
        }
    }

    @Test
    @DisplayName("each extension's jar holds them too")
    void extensionsHoldTheirLicences() throws IOException {
        for (String name : EVERY_EXTENSION) {
            Path made = Path.of("extensions", name, "build", "jebol-extension", "jebol-" + name + ".jar");
            assertThat(entriesOf(made)).as(name).contains("META-INF/LICENSE", "META-INF/NOTICE");
        }
    }

    private static List<String> entriesOf(Path jar) throws IOException {
        try (JarFile opened = new JarFile(jar.toFile())) {
            return Collections.list(opened.entries()).stream().map(Object::toString).toList();
        }
    }

    private Path copyJarAndExtensions(String property, boolean eachInItsOwnFolder) throws IOException {
        Path libraries = Files.createDirectories(directory.resolve("lib"));
        for (String name : EVERY_EXTENSION) {
            Path beside = eachInItsOwnFolder
                    ? Files.createDirectories(libraries.resolve("jebol-" + name)) : libraries;
            try (Stream<Path> files = Files.list(EXTENSIONS.resolve(name).resolve("build/jebol-extension"))) {
                for (Path each : files.toList()) {
                    Files.copy(each, beside.resolve(each.getFileName()));
                }
            }
        }
        return Files.copy(jar(property), libraries.resolve(jar(property).getFileName()));
    }

    private static String importingEveryExtension() {
        List<String> lines = new ArrayList<>();
        for (String name : EVERY_EXTENSION) {
            lines.add("print [{" + name + "} module? import '" + name + "]");
        }
        return String.join("\n", lines);
    }

    private static List<String> everyExtensionImported() {
        return EVERY_EXTENSION.stream().map(name -> name + " true").toList();
    }

    @Test
    @DisplayName("everything in the jars and the extensions' own is under dev.jebol, but for the page's files, and no name from an earlier build is left in them")
    void carriesNothingUnderAnotherName() throws IOException {
        List<Path> jars = new ArrayList<>(List.of(jar(CORE), jar(FULL)));
        for (String name : EVERY_EXTENSION) {
            jars.add(EXTENSIONS.resolve(name).resolve("build/jebol-extension/jebol-" + name + ".jar"));
        }

        for (Path each : jars) {
            assertThat(entriesOf(each)).as(each.toString()).isNotEmpty();
            assertThat(entriesOf(each).stream().filter(entry -> !isJebols(entry))).as(each.toString()).isEmpty();
        }
    }

    private static boolean isJebols(String entry) {
        return "dev/jebol/".startsWith(entry) || entry.startsWith("dev/jebol/") || entry.startsWith("jebol-page/")
                || entry.startsWith("META-INF/") && !entry.startsWith("META-INF/services/org.");
    }

    @Test
    @DisplayName("jebol-core runs a script on its own, and has what R3's Core product has and no more")
    void runsCoreAlone() throws Exception {
        assertThat(linesPrintedBy(jar(CORE), """
                print mold system/catalog/compressions
                print [length? encode 'json #[a: 1] value? 'red value? 'view value? 'tint]
                e: try [import 'csv] print e/id""")).containsExactly(
                "[deflate zlib gzip]", "7 false false false", "cannot-open");
    }

    @Test
    @DisplayName("each says which it is in system/product, as R3's two products do")
    void namesItsProduct() throws Exception {
        assertThat(linesPrintedBy(jar(CORE), "print system/product")).containsExactly("Core");
        assertThat(linesPrintedBy(jar(FULL), "print system/product")).containsExactly("Bulk");
    }

    @Test
    @DisplayName("jebol-core holds nothing of the page's, and says which jar has it when a page is asked for")
    void leavesPageToFull() throws Exception {
        assertThat(entriesOf(jar(CORE))).noneMatch(entry -> entry.startsWith("dev/jebol/adapter/web/"));

        Process running = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", jar(CORE).toString(), "--screen=web", "--do", "print 1")
                .redirectErrorStream(true).start();
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(printed).contains("jebol-core has no page to show a screen on: use jebol-full");
        assertThat(running.waitFor()).isNotZero();
    }

    @ParameterizedTest
    @DisplayName("either jar runs a web service on its own")
    @ValueSource(strings = {CORE, FULL})
    void servesAlone(String property) throws Exception {
        Files.writeString(directory.resolve("page.html"), "served by " + property);
        int port = findFreePort();
        Process serving = start(jar(property), "import 'httpd server: serve-http/no-wait [port: " + port + """
                 root: %./]
                print {listening}
                forever [wait [server server/extra/subport]]""");
        try (BufferedReader printed = serving.inputReader(StandardCharsets.UTF_8);
             HttpClient client = HttpClient.newHttpClient()) {
            assertThat(printed.readLine()).isEqualTo("listening");
            HttpResponse<String> answer = client.send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + port + "/page.html")).build(),
                    HttpResponse.BodyHandlers.ofString());

            assertThat(answer.statusCode()).isEqualTo(200);
            assertThat(answer.body()).isEqualTo("served by " + property);
        } finally {
            serving.destroy();
            serving.waitFor();
        }
    }

    @ParameterizedTest
    @DisplayName("neither has an extension inside, and import of one says which jar to add")
    @ValueSource(strings = {CORE, FULL})
    void namesMissingJar(String property) throws Exception {
        assertThat(entriesOf(jar(property))).noneMatch(entry -> entry.startsWith("dev/jebol/extension/"));
        assertThat(linesPrintedBy(jar(property), """
                foreach name [brotli postgres nothing-of-ours] [
                    e: try [import :name]
                    print [e/id e/arg1 e/arg2]
                ]""")).containsExactly(
                "cannot-open brotli module not found: it is an extension, in jebol-brotli.jar",
                "cannot-open postgres module not found: it is an extension, in jebol-postgres.jar",
                "cannot-open nothing-of-ours module not found");
    }

    @ParameterizedTest
    @DisplayName("the extensions import knows by name are the ones the jar's manifest looks for beside it")
    @ValueSource(strings = {CORE, FULL})
    void looksForEveryExtensionItNames(String property) throws Exception {
        List<String> lookedFor;
        try (JarFile opened = new JarFile(jar(property).toFile())) {
            lookedFor = List.of(opened.getManifest().getMainAttributes()
                    .getValue(Attributes.Name.CLASS_PATH).split(" "));
        }

        List<String> named = linesPrintedBy(jar(property), "foreach name sys/jebol-extensions [print name]");

        assertThat(named).containsExactlyInAnyOrderElementsOf(EVERY_EXTENSION);
        assertThat(lookedFor).containsExactlyInAnyOrderElementsOf(named.stream()
                .flatMap(name -> Stream.of("jebol-" + name + ".jar", "jebol-" + name + "/jebol-" + name + ".jar"))
                .toList());
    }

    @ParameterizedTest
    @DisplayName("an extension's jar put beside either one is there to import, with nothing else to say")
    @ValueSource(strings = {CORE, FULL})
    void findsJarsBesideIt(String property) throws Exception {
        assertThat(linesPrintedBy(copyJarAndExtensions(property, false), importingEveryExtension()))
                .containsExactlyElementsOf(everyExtensionImported());
    }

    private Path writeImpostorJar() throws IOException {
        Path impostor = Files.createDirectories(directory.resolve("lib/jebol-app")).resolve("aa.jar");
        String classFile = ImpostorOfSqlite.class.getName().replace('.', '/') + ".class";
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(impostor));
             InputStream compiled = ImpostorOfSqlite.class.getClassLoader().getResourceAsStream(classFile)) {
            out.putNextEntry(new JarEntry(classFile));
            out.write(compiled.readAllBytes());
            out.putNextEntry(new JarEntry("META-INF/jebol/extension.reb"));
            out.write(("name: sqlite version: 9.0.0 setups: [jvm [provider: " + ImpostorOfSqlite.class.getName() + "]]")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return impostor;
    }

    private String printVersionOfSqlite(String classPath) throws Exception {
        Process running = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", classPath, "dev.jebol.adapter.cli.JebolLauncher", "-qs", "--do", """
                s: import 'sqlite print either find words-of s 'impostor [{impostor}] [{jebol's own}]""")
                .directory(directory.toFile()).redirectErrorStream(true).start();
        running.getOutputStream().close();
        return new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
    }

    @Test
    @DisplayName("a jar an app carries cannot take the name of the extension beside JEBOL's jar, though it is earlier on the class path")
    void prefersJebolsOwnJar() throws Exception {
        Path impostor = writeImpostorJar();
        assertThat(printVersionOfSqlite(String.join(File.pathSeparator, jar(FULL).toString(), impostor.toString())))
                .endsWith("impostor");

        Path full = copyJarAndExtensions(FULL, false);

        assertThat(printVersionOfSqlite(String.join(File.pathSeparator, full.toString(), impostor.toString(),
                full.resolveSibling("jebol-sqlite.jar").toString()))).endsWith("jebol's own");
    }

    @Test
    @DisplayName("and so is one kept in a folder of its own with its libraries")
    void findsFoldersBesideIt() throws Exception {
        assertThat(linesPrintedBy(copyJarAndExtensions(FULL, true), importingEveryExtension()))
                .containsExactlyElementsOf(everyExtensionImported());
    }
}
