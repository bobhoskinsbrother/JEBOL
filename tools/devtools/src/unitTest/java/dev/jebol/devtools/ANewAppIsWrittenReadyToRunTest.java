package dev.jebol.devtools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ANewAppIsWrittenReadyToRunTest {

    private static final Set<Platform> EVERY_PLATFORM = EnumSet.allOf(Platform.class);

    @TempDir
    Path scratch;

    private Path folder;

    @BeforeEach
    void nameFolder() {
        folder = scratch.resolve("my-notes");
    }

    private static AppDeclaration declarationIn(Path app) {
        AppReb.Reading reading = AppReb.read(app);
        assertThat(reading).isInstanceOf(AppReb.Declared.class);
        return ((AppReb.Declared) reading).declaration();
    }

    private NewApp namedByFolder(Set<Platform> platforms) {
        return NewApp.in(folder, Optional.empty(), Optional.empty(), platforms);
    }

    @Test
    @DisplayName("an app told only its folder takes its title and id from the folder's name, and its app.reb is right")
    void takesItsNamesFromTheFolder() {
        namedByFolder(EVERY_PLATFORM).write();

        AppDeclaration declared = declarationIn(folder);
        assertThat(declared.title()).isEqualTo("My Notes");
        assertThat(declared.identity()).isEqualTo("com.example.mynotes");
        assertThat(declared.version()).isEqualTo("1.0.0");
        assertThat(declared.build()).isEqualTo(1);
        assertThat(declared.entry()).isEqualTo("main.reb");
        assertThat(declared.requires()).isEmpty();
        assertThat(declared.uses()).isEmpty();
    }

    @ParameterizedTest(name = "{0} is {1}, {2}")
    @CsvSource({
            "notes, Notes, com.example.notes",
            "3d_viewer, 3d Viewer, com.example.app3dviewer",
            "myApp, MyApp, com.example.myapp",
            "---, My App, com.example.app",
    })
    @DisplayName("any folder's name makes a title and an id that app.reb accepts")
    void anyFolderNameWillDo(String name, String title, String identity) {
        folder = scratch.resolve(name);

        namedByFolder(EVERY_PLATFORM).write();

        assertThat(declarationIn(folder).title()).isEqualTo(title);
        assertThat(declarationIn(folder).identity()).isEqualTo(identity);
    }

    @Test
    @DisplayName("a title and an id that are given are used, whatever characters the title holds")
    void takesTheNamesGiven() {
        String title = """
                Ada's "Notes" {^} \u00e9""";

        NewApp.in(folder, Optional.of(title), Optional.of("org.ada.notes"), EVERY_PLATFORM).write();

        assertThat(declarationIn(folder).title()).isEqualTo(title);
        assertThat(declarationIn(folder).identity()).isEqualTo("org.ada.notes");
    }

    @Test
    @DisplayName("it is the scripts, a first test, the icon and the platforms' folders alone, with builds and signing keys kept out of git")
    void needsNoBuildOfItsOwn() throws IOException {
        namedByFolder(EnumSet.of(Platform.LINUX, Platform.ANDROID)).write();

        try (Stream<Path> inside = Files.list(folder)) {
            assertThat(inside.map(each -> each.getFileName().toString())).containsExactlyInAnyOrder(
                    "app.reb", "main.reb", "tests", "icon.png", ".gitignore", "linux", "android");
        }
        assertThat(folder.resolve("tests/first.reb")).isRegularFile();
        assertThat(Files.readAllLines(folder.resolve(".gitignore"))).contains("/build/", "/android/build/",
                "android-signing.properties", "ios-signing.properties", "apt-signing.properties", "*.jks", ".env", "/.jebol/", "/.mcp.json");
    }

    @ParameterizedTest
    @EnumSource(Platform.class)
    @DisplayName("each platform wanted has its project, and no other has")
    void onePlatformAlone(Platform wanted) {
        namedByFolder(EnumSet.of(wanted)).write();

        for (Platform platform : Platform.values()) {
            assertThat(Files.isDirectory(folder.resolve(platform.folder()))).isEqualTo(platform == wanted);
        }
    }

    @Test
    @DisplayName("a folder that holds anything is refused and left as it was")
    void leavesAFolderInUseAlone() throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("main.reb"), "mine");

        assertThatThrownBy(() -> namedByFolder(EVERY_PLATFORM).write())
                .isInstanceOf(PackagingRefused.class)
                .hasMessageContaining(folder.toString())
                .hasMessageContaining("not empty");

        assertThat(folder.resolve("main.reb")).hasContent("mine");
        try (Stream<Path> inside = Files.list(folder)) {
            assertThat(inside).hasSize(1);
        }
    }

    @Test
    @DisplayName("an empty folder that is there already is used")
    void usesAnEmptyFolder() throws IOException {
        Files.createDirectories(folder);

        namedByFolder(EVERY_PLATFORM).write();

        assertThat(declarationIn(folder).title()).isEqualTo("My Notes");
    }

    @Test
    @DisplayName("an id app.reb would refuse is refused with the same words, and nothing is written")
    void refusesAWrongId() {
        NewApp wrong = NewApp.in(folder, Optional.empty(), Optional.of("notes"), EVERY_PLATFORM);

        assertThatThrownBy(wrong::write)
                .isInstanceOf(PackagingRefused.class)
                .hasMessageContaining("id: expected a word of two or more dotted parts, like com.example.notes");

        assertThat(folder).doesNotExist();
    }

    @Test
    @DisplayName("an id cannot carry other fields into app.reb")
    void refusesAnIdWithMoreInIt() {
        NewApp wrong = NewApp.in(folder, Optional.empty(), Optional.of("com.example.a uses: [camera {x}]"), EVERY_PLATFORM);

        assertThatThrownBy(wrong::write).isInstanceOf(PackagingRefused.class);

        assertThat(folder).doesNotExist();
    }
}
