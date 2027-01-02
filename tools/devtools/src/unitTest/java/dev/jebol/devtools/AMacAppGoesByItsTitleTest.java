package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AMacAppGoesByItsTitleTest {

    @TempDir
    Path directory;

    private List<String> launchPropertiesOf(String title) {
        AppDeclaration declaration = ((AppReb.Declared) AppReb.read(ATestApp.completeIn(directory)
                .withAppReb(ATestApp.COMPLETE_APP_REB.replaceFirst("(?m)title:.*$", "title: {" + title + "}"))
                .directory())).declaration();
        Workshop workshop = new Workshop(directory, directory.resolve("build"), true, () -> directory, List::of,
                new OwnPrograms(), said -> {
        }, warned -> {
        });
        return new PackageMac(workshop).launchProperties(declaration);
    }

    @Test
    @DisplayName("Java is told the app's title before it starts, as it would otherwise call the app by its first class")
    void isToldItsTitle() {
        assertThat(launchPropertiesOf("Ben's \u201cNotes\u201d")).contains("-Dapple.awt.application.name=Ben's \u201cNotes\u201d");
    }

    @ParameterizedTest
    @DisplayName("an option is handed to jpackage in quotes, so that it arrives as it was written")
    @CsvSource(quoteCharacter = '|', value = {
            "-Dname=Notes, |\"-Dname=Notes\"|",
            "-Dname=Two Words, |\"-Dname=Two Words\"|",
            "-Dname=Ben's, |\"-Dname=Ben's\"|",
            "|-Dname=The \"Notes\"|, |\"-Dname=The \\\"Notes\\\"\"|",
    })
    void isHandedOverWhole(String option, String handedOver) {
        assertThat(DesktopPackage.quote(option)).isEqualTo(handedOver);
    }
}
