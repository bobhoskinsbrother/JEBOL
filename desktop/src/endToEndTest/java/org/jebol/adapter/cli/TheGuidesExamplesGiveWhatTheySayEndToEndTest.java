package org.jebol.adapter.cli;

import org.jebol.domain.value.Molder;
import org.jebol.domain.value.StringValue;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it checks what the pages of this repository say")
class TheGuidesExamplesGiveWhatTheySayEndToEndTest {

    private static final Path GUIDE = Path.of("docs/language");
    private static final Pattern EXAMPLE = Pattern.compile(
            "<pre class=\"language-rebol\" data-run=\"(\\w+)\">(.*?)</pre>", Pattern.DOTALL);
    private static final Pattern EXPECTED = Pattern.compile("(?:^|\\s+); (==|\\*\\*) (.+)$");
    private static final String RUNNER = """
            REBOL []
            foreach [guide-kind guide-want guide-code] load %steps.reb [
                set/any 'guide-got try [do guide-code]
                guide-text: case [
                    unset? :guide-got ["unset"]
                    error? :guide-got [ajoin ["** " guide-got/id]]
                    true [ajoin ["== " mold/flat :guide-got]]
                ]
                guide-ok: either empty? guide-kind [
                    not error? :guide-got
                ] [
                    guide-text == ajoin [guide-kind " " guide-want]
                ]
                print either guide-ok ["^/ok"] [ajoin ["^/FAIL " guide-code " gave " guide-text]]
            ]
            """;

    private record Step(String kind, String wanted, String code) {

        private String write() {
            return List.of(kind, wanted, code).stream().map(part -> Molder.mold(StringValue.of(part)))
                    .collect(Collectors.joining(" "));
        }
    }

    @TempDir
    Path folder;

    @ParameterizedTest(name = "{0}")
    @CsvSource({"index.html, 100", "dialects.html, 8"})
    @DisplayName("each example of the language's pages gives the value or the error the page says")
    void runsEachExample(String page, int fewest) throws Exception {
        Map<String, List<Step>> together = readSteps(Files.readString(GUIDE.resolve(page), StandardCharsets.UTF_8));

        assertThat(together.values().stream().mapToInt(List::size).sum()).isGreaterThan(fewest);
        for (Map.Entry<String, List<Step>> group : together.entrySet()) {
            List<String> printed = run(Files.createDirectory(folder.resolve(group.getKey())), group.getValue());
            assertThat(printed).noneMatch(line -> line.startsWith("FAIL "));
            assertThat(printed.stream().filter("ok"::equals)).as(String.join("\n", printed))
                    .hasSameSizeAs(group.getValue());
        }
    }

    private static Map<String, List<Step>> readSteps(String page) {
        Map<String, List<Step>> together = new LinkedHashMap<>();
        Matcher examples = EXAMPLE.matcher(page);
        while (examples.find()) {
            together.computeIfAbsent(examples.group(1), first -> new ArrayList<>())
                    .addAll(readExample(examples.group(2).replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")));
        }
        return together;
    }

    private static List<Step> readExample(String example) {
        List<Step> steps = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        for (String line : example.split("\n")) {
            Matcher expected = EXPECTED.matcher(line);
            if (expected.find()) {
                pending.add(line.substring(0, expected.start()));
                steps.add(new Step(expected.group(1), expected.group(2).strip(), String.join("\n", pending)));
                pending.clear();
            } else {
                pending.add(line);
            }
        }
        if (!String.join("", pending).isBlank()) {
            steps.add(new Step("", "", String.join("\n", pending)));
        }
        return steps;
    }

    private static List<String> run(Path folder, List<Step> steps) throws IOException, InterruptedException {
        Files.writeString(folder.resolve("run.reb"), RUNNER);
        Files.writeString(folder.resolve("steps.reb"),
                steps.stream().map(Step::write).collect(Collectors.joining("\n")));
        Process running = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar",
                Path.of(System.getProperty("jebol.fullJar")).toAbsolutePath().toString(), "-s", "run.reb")
                .directory(folder.toFile()).redirectErrorStream(true).start();
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        running.waitFor();
        return printed.lines().toList();
    }
}
