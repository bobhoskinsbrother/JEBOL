package dev.jebol.optional.imagenatives;

import dev.jebol.application.AnInterpreter;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDiffAnswersItsTranscriptFromTheSourceTest {

    private static String readResource(String name) throws IOException {
        try (InputStream in = ImageDiffAnswersItsTranscriptFromTheSourceTest.class
                .getResourceAsStream("/r3-image-diff/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<String> linesIn(String text) {
        return text.lines().collect(Lists.snapshot());
    }

    @Test
    @DisplayName("every probe answers as an R3 that clips the rectangle to the edge")
    void answersAsFixedRebolDoes() throws IOException {
        StringBuilder printed = new StringBuilder();
        AnInterpreter.createWithOutput(printed::append).run(readResource("probes.r3"));

        assertThat(linesIn(printed.toString())).hasSize(17).isEqualTo(linesIn(readResource("probes-fixed.txt")));
    }

    @Test
    @DisplayName("which differs from a real 3.22.5 only where the rectangle runs past an edge")
    void differsFromRebolOnlyPastTheEdge() throws IOException {
        List<String> answeredByRebol = linesIn(readResource("probes.txt"));

        assertThat(linesIn(readResource("probes-fixed.txt")).stream()
                .filter(line -> !answeredByRebol.contains(line)).collect(Lists.snapshot()))
                .containsExactly(
                        "diff 0x0 1x3 past bottom | 49.9999999999999%",
                        "diff 0x0 3x3 past both | 49.9999999999999%",
                        "diff 1x0 1x3 past bottom | 49.9999999999999%",
                        "diff 0x1 2x2 past bottom | 100%",
                        "diff 1x1 5x5 past both | 100%");
    }
}
