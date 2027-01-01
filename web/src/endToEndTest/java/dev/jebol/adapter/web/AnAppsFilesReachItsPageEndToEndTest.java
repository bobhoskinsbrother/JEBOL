package dev.jebol.adapter.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class AnAppsFilesReachItsPageEndToEndTest {

    private static final String BYTES = "application/octet-stream";

    private final PageBrowsers browsers;
    private ShippedRunner runner;

    AnAppsFilesReachItsPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void serve() throws IOException {
        runner = new ShippedRunner();
    }

    @AfterEach
    void stop() {
        runner.close();
    }

    private void listFiles(String... names) {
        String listed = Stream.of(names).map(name -> '"' + name + '"').collect(Collectors.joining(","));
        runner.servingFile("/app.json", ("""
                {"files":[%s],"entry":"main.reb"}""".formatted(listed)).getBytes(StandardCharsets.UTF_8),
                "application/json");
    }

    private void serveText(String name, String text) {
        runner.servingFile("/" + name, text.getBytes(StandardCharsets.UTF_8), "text/plain; charset=utf-8");
    }

    private AnOperatorAtThePage openThePage() {
        return new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage();
    }

    private static byte[] everyByte() {
        byte[] all = new byte[256];
        for (int at = 0; at < all.length; at++) {
            all[at] = (byte) at;
        }
        return all;
    }

    private static byte[] pictureOf(int wide, int high) throws IOException {
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB), "png", written);
        return written.toByteArray();
    }

    @Test
    @DisplayName("a picture and any other binary file reach the app byte for byte")
    void carriesBytesWhole() throws IOException {
        listFiles("every.bin", "pictures/dot.png");
        runner.servingFile("/every.bin", everyByte(), BYTES);
        runner.servingFile("/pictures/dot.png", pictureOf(7, 5), "image/png");
        runner.running("""
                expected: make binary! 256
                repeat at 256 [append expected at - 1]
                print ["whole" expected = read %every.bin]
                picture: load %pictures/dot.png
                print ["size" picture/size]
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("whole true", "size 7x5");
        }
    }

    @Test
    @DisplayName("an app with thousands of files starts, and has every one of them")
    void startsWithThousandsOfFiles() {
        String[] names = IntStream.rangeClosed(1, 4000).mapToObj(number -> "data/" + number + ".txt").toArray(String[]::new);
        listFiles(names);
        for (String name : names) {
            serveText(name, "x");
        }
        runner.running("""
                print ["files" length? read %data/]
                print ["last" read/string %data/4000.txt]
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("files 4000", "last x");
        }
    }

    @Test
    @DisplayName("a file is fetched by its own name, whatever is in it")
    void fetchesAnyName() {
        listFiles("notes/100% & a #1.txt");
        serveText("notes/100% & a #1.txt", "found it");
        runner.running("""
                print read/string to file! {notes/100% & a #1.txt}
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("found it");
        }
    }

    @Test
    @DisplayName("what the app wrote over a file it came with is there when the page is opened again")
    void keepsWhatTheAppWrote() {
        listFiles("notes.txt");
        serveText("notes.txt", "as it came");
        runner.running("""
                print ["was" read/string %notes.txt]
                write %notes.txt {as the app left it}
                print ["is" read/string %notes.txt]
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("was as it came", "is as the app left it");

            operator.reloadsThePage();
            operator.waitUntilOutputContains("was as the app left it");
        }
    }

    @Test
    @DisplayName("a script the app came with cannot be written over, and the site's next version of a file is the one read")
    void readsTheSitesOwn() {
        listFiles("part.reb", "words.txt");
        serveText("part.reb", "Rebol []\nprint {the part that came}\n");
        serveText("words.txt", "first version");
        runner.running("""
                e: try [write %part.reb {Rebol [] print "another"}]
                print ["refused" e/id]
                do %part.reb
                print read/string %words.txt
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).contains("refused read-only", "the part that came", "first version");

            serveText("words.txt", "second version");
            operator.reloadsThePage();
            operator.waitUntilOutputContains("second version");
        }
    }

    @Test
    @DisplayName("a file the site has not got is named on the console, and the app starts without it")
    void saysWhatIsMissing() {
        listFiles("there.txt", "gone.txt");
        serveText("there.txt", "there");
        runner.running("""
                print read/string %there.txt
                print either exists? %gone.txt ["gone.txt is there"] ["gone.txt is not there"]
                print "done"
                """);

        try (AnOperatorAtThePage operator = openThePage()) {
            operator.waitUntilOutputContains("done");

            assertThat(operator.readOutput()).contains("there", "gone.txt is not there");
            assertThat(operator.readErrorOutput()).anyMatch(line -> line.contains("gone.txt"));
        }
    }
}
