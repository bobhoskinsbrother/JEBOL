package dev.jebol.testing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it reads the repository's files, which are the same everywhere")
class TheSiteNamesTheNewestReleaseTest {

    private static final Path VERSIONS = Paths.get("tools/buildSrc/src/main/kotlin/JebolPublished.kt");
    private static final Path ON_THE_SITE = Paths.get("docs/assets/newest-version.txt");

    private static String constantIn(String source, String name) {
        Matcher declared = Pattern.compile("const val %s = .(.+).".formatted(name)).matcher(source);
        assertThat(declared.find()).as(name).isTrue();
        return declared.group(1);
    }

    private static String release() throws IOException {
        String source = Files.readString(VERSIONS);
        return constantIn(source, "JEBOL_RELEASE").replace("$JEBOL_VERSION", constantIn(source, "JEBOL_VERSION"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            docs/java/embedding.html | implementation\\("dev\\.jebol:jebol-full:(.+)"\\)
            docs/apps/packaging.html | id\\("dev\\.jebol\\.devtools"\\) version "(.+)"
            docs/start/download.html | /jebol-(.+)-x64\\.msi"
            """)
    @DisplayName("a page that names a version names the release")
    void aPageNamesTheRelease(String page, String written) throws IOException {
        Matcher named = Pattern.compile(written).matcher(Files.readString(Paths.get(page)));

        assertThat(named.find()).isTrue();
        assertThat(named.group(1)).isEqualTo(release());
    }

    @Test
    @DisplayName("the version the site gives an installed app, which asks whether there is a newer one, is the release's")
    void namesTheRelease() throws IOException {
        assertThat(Files.readString(ON_THE_SITE)).isEqualTo(release() + "\n");
    }
}
