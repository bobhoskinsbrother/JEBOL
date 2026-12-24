package org.jebol.optional.imagenatives;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class ResizeResamplesAsR3DoesFromTheSourceTest {

    private static String readResource(String name) throws IOException {
        try (InputStream in = ResizeResamplesAsR3DoesFromTheSourceTest.class
                .getResourceAsStream("/r3-resize/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<String> linesIn(String text) {
        return text.lines().collect(Lists.snapshot());
    }

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @Test
    @DisplayName("every filter, size and blur gives the pixels a real 3.22.5 gives")
    void givesThePixelsRebolGives() throws IOException {
        StringBuilder printed = new StringBuilder();
        AnInterpreter.createWithOutput(printed::append).run(readResource("probes.r3"));

        assertThat(linesIn(printed.toString())).hasSize(468).isEqualTo(linesIn(readResource("probes.txt")));
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("the size it already has is a copy, whatever the filter")
    @CsvSource(delimiter = '|', textBlock = """
            i: make image! [2x1 #{010203040506}] resize i 2x1                             | #(image! 2x1 #{010203040506})
            i: make image! [2x1 #{010203040506}] resize i 100%                            | #(image! 2x1 #{010203040506})
            i: make image! [2x1 #{010203040506} #{0080}] resize/filter i 2 'cubic         | #(image! 2x1 #{010203040506} #{0080})
            i: make image! [2x1 #{010203040506}] resize/blur i 2x1 1                      | #(image! 2x1 #{010203040506})
            i: make image! [2x1 #{010203040506}] r: resize i 2x1 r/1: 9.9.9 i             | #(image! 2x1 #{010203040506})
            i: next make image! [2x1 #{010203040506}] resize i 2x1                        | #(image! 2x1 #{010203040506})
            """)
    void copiesTheSameSize(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a size an image cannot have is refused, after the filter")
    @CsvSource(delimiter = '|', textBlock = """
            resize make image! 2x2 65536x1                  | [size-limit #(image!)]
            resize make image! 2x2 1x70000                  | [size-limit #(image!)]
            resize make image! 2x2 1e9x0                    | [size-limit #(image!)]
            resize make image! 2x2 65535x65535              | [no-memory _]
            resize make image! 0x0 2x2                      | [no-create image!:]
            resize make image! 3x1 1                        | [no-create image!:]
            resize make image! 1x9 0x3                      | [no-create image!:]
            resize make image! 2x2 4294967298               | [out-of-range 4294967298]
            resize/filter make image! 2x2 -1x1 'length      | [invalid-arg length]
            resize/filter make image! 2x2 -1x1 16           | [invalid-arg 16]
            """)
    void refusesASizeAnImageCannotHave(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @Test
    @DisplayName("a colour under a transparent pixel does not bleed into the pixels beside it")
    void keepsAHiddenColourHidden() {
        assertThat(answerTo("""
                i: make image! [2x1 #{FF00000000FF} #{00FF}]
                resize/filter i 1x1 'box""")).isEqualTo("#(image! 1x1 #{0000FF} #{80})");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("IMAGE-DIFF/PART compares only where both images have a pixel")
    @CsvSource(delimiter = '|', textBlock = """
            image-diff/part make image! [2x2 1.2.3] make image! [3x3 1.2.3] 1x1 2x2     | 0%
            image-diff/part make image! [2x2 1.2.3] make image! [3x3 1.2.3] 1x1 9x9     | 0%
            image-diff/part make image! [3x3 0.0.0] make image! [2x2 255.255.255] 1x1 9x9 | 100%
            image-diff/part make image! [2x2 1.2.3] make image! [3x3 1.2.3] 2x2 1x1     | 1.#NaN
            image-diff/part make image! [2x2 1.2.3] make image! 0x0 0x0 1x1             | 1.#NaN
            image-diff/part make image! [2x2 1.2.3] make image! [4x4 1.2.3] 3x0 2x2     | 1.#NaN
            """)
    void comparesOnlyWhereBothHaveAPixel(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
