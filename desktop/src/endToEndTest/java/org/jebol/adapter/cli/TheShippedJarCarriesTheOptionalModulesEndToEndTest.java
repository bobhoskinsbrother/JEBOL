package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheShippedJarCarriesTheOptionalModulesEndToEndTest {

    @ParameterizedTest
    @CsvSource({"mysql, to-sql [1 {a}]"})
    @DisplayName("the shipped jar imports the module from its optional part, and the words it exports work")
    void importsTheModule(String name, String use) throws Exception {
        Process running = new ProcessBuilder(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", System.getProperty("jebol.shippedJar"),
                "--do", "import '" + name + " print " + use))
                .redirectErrorStream(true)
                .start();
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(running.waitFor()).isZero();
        assertThat(printed.lines().toList()).containsExactly("(1,'a')");
    }
}
