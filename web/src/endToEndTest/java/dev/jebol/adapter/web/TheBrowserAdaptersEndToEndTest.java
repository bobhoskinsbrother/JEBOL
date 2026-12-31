package dev.jebol.adapter.web;

import dev.jebol.application.TheCarriedFont;
import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.render.Colour;
import dev.jebol.domain.render.FontFamily;
import dev.jebol.domain.render.TextExtent;
import dev.jebol.domain.render.TextRun;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class TheBrowserAdaptersEndToEndTest {

    private final PageBrowsers browsers;

    TheBrowserAdaptersEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    private ShippedRunner servingTheScript(ShippedRunner runner) {
        return runner
                .servingFile("/hello", "hello".getBytes(StandardCharsets.UTF_8), "text/plain")
                .serving("/missing", exchange -> runner.respond(exchange,
                        "gone".getBytes(StandardCharsets.UTF_8), "text/plain", 404))
                .running("""
                        the-url: to url! rejoin [{THE-ORIGIN} "/hello"]
                        print read the-url
                        print (read/binary the-url) = #{68656C6C6F}
                        if exists? %kept.txt [print rejoin ["again " read/string %kept.txt]]
                        write %kept.txt "kept"
                        print read/string %kept.txt
                        print input
                        print error? try [read tcp://127.0.0.1:1]
                        page: to url! rejoin [{THE-ORIGIN} "/missing"]
                        e: try [read page]
                        print e/id
                        print mold checksum "abc" 'sha1
                        print mold checksum/with "abc" 'sha1 "key"
                        sized: make gob! [size: 200x40]
                        sized/text: "MMMM"
                        print size-text sized
                        print ["clock" date? now]
                        print ["short year" to date! "1/2/05"]
                        print "done"
                        """);
    }

    @Test
    @DisplayName("a script on the shipped page fetches, keeps a file, reads a line typed into the form, tells the time, measures text, and is refused the rest")
    void letsTheScriptReachTheOutside() throws IOException {
        try (ShippedRunner runner = servingTheScript(new ShippedRunner());
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {

            operator.waitUntilOutputContains("kept");
            operator.types("typed-here");
            operator.pressesEnter();

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput()).containsSubsequence(
                    "hello",
                    "true",
                    "kept",
                    "typed-here",
                    "true",
                    "protocol");
            assertThat(operator.readOutput())
                    .as("the worker's SHA-1 is the same digest the JVM takes")
                    .contains("#{" + writeHexOf("abc") + "}");
            assertThat(operator.readOutput())
                    .as("and its HMAC is the same keyed digest the JVM takes")
                    .contains("#{" + writeKeyedHexOf("abc") + "}");
            assertThat(operator.readOutput())
                    .as("the worker measured the text in the browser, as the page draws it: MMMM has no "
                            + "kerned pair, so it is as wide as the carried font says, and as high as the browser's "
                            + "font box")
                    .anySatisfy(line -> assertThat(line).startsWith(measureLabelsWidth() + "x"));
            assertThat(operator.readOutput())
                    .as("the page grants the clock")
                    .contains("clock true");
            assertThat(operator.readOutput())
                    .as("and the reader knows which century a short year is in")
                    .contains("short year 1-Feb-2005");

            operator.reloadsThePage();
            operator.waitUntilOutputContains("again kept");
        }
    }

    @Test
    @DisplayName("a page fetches the fixed-width font when a script first writes in it, and measures and paints it as the desktop does")
    void fetchesTheFixedWidthFontWhenItIsUsed() throws IOException {
        AtomicInteger fetches = new AtomicInteger();
        byte[] font = TheCarriedFont.font().readFontBytes(FontFamily.FIXED_WIDTH);
        try (ShippedRunner runner = new ShippedRunner();
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)) {
            runner.serving("/NotoSansMono-Regular.ttf", exchange -> {
                fetches.incrementAndGet();
                runner.respond(exchange, font, "font/ttf", 200);
            });
            runner.running("""
                    sized: make gob! [size: 3000x200]
                    sized/text: compose [font (make object! [name: "Arial" size: 100]) "iiiiiiiiii"]
                    size-text sized
                    print "ordinary"
                    print input
                    sized/text: compose [font (make object! [name: "courier new" size: 100]) "iiiiiiiiii"]
                    print ["narrow" size-text sized]
                    sized/text: compose [font (make object! [name: "courier new" size: 100]) "WWWWWWWWWW"]
                    print ["wide" size-text sized]
                    last-ink: func [letters /local picture] [
                        sized/size: 700x130
                        sized/text: compose [font (make object! [name: "courier new" size: 100]) (letters)]
                        picture: to image! sized
                        repeat across 700 [
                            repeat down 130 [
                                if 100 > first pick picture as-pair 701 - across down [return 701 - across]
                            ]
                        ]
                        0
                    ]
                    print ["inked" (last-ink "HiiiiiiiiH") = (last-ink "HWWWWWWWWH") 300 < last-ink "HiiiiiiiiH"]
                    print "done"
                    """);
            operator.opensThePage();
            operator.waitUntilOutputContains("ordinary");
            assertThat(fetches).as("nothing has been written in it yet").hasValue(0);

            operator.types("go-on");
            operator.pressesEnter();

            operator.waitUntilOutputContains("done");
            assertThat(operator.readOutput())
                    .anySatisfy(line -> assertThat(line).startsWith("narrow 600x"))
                    .anySatisfy(line -> assertThat(line).startsWith("wide 600x"))
                    .contains("inked true true");
            assertThat(fetches.get()).isPositive();
        }
    }

    private long measureLabelsWidth() {
        TextExtent extent = TheCarriedFont.measurement().textExtent(
                new TextRun("MMMM", Colour.BLACK, 12, false, false));
        return Math.round(extent.wide());
    }

    private String writeHexOf(String text) {
        return encodeAsHex(new JvmDigests().digestOf("sha1", text.getBytes(StandardCharsets.UTF_8)));
    }

    private String writeKeyedHexOf(String text) {
        return encodeAsHex(new JvmDigests().digestWithKey(
                "sha1", text.getBytes(StandardCharsets.UTF_8), "key".getBytes(StandardCharsets.UTF_8)));
    }

    private String encodeAsHex(byte[] octets) {
        StringBuilder written = new StringBuilder();
        for (byte octet : octets) {
            written.append(String.format("%02X", octet));
        }
        return written.toString();
    }
}
