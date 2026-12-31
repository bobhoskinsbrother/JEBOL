package dev.jebol.optional.view.material;

import dev.jebol.domain.host.ColourScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

class ATonalSpotSchemeMatchesGooglesOwnTest {

    private record Expected(int seed, String role, int colour) {
    }

    private static List<Expected> googlesTable(ColourScheme brightness) {
        try (InputStream table = ATonalSpotSchemeMatchesGooglesOwnTest.class
                .getResourceAsStream("/material/tonal-spot-" + brightness.word() + ".txt")) {
            assertThat(table).as("the table scripts/material-schemes.sh writes").isNotNull();
            return new String(table.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> line.split(" "))
                    .map(fields -> new Expected(HexFormat.fromHexDigits(fields[0]), fields[1],
                            HexFormat.fromHexDigits(fields[2])))
                    .toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb);
    }

    private static int colourOf(Expected expected, ColourScheme brightness) {
        return MaterialScheme.tonalSpot(expected.seed(), brightness).colour(MaterialRole.fromWord(expected.role()));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ColourScheme.class)
    @DisplayName("the table holds 32 seeds, each with every one of the 49 roles")
    void theTableIsWhole(ColourScheme brightness) {
        List<Expected> table = googlesTable(brightness);
        Set<Integer> seeds = new TreeSet<>();
        table.forEach(expected -> seeds.add(expected.seed()));
        assertThat(seeds).hasSize(32);
        assertThat(table).hasSize(32 * MaterialRole.values().length);
        assertThat(MaterialRole.values()).hasSize(49);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ColourScheme.class)
    @DisplayName("every role of every seed is Google's colour to the last bit")
    void everyRoleIsGooglesColour(ColourScheme brightness) {
        List<String> differences = googlesTable(brightness).stream()
                .filter(expected -> colourOf(expected, brightness) != expected.colour())
                .map(expected -> hex(expected.seed()) + " " + expected.role() + " is "
                        + hex(colourOf(expected, brightness)) + ", Google's " + hex(expected.colour()))
                .toList();
        assertThat(differences).isEmpty();
    }

    @Test
    @DisplayName("the roles are named as the table names them, kebab-cased, in Google's order")
    void theRolesAreNamedAsTheTableNamesThem() {
        List<String> tableOrder = googlesTable(ColourScheme.LIGHT).stream()
                .filter(expected -> expected.seed() == 0x6750A4)
                .map(Expected::role)
                .toList();
        assertThat(Arrays.stream(MaterialRole.values()).map(MaterialRole::word).toList())
                .isEqualTo(tableOrder);
    }

    @Test
    @DisplayName("Material's baseline seed is 6750A4, and its primary 65558F")
    void theBaselineIsMaterialsOwn() {
        assertThat(MaterialScheme.BASELINE_SEED).isEqualTo(0x6750A4);
        assertThat(MaterialScheme.tonalSpot(MaterialScheme.BASELINE_SEED, ColourScheme.LIGHT)
                .colour(MaterialRole.PRIMARY)).isEqualTo(0x65558F);
    }
}
