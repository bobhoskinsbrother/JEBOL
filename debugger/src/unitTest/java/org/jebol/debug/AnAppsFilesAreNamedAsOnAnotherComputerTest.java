package org.jebol.debug;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppsFilesAreNamedAsOnAnotherComputerTest {

    private static final Map<String, String> CARRIED = Map.of("main.reb", "a: 1", "parts/list.reb", "b: 2");

    private static FilesOfAppElsewhere filesOfAppIn(String... folders) {
        return new FilesOfAppElsewhere(List.of(folders), name -> Optional.ofNullable(CARRIED.get(name)));
    }

    @Test
    @DisplayName("a file the script runs is shown by its path in the folder the app has on the computer")
    void isShownByItsPathThere() {
        assertThat(filesOfAppIn("/home/ann/notes").findPath("/main.reb")).contains("/home/ann/notes/main.reb");
        assertThat(filesOfAppIn("C:\\Users\\Ann\\notes").findPath("/parts/list.reb"))
                .contains("C:\\Users\\Ann\\notes\\parts\\list.reb");
        assertThat(filesOfAppIn("/", "/").findPath("/main.reb")).contains("/main.reb");
        assertThat(filesOfAppIn("C:\\").findPath("/main.reb")).contains("C:\\main.reb");
    }

    @Test
    @DisplayName("a script read from an address has no file on the computer")
    void anAddressHasNoFile() {
        assertThat(filesOfAppIn("/home/ann/notes").findPath("https://example.org/main.reb")).isEmpty();
    }

    @Test
    @DisplayName("a path in the app's folder is read from what the app carries, and any other is not there")
    void isReadFromTheApp() {
        SourceFiles files = filesOfAppIn("/home/ann/notes");

        assertThat(files.read("/home/ann/notes/parts/list.reb")).contains("b: 2");
        assertThat(files.read("/home/ann/notes/other.reb")).isEmpty();
        assertThat(files.read("/home/ann/notes-2/main.reb")).isEmpty();
        assertThat(files.read("/main.reb")).isEmpty();
    }

    @Test
    @DisplayName("a folder reached through a link is the same folder by either of its names")
    void aLinkedFolderIsTheSameOne() {
        SourceFiles files = filesOfAppIn("/tmp/notes", "/private/tmp/notes");

        assertThat(files.identify("/private/tmp/notes/main.reb")).isEqualTo("/tmp/notes/main.reb");
        assertThat(files.identify("/tmp/notes/main.reb")).isEqualTo("/tmp/notes/main.reb");
        assertThat(files.read("/private/tmp/notes/main.reb")).contains("a: 1");
        assertThat(files.identify("/elsewhere/main.reb")).isEqualTo("/elsewhere/main.reb");
    }

    @Test
    @DisplayName("on Windows a drive's letter, a folder's capitals and the slash used make no difference, and elsewhere capitals do")
    void windowsNamesAreLoose() {
        SourceFiles onWindows = filesOfAppIn("C:\\Users\\Ann\\notes");

        assertThat(onWindows.identify("c:\\users\\ann\\notes\\main.reb")).isEqualTo("C:\\Users\\Ann\\notes\\main.reb");
        assertThat(onWindows.read("c:/Users/Ann/notes/parts/list.reb")).contains("b: 2");
        assertThat(filesOfAppIn("/home/ann/notes").read("/home/Ann/notes/main.reb")).isEmpty();
    }
}
