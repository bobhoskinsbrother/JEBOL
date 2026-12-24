package org.jebol.application;

import org.jebol.domain.host.FilePort;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.Raised;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FilesBesideAUrlScriptTest {

    private static final String AT_URL = "https://a.test/app/";

    private final MemoryFiles local = new MemoryFiles();
    private final Map<String, String> served = new HashMap<>();
    private final List<String> asked = new ArrayList<>();
    private FilesBesideUrlScript files;

    @BeforeEach
    void startInWork() {
        local.makeDirectory("/work/", false);
        files = new FilesBesideUrlScript(local, new FilesBesideUrlScript.Place(AT_URL + "main.reb", "/work"));
        files.fetchThrough(this::fetch);
        files.changeDirectory("/work/");
    }

    private Optional<byte[]> fetch(String url) {
        asked.add(url);
        return Optional.ofNullable(served.get(url)).map(FilesBesideAUrlScriptTest::bytes);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private String text(String path) {
        return new String(files.readBytes(path), StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "{0} and {1} is {2}")
    @CsvSource({
            "https://a.test/app/main.reb, x.reb, https://a.test/app/x.reb",
            "https://a.test/main.reb, x.reb, https://a.test/x.reb",
            "https://a.test, x.reb, https://a.test/x.reb",
            "https://a.test/app/, x.reb, https://a.test/app/x.reb",
            "https://a.test:8443/app/main.reb?from=/b/c#/d/e, x.reb, https://a.test:8443/app/x.reb",
            "https://a.test/my%20app/main.reb, my file.txt, https://a.test/my%20app/my%20file.txt",
            "https://a.test/app/main.reb, é#1?.txt, https://a.test/app/%C3%A9%231%3F.txt",
    })
    @DisplayName("a file's url is its name in the folder the script's url is in")
    void namesTheUrlOfAFile(String script, String name, String expected) {
        assertThat(UrlRoot.holding(script).address(name)).isEqualTo(expected);
    }

    @Test
    @DisplayName("what is read has its url as its address, and a file of this machine its path")
    void addressesWhatIsRead() {
        served.put(AT_URL + "parts/a%20part.reb", "Rebol []");
        local.write("/work/notes.txt", bytes("mine"));

        assertThat(files.sourceAddressFor("parts/a part.reb")).isEqualTo(AT_URL + "parts/a%20part.reb");
        files.changeDirectory("parts/");
        assertThat(files.sourceAddressFor("a part.reb")).isEqualTo(AT_URL + "parts/a%20part.reb");
        assertThat(files.sourceAddressFor("/work/notes.txt")).isEqualTo("/work/notes.txt");
    }

    @Test
    @DisplayName("a file is asked for once in a run, whichever way it is named after")
    void asksOnce() {
        served.put(AT_URL + "words.txt", "hello");

        assertThat(files.exists("words.txt")).isTrue();
        assertThat(text("words.txt")).isEqualTo("hello");
        assertThat(text("/work/words.txt")).isEqualTo("hello");
        assertThat(files.describe("words.txt").orElseThrow().size()).contains(5L);

        assertThat(asked).containsExactly(AT_URL + "words.txt");
    }

    @Test
    @DisplayName("a file named by its whole path on this machine is never asked for")
    void leavesWholePathsAlone() {
        served.put(AT_URL + "words.txt", "hello");

        assertThat(files.exists("/work/words.txt")).isFalse();
        assertThat(files.exists("/elsewhere/words.txt")).isFalse();

        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("a script the url has not got is this machine's, such as one the run wrote")
    void runsAScriptItWrote() {
        files.write("made.reb", bytes("made"));

        assertThat(text("made.reb")).isEqualTo("made");
    }

    @Test
    @DisplayName("a server that cannot be asked is an error, and this machine's script does not stand in")
    void failureIsNotAbsence() {
        local.write("/work/part.reb", bytes("local"));
        Raised unreachable = new Raised(ErrorValue.of(ErrorCategory.ACCESS, "no-connect", "no server"));
        files.fetchThrough(url -> {
            throw unreachable;
        });

        assertThatThrownBy(() -> files.readBytes("part.reb")).isSameAs(unreachable);
        assertThatThrownBy(() -> files.exists("part.reb")).isSameAs(unreachable);
    }

    @Test
    @DisplayName("a folder at the url can be worked in, and is made here only when something is written in it")
    void worksInAFolderAtTheUrl() {
        served.put(AT_URL + "inner/first.reb", "first");
        served.put(AT_URL + "inner/second.reb", "second");
        files.readBytes("inner/first.reb");

        files.changeDirectory("inner/");

        assertThat(files.workingDirectory()).isEqualTo("/work/inner/");
        assertThat(text("second.reb")).isEqualTo("second");
        assertThat(local.isDirectory("/work/inner/")).isFalse();

        files.write("saved.txt", bytes("mine"));

        assertThat(new String(local.readBytes("/work/inner/saved.txt"), StandardCharsets.UTF_8)).isEqualTo("mine");
        files.changeDirectory("/work/");
        assertThat(files.workingDirectory()).isEqualTo("/work/");
    }

    @Test
    @DisplayName("adding to a file at the url adds to a copy of it here")
    void addsToACopy() {
        served.put(AT_URL + "log.txt", "one ");

        files.appendTo("log.txt", bytes("two"));

        assertThat(text("log.txt")).isEqualTo("one two");
        assertThat(new String(local.readBytes("/work/log.txt"), StandardCharsets.UTF_8)).isEqualTo("one two");
    }

    @Test
    @DisplayName("what the url has cannot be written over as a script, deleted or renamed")
    void refusesToChangeTheUrls() {
        served.put(AT_URL + "part.reb", "part");
        served.put(AT_URL + "words.txt", "words");
        local.write("/work/mine.txt", bytes("mine"));

        List.<Runnable>of(
                () -> files.write("part.reb", bytes("x")),
                () -> files.appendTo("part.reb", bytes("x")),
                () -> files.delete("part.reb"),
                () -> files.delete("words.txt"),
                () -> files.rename("words.txt", "other.txt"),
                () -> files.rename("mine.txt", "part.reb"))
                .forEach(change -> assertThatThrownBy(change::run)
                        .isInstanceOfSatisfying(FilePort.Denied.class,
                                denied -> assertThat(denied.errorId()).isEqualTo(FilePort.Denied.READ_ONLY)));
        assertThat(local.listFileNames("/work/")).containsExactly("mine.txt");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "../secret.txt, https://a.test/secret.txt",
            "inner/../../secret.txt, https://a.test/secret.txt",
            "../../../secret.txt, https://a.test/secret.txt",
            "../app-two/x.reb, https://a.test/app-two/x.reb",
            "../, https://a.test/",
    })
    @DisplayName("a path above the root is refused by its url before anything is asked for")
    void refusesAboveTheRoot(String path, String url) {
        List.<Runnable>of(
                () -> files.readBytes(path),
                () -> files.exists(path),
                () -> files.locationFor(path),
                () -> files.resolvedFile(path),
                () -> files.write(path, bytes("x")),
                () -> files.appendTo(path, bytes("x")),
                () -> files.delete(path),
                () -> files.rename("mine.txt", path),
                () -> files.makeDirectory(path, true),
                () -> files.listFileNames(path),
                () -> files.changeDirectory(path))
                .forEach(use -> assertThatThrownBy(use::run).isInstanceOfSatisfying(Raised.class, raised -> {
                    assertThat(raised.error().errorId()).isEqualTo("security");
                    assertThat(Molder.mold(raised.error().readField("arg1").orElseThrow())).isEqualTo(url);
                }));
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("whoever watches is told of each file read here and each about to change here, and of none at the url")
    void tellsWhatIsUsedHere() {
        List<String> told = new ArrayList<>();
        files = new FilesBesideUrlScript(local, new FilesBesideUrlScript.Place(AT_URL + "main.reb", "/work"),
                new FilesBesideUrlScript.LocalUse() {

                    @Override
                    public void wasRead(String hostPath, byte[] contents) {
                        told.add("read " + new String(contents, StandardCharsets.UTF_8) + " " + hostPath);
                    }

                    @Override
                    public void willChange(String hostPath) {
                        told.add((local.exists(hostPath) ? "change " : "make ") + hostPath);
                    }
                });
        files.fetchThrough(this::fetch);
        served.put(AT_URL + "part.reb", "at the url");
        local.write("/work/here.txt", bytes("here"));

        files.readBytes("part.reb");
        files.readBytes("here.txt");
        files.write("made.txt", bytes("made"));
        files.appendTo("made.txt", bytes("more"));
        files.rename("made.txt", "moved.txt");
        files.copyOver(local).readBytes("moved.txt");

        assertThat(told).containsExactly("read here /work/here.txt", "make /work/made.txt", "change /work/made.txt",
                "make /work/moved.txt", "read mademore /work/moved.txt");
    }

    @Test
    @DisplayName("a task's copy keeps what was fetched and the folder it works in")
    void copiesForATask() {
        served.put(AT_URL + "inner/first.reb", "first");
        files.readBytes("inner/first.reb");
        files.changeDirectory("inner/");

        FilesBesideUrlScript copy = files.copyOver(local);

        assertThat(copy.workingDirectory()).isEqualTo("/work/inner/");
        assertThat(new String(copy.readBytes("/work/inner/first.reb"), StandardCharsets.UTF_8)).isEqualTo("first");
        assertThat(asked).hasSize(1);
    }
}
