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
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            mysql         | to-sql [1 {a}]                        | (1,'a')
            csv           | to-csv [1 2]                          | 1,2
            xml           | first third decode 'xml {<a>b</a>}    | a none b
            html-entities | decode 'html-entities {&#65;}         | A
            wav           | length? encode 'wav #(i16! [0 1])     | 48
            ico           | codecs/ico/identify #{00000100}       | true
            plist         | codecs/plist/title                    | Property List File Format
            bbcode        | decode 'bbcode {[b]a[/b]}             | <p><b>a</b></p>
            swf           | codecs/swf/name                       | swf
            pdf           | codecs/pdf/name                       | pdf
            daytime       | system/schemes/daytime/spec/port      | 13
            """)
    @DisplayName("the shipped jar imports the module from its optional part, and what it brings works")
    void importsTheModule(String name, String use, String answer) throws Exception {
        Process running = new ProcessBuilder(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", System.getProperty("jebol.shippedJar"),
                "--do", "import '" + name + " print " + use))
                .redirectErrorStream(true)
                .start();
        running.getOutputStream().close();
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(running.waitFor()).isZero();
        assertThat(printed.lines().toList()).containsExactly(answer);
    }
}
