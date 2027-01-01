package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptOnTheWebScreenWaitsForABrowserEndToEndTest {

    private static final Pattern THE_PAGES_ADDRESS = Pattern.compile("http://[^ ]+/");

    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();

    private String readWhatHasBeenPrinted() {
        synchronized (printed) {
            return printed.toString(StandardCharsets.UTF_8);
        }
    }

    private CompletableFuture<Integer> startTheCommandLine(Path directory, String script) throws IOException {
        Path written = directory.resolve("on-the-page.r3");
        Files.writeString(written, script);
        PrintStream out = new PrintStream(printed, true, StandardCharsets.UTF_8);
        return CompletableFuture.supplyAsync(() -> Repl.runCommandLine(
                new String[] {"--screen=web", written.toString()}, out, out, directory.toString()));
    }

    private String awaitTheAddress() {
        while (true) {
            Matcher found = THE_PAGES_ADDRESS.matcher(readWhatHasBeenPrinted());
            if (found.find()) {
                return found.group();
            }
            Thread.onSpinWait();
        }
    }

    private InputStream openABrowser(String address) throws Exception {
        InputStream pictures = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(address + "paint")).build(),
                HttpResponse.BodyHandlers.ofInputStream()).body();
        pictures.read();
        return pictures;
    }

    @Test
    @Timeout(30)
    @DisplayName("the script does not start until a browser has opened the page, then runs and finishes")
    void waitsForABrowser(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                print {started}
                """);
        String address = awaitTheAddress();

        assertThat(readWhatHasBeenPrinted()).doesNotContain("started");
        assertThat(running).isNotDone();

        InputStream thePictures = openABrowser(address);
        try {
            assertThat(running.get()).isZero();
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted()).contains("started");
    }

    @Test
    @Timeout(30)
    @DisplayName("and a script that views a window, once the page is open, opens it rather than being refused")
    void viewsOnceThePageIsOpen(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                view/no-wait make gob! [size: 100x100 color: 1.1.1]
                print [{showing} length? system/view/screen-gob]
                """);
        String address = awaitTheAddress();

        InputStream thePictures = openABrowser(address);
        try {
            assertThat(running.get()).isZero();
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted())
                .contains("showing 1")
                .doesNotContain("not present");
    }

    @Test
    @Timeout(60)
    @DisplayName("a script whose browser went away waits for one at its next window, says so, and goes on in it")
    void waitsForABrowserToComeBack(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                view/no-wait make gob! [size: 100x100 color: 1.1.1]
                print {showing}
                do-events
                print {closed}
                view/no-wait make gob! [size: 100x100 color: 2.2.2]
                print {showing again}
                """);
        String address = awaitTheAddress();
        closeTab(openABrowser(address), address);

        awaitPrinted("closed");
        awaitPrinted("open it again");
        assertThat(readWhatHasBeenPrinted()).doesNotContain("showing again");
        assertThat(running).isNotDone();

        InputStream thePictures = openABrowser(address);
        try {
            assertThat(running.get()).as(readWhatHasBeenPrinted()).isZero();
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted()).contains("showing again").doesNotContain("no browser is attached");
    }

    private void closeTab(InputStream pictures, String address) throws Exception {
        awaitPrinted("showing");
        pictures.close();
        HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(address + "event"))
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"type":"close"}""")).build(), HttpResponse.BodyHandlers.discarding());
    }

    @Test
    @Timeout(60)
    @DisplayName("a script whose tab somebody closed has its windows closed and ends, waiting for no browser")
    void endsWhenItsTabIsClosed(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                view/no-wait [title "Closing"]
                print {showing}
                do-events
                print {closed}
                """);
        String address = awaitTheAddress();

        closeTab(openABrowser(address), address);

        assertThat(running.get()).as(readWhatHasBeenPrinted()).isZero();
        assertThat(readWhatHasBeenPrinted()).contains("closed").doesNotContain("open it again");
    }

    @Test
    @Timeout(60)
    @DisplayName("a script whose browser was lost without a word goes on in the next one, its window still open")
    void goesOnAfterALostBrowser(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                shown: make gob! [size: 100x100 color: 1.1.1]
                view/no-wait shown
                print {showing}
                forever [
                    wait 0.1
                    shown/size: shown/size + 1x0
                    show shown
                    if exists? %stop [break]
                ]
                print [{ended with} length? system/view/screen-gob]
                """);
        String address = awaitTheAddress();
        InputStream lost = openABrowser(address);
        awaitPrinted("showing");
        lost.close();
        awaitPrinted("open it again");

        InputStream thePictures = openABrowser(address);
        try {
            Files.writeString(directory.resolve("stop"), "");
            assertThat(running.get()).as(readWhatHasBeenPrinted()).isZero();
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted()).contains("ended with 1");
    }

    private void awaitPrinted(String wanted) {
        while (!readWhatHasBeenPrinted().contains(wanted)) {
            assertThat(Thread.interrupted()).as("still waiting for " + wanted + " after " + readWhatHasBeenPrinted())
                    .isFalse();
            Thread.onSpinWait();
        }
    }

    @Test
    @Timeout(60)
    @DisplayName("a script that views a layout block, as the 2010 GUI's guide writes it, opens the GUI's window with nothing loaded first")
    void viewsALayoutBlock(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                window: view/no-wait [title "Hello World" button "Close" close]
                print [{showing} length? system/view/screen-gob {titled} window/text]
                """);
        String address = awaitTheAddress();

        InputStream thePictures = openABrowser(address);
        try {
            assertThat(running.get()).isZero();
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted())
                .contains("showing 1 titled Hello World")
                .doesNotContain("Error");
    }

    @Test
    @Timeout(60)
    @DisplayName("a layout block that names a style the GUI does not have halts the script with the GUI's error, which says which word")
    void haltsOnALayoutWithAStyleTheGuiHasNot(@TempDir Path directory) throws Exception {
        CompletableFuture<Integer> running = startTheCommandLine(directory, """
                view/no-wait [title "Broken" no-such-style "Press"]
                print {carried on}
                """);
        String address = awaitTheAddress();

        InputStream thePictures = openABrowser(address);
        try {
            assertThat(running.get()).isEqualTo(15);
        } finally {
            thePictures.close();
        }
        assertThat(readWhatHasBeenPrinted())
                .contains("** GUI ERROR: Cannot parse the GUI dialect at:")
                .contains("no-such-style")
                .doesNotContain("carried on");
    }
}
