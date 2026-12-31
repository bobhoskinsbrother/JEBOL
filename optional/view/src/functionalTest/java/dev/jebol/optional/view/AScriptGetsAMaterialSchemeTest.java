package dev.jebol.optional.view;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.TupleValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptGetsAMaterialSchemeTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static Map<String, Map<String, String>> googlesTableAsTuples(String brightness) {
        try (InputStream table = AScriptGetsAMaterialSchemeTest.class
                .getResourceAsStream("/material/tonal-spot-" + brightness + ".txt")) {
            assertThat(table).as("the table scripts/material-schemes.sh writes").isNotNull();
            Map<String, Map<String, String>> seeds = new LinkedHashMap<>();
            new String(table.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> line.split(" "))
                    .forEach(fields -> seeds.computeIfAbsent(tuple(fields[0]), seed -> new LinkedHashMap<>())
                            .put(fields[1], tuple(fields[2])));
            return seeds;
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static String tuple(String rrggbb) {
        int rgb = Integer.parseInt(rrggbb, 16);
        return (rgb >> 16 & 0xFF) + "." + (rgb >> 8 & 0xFF) + "." + (rgb & 0xFF);
    }

    @Test
    @DisplayName("material-scheme takes one seed, a tuple! or none!")
    void takesATupleOrNone() {
        MaterialSchemeNative scheme = new MaterialSchemeNative();
        assertThat(scheme.nativeName()).isEqualTo("material-scheme");
        assertThat(scheme.parametersAsWritten()).hasSize(1);
        assertThat(Lists.first(scheme.parametersAsWritten()).acceptedTypes())
                .containsExactlyInAnyOrder(TupleValue.TYPE, NoneValue.TYPE);
    }

    @Test
    @DisplayName("material-scheme is JEBOL's own, so it is in lib but not in Rebol's catalogue of natives")
    void isNotInRebolsCatalogue() {
        assertThat(answerTo("reduce [native? :material-scheme  find system/catalog/natives 'material-scheme]"))
                .isEqualTo("[#(true) _]");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"material-scheme, light", "material-scheme/dark, dark"})
    @DisplayName("every role of every seed in Google's table is that colour as a tuple, in the table's order")
    void everyRoleIsGooglesColour(String call, String brightness) {
        List<String> differences = new ArrayList<>();
        googlesTableAsTuples(brightness).forEach((seed, roles) -> {
            String words = answerTo("words-of " + call + " " + seed);
            String colours = answerTo("values-of " + call + " " + seed);
            String expectedWords = "[" + String.join(" ", roles.keySet()) + "]";
            String expectedColours = "[" + String.join(" ", roles.values()) + "]";
            if (!words.equals(expectedWords) || !colours.equals(expectedColours)) {
                differences.add(seed + " gave " + words + " " + colours);
            }
        });
        assertThat(differences).isEmpty();
    }

    @Test
    @DisplayName("a role is read by its word, as on-primary or surface-container-high")
    void aRoleIsReadByItsWord() {
        assertThat(answerTo("scheme: material-scheme 0.120.215 reduce [scheme/primary scheme/on-primary scheme/surface-container-high]"))
                .isEqualTo("[59.96.143 255.255.255 231.232.238]");
    }

    @Test
    @DisplayName("with none, the scheme is Material's baseline seed's, 103.80.164")
    void noneIsTheBaseline() {
        assertThat(answerTo("equal? values-of material-scheme none values-of material-scheme 103.80.164"))
                .isEqualTo("#(true)");
        assertThat(answerTo("select material-scheme none 'primary")).isEqualTo("101.85.143");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0.120.215.128", "0.120.215.0", "0.120.215.255.7.7"})
    @DisplayName("only a seed's first three parts are its colour, so a fourth part, alpha, and any after it change nothing")
    void onlyTheFirstThreePartsCount(String seed) {
        assertThat(answerTo("equal? values-of material-scheme " + seed + " values-of material-scheme 0.120.215"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("each call gives a new object, so a script changing one changes no other")
    void eachCallIsANewObject() {
        assertThat(answerTo("one: material-scheme none one/primary: 1.2.3 select material-scheme none 'primary"))
                .isEqualTo("101.85.143");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1", "{blue}", "[0 120 215]", "#0078D7"})
    @DisplayName("any other seed is refused as the argument of the wrong type")
    void anyOtherSeedIsRefused(String seed) {
        assertThat(answerTo("e: try [material-scheme " + seed + "] reduce [e/id e/arg1 e/arg2]"))
                .startsWith("[expect-arg material-scheme seed]");
    }
}
